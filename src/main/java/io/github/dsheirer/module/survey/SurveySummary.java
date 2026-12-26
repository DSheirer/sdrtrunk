/*
 * *****************************************************************************
 * Copyright (C) 2014-2026 Dennis Sheirer
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */

package io.github.dsheirer.module.survey;

import io.github.dsheirer.module.analyze.MixedP25;
import io.github.dsheirer.module.analyze.EDACSFlavor;
import io.github.dsheirer.module.analyze.IdenCandidate;
import io.github.dsheirer.module.analyze.OpenSkyCandidate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Organizes the signals of a survey into systems: by protocol, then trunked or conventional, and the trunked channels
 * by their WACN, system, network, area and site.  Voice and traffic channels seldom carry the whole system identity
 * that their control channel broadcasts (e.g. a P25 voice channel carries the system and site but not the WACN, and a
 * P25 Phase 2 traffic channel only the NAC), so each takes the levels that it lacks from a control channel that agrees
 * with it.  A channel that carries a system level is trunked.
 */
public final class SurveySummary
{
    /**
     * Details that identify a trunked system, largest network unit first: each is one level of the summary
     */
    public static final List<String> LEVELS = List.of("WACN", "MCC", "MNC", "System", "Network", "Area", "Site");

    /**
     * Access codes that a channel shares with the rest of its system
     */
    //DMR digital color code: DCC, or Color Code in surveys saved before.  TETRA colour code and main carrier link a
    //TETRA traffic carrier with its cell
    private static final List<String> CODES = List.of("NAC", "RAN", "DCC", "Color Code", "Colour Code", "LRA",
        "Main Carrier");

    /**
     * Group of the signals that no protocol identified
     */
    public static final String UNIDENTIFIED = "Unidentified";
    public static final String TRUNKED = "Trunked";
    public static final String CONVENTIONAL = "Conventional";

    /**
     * Protocols that are trunked whatever their channel type
     */
    private static final Set<String> TRUNKED_PROTOCOLS = Set.of("LTR", "LTR-Net", "Motorola Type II",
        "MPT-1327", "P25 Phase 2", MixedP25.NAME, "Passport", "TETRA", IdenCandidate.NAME, OpenSkyCandidate.NAME);

    private SurveySummary()
    {
    }

    /**
     * Kind of a summary node
     */
    public enum Kind
    {
        CATEGORY,
        CHANNEL,
        LEVEL,
        PROTOCOL
    }

    /**
     * Node of the summary tree: a group, or a channel (leaf) that holds its survey entry
     * @param kind of node
     * @param key that identifies the node across rebuilds: the path of labels, or the entry id
     * @param label shown for the node
     * @param entry of a channel, or null for a group
     * @param children of a group, or empty
     */
    public record Node(Kind kind, String key, String label, SurveyEntry entry, List<Node> children)
    {
        /**
         * Channels in or under the node
         */
        public List<SurveyEntry> getEntries()
        {
            List<SurveyEntry> entries = new ArrayList<>();
            collect(this, entries);
            return entries;
        }

        private static void collect(Node node, List<SurveyEntry> entries)
        {
            if(node.entry() != null)
            {
                entries.add(node.entry());
            }

            for(Node child: node.children())
            {
                collect(child, entries);
            }
        }

        /**
         * Number of channels in or under the node
         */
        public int getChannelCount()
        {
            int count = entry != null ? 1 : 0;

            for(Node child: children)
            {
                count += child.getChannelCount();
            }

            return count;
        }

        /**
         * Distinct values of an entry property among the channels of the node, joined, e.g. "P25 Phase 1 C4FM, P25
         * Phase 2"
         */
        public String getDistinct(java.util.function.Function<SurveyEntry,String> property)
        {
            Set<String> values = new LinkedHashSet<>();

            for(SurveyEntry entry: getEntries())
            {
                String value = property.apply(entry);

                if(value != null && !value.isEmpty())
                {
                    for(String part: value.split(",\\s*"))
                    {
                        values.add(part);
                    }
                }
            }

            return String.join(", ", values);
        }

        /**
         * Access codes and any details below the node's level, shared by its channels, e.g. "NAC 293 · LRA 1"
         */
        public String getCodes()
        {
            Set<String> values = new LinkedHashSet<>();

            for(SurveyEntry entry: getEntries())
            {
                for(String code: CODES)
                {
                    String value = entry.getDetails().get(code);

                    if(value != null)
                    {
                        values.add(getLabel(code, value));
                    }
                }
            }

            return String.join(" · ", values);
        }
    }

    /**
     * Protocol family that groups the variants of a protocol, e.g. P25 for P25 Phase 1 C4FM and P25 Phase 2.  Signals
     * that no protocol identified are in the unidentified group.
     * @param protocol of an entry, or null
     */
    public static String getFamily(String protocol)
    {
        if(protocol == null || protocol.equals(SurveyFingerprint.UNKNOWN) ||
            protocol.equals(SurveyFingerprint.CARRIER) || protocol.equals(SurveyFingerprint.WIDEBAND))
        {
            return UNIDENTIFIED;
        }

        if(protocol.startsWith("P25"))
        {
            return "P25";
        }

        if(protocol.startsWith("NXDN"))
        {
            return "NXDN";
        }

        if(protocol.startsWith("EDACS"))
        {
            return "EDACS";
        }

        if(protocol.startsWith("TETRA"))
        {
            return "TETRA";
        }

        if(protocol.startsWith(SurveyFingerprint.ANALOG_FM))
        {
            return SurveyFingerprint.ANALOG_FM;
        }

        return protocol;
    }

    /**
     * Indicates if the channel belongs to a trunked system on its own: a control or traffic channel, or a protocol
     * that is only trunked
     */
    public static boolean isTrunked(SurveyEntry entry)
    {
        String type = entry.getChannelType();
        return "Control".equals(type) || "Traffic".equals(type) || "Trunked".equals(type) ||
            isTrunkedProtocol(entry.getProtocol());
    }

    /**
     * Indicates if the protocol is only trunked
     */
    public static boolean isTrunkedProtocol(String protocol)
    {
        return protocol != null && (TRUNKED_PROTOCOLS.contains(protocol) || EDACSFlavor.parse(protocol) != null);
    }

    /**
     * Label of a detail value, e.g. "Site 3", where the value doesn't already start with the label
     */
    public static String getLabel(String key, String value)
    {
        return value.startsWith(key) ? value : key + " " + value;
    }

    /**
     * Builds the summary tree
     * @param entries of the survey
     * @return root node, whose children are the protocol families, with the unidentified group last
     */
    public static Node build(Collection<SurveyEntry> entries)
    {
        Map<String,List<SurveyEntry>> families = new LinkedHashMap<>();

        for(SurveyEntry entry: entries)
        {
            families.computeIfAbsent(getFamily(entry.getProtocol()), k -> new ArrayList<>()).add(entry);
        }

        List<String> names = new ArrayList<>(families.keySet());
        names.sort(Comparator.comparing((String name) -> name.equals(UNIDENTIFIED)).thenComparing(name -> name));

        List<Node> children = new ArrayList<>();

        for(String name: names)
        {
            children.add(buildFamily(name, families.get(name)));
        }

        return new Node(Kind.CATEGORY, "", "Survey", null, children);
    }

    /**
     * Builds the node of a protocol family: its trunked systems, then its conventional channels
     */
    private static Node buildFamily(String family, List<SurveyEntry> entries)
    {
        String key = family;

        if(family.equals(UNIDENTIFIED))
        {
            return new Node(Kind.PROTOCOL, key, family, null, channels(entries));
        }

        //Trunked channels that carry some of their system's identity anchor the systems
        List<SurveyEntry> anchors = new ArrayList<>();

        for(SurveyEntry entry: entries)
        {
            if(isTrunked(entry) && hasLevel(entry))
            {
                anchors.add(entry);
            }
        }

        List<Linked> trunked = new ArrayList<>();
        List<SurveyEntry> conventional = new ArrayList<>();

        for(SurveyEntry entry: entries)
        {
            //A TETRA direct mode channel carries its network's MCC and MNC, but it isn't trunked
            if((isTrunked(entry) || hasLevel(entry)) && !"Direct Mode".equals(entry.getChannelType()))
            {
                trunked.add(new Linked(entry, getIdentity(entry, anchors)));
            }
            else
            {
                conventional.add(entry);
            }
        }

        List<Node> children = new ArrayList<>();

        if(!trunked.isEmpty())
        {
            String trunkedKey = key + "/" + TRUNKED;
            children.add(new Node(Kind.CATEGORY, trunkedKey, TRUNKED, null, levels(trunkedKey, trunked, 0)));
        }

        if(!conventional.isEmpty())
        {
            children.add(new Node(Kind.CATEGORY, key + "/" + CONVENTIONAL, CONVENTIONAL, null,
                channels(conventional)));
        }

        return new Node(Kind.PROTOCOL, key, family, null, children);
    }

    /**
     * Trunked channel with the system identity that it has, or that it takes from other channels of its system
     */
    private record Linked(SurveyEntry entry, Map<String,String> identity)
    {
    }

    /**
     * Groups the trunked channels by each system level that any of them has, from the level onward
     */
    private static List<Node> levels(String key, List<Linked> linked, int level)
    {
        for(int x = level; x < LEVELS.size(); x++)
        {
            String name = LEVELS.get(x);
            boolean present = false;

            for(Linked channel: linked)
            {
                if(channel.identity().containsKey(name))
                {
                    present = true;
                    break;
                }
            }

            if(present)
            {
                Map<String,List<Linked>> groups = new LinkedHashMap<>();

                for(Linked channel: linked)
                {
                    String value = channel.identity().get(name);
                    groups.computeIfAbsent(value != null ? getLabel(name, value) : name + " unknown",
                        k -> new ArrayList<>()).add(channel);
                }

                List<String> labels = new ArrayList<>(groups.keySet());
                //Known values first, in order
                labels.sort(Comparator.comparing((String label) -> label.endsWith(" unknown"))
                    .thenComparingLong(label -> getNumber(label.substring(name.length()).trim()))
                    .thenComparing(label -> label));

                List<Node> nodes = new ArrayList<>();

                for(String label: labels)
                {
                    String childKey = key + "/" + label;
                    nodes.add(new Node(Kind.LEVEL, childKey, label, null, levels(childKey, groups.get(label), x + 1)));
                }

                return nodes;
            }
        }

        List<SurveyEntry> entries = new ArrayList<>();

        for(Linked channel: linked)
        {
            entries.add(channel.entry());
        }

        return channels(entries);
    }

    /**
     * Leading decimal number of a value, e.g. 52 for "52/x34", so that values sort by number, or Long.MAX_VALUE
     */
    private static long getNumber(String value)
    {
        int end = 0;

        while(end < value.length() && end < 18 && Character.isDigit(value.charAt(end)))
        {
            end++;
        }

        return end > 0 ? Long.parseLong(value.substring(0, end)) : Long.MAX_VALUE;
    }

    /**
     * Channel nodes, the control channels first, then by frequency
     */
    private static List<Node> channels(List<SurveyEntry> entries)
    {
        List<SurveyEntry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing((SurveyEntry entry) -> !"Control".equals(entry.getChannelType()))
            .thenComparingLong(SurveyEntry::getFrequency));

        List<Node> nodes = new ArrayList<>();

        for(SurveyEntry entry: sorted)
        {
            nodes.add(new Node(Kind.CHANNEL, "#" + entry.getId(), null, entry, List.of()));
        }

        return nodes;
    }

    /**
     * Indicates if the entry has any system level detail
     */
    public static boolean hasLevel(SurveyEntry entry)
    {
        for(String level: LEVELS)
        {
            if(entry.getDetails().containsKey(level))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * System levels of a trunked channel: its own, with each level that it lacks taken from the trunked channel that
     * agrees with the levels above it and shares the most details with it.  A channel that has no level of its own,
     * e.g. a P25 Phase 2 traffic channel, takes them from a channel with the same access codes.  A control channel
     * wins a tie.
     */
    private static Map<String,String> getIdentity(SurveyEntry entry, List<SurveyEntry> anchors)
    {
        Map<String,String> identity = new LinkedHashMap<>();
        boolean ownLevels = hasLevel(entry);

        for(int x = 0; x < LEVELS.size(); x++)
        {
            String level = LEVELS.get(x);
            String value = entry.getDetails().get(level);

            if(value == null)
            {
                SurveyEntry best = null;
                int bestScore = 0;

                for(SurveyEntry anchor: anchors)
                {
                    if(anchor == entry || anchor.getDetails().get(level) == null || !agrees(identity, anchor, x) ||
                        isOtherSystem(entry, anchor))
                    {
                        continue;
                    }

                    int shared = 0;
                    boolean codeConflict = false;

                    for(String key: LEVELS)
                    {
                        String own = entry.getDetails().get(key);

                        if(own != null && own.equals(anchor.getDetails().get(key)))
                        {
                            shared++;
                        }
                    }

                    for(String key: CODES)
                    {
                        String own = entry.getDetails().get(key);
                        String other = anchor.getDetails().get(key);

                        if(own != null && other != null)
                        {
                            if(own.equals(other))
                            {
                                shared++;
                            }
                            else
                            {
                                codeConflict = true;
                            }
                        }
                    }

                    //Only the access codes link a channel without levels: they must all agree
                    if(shared == 0 || (!ownLevels && codeConflict))
                    {
                        continue;
                    }

                    int score = shared * 2 + ("Control".equals(anchor.getChannelType()) ? 1 : 0);

                    if(score > bestScore)
                    {
                        best = anchor;
                        bestScore = score;
                    }
                }

                value = best != null ? best.getDetails().get(level) : null;
            }

            if(value != null)
            {
                identity.put(level, value);
            }
        }

        return identity;
    }

    /**
     * Indicates if the channels are of different systems: a level above the site differs.  Channels of one system
     * report different sites.
     */
    private static boolean isOtherSystem(SurveyEntry entry, SurveyEntry anchor)
    {
        for(String level: LEVELS)
        {
            String own = entry.getDetails().get(level);
            String other = anchor.getDetails().get(level);

            if(!level.equals("Site") && own != null && other != null && !own.equals(other))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Indicates if the anchor has the same value for each of the identity's levels above the level
     */
    private static boolean agrees(Map<String,String> identity, SurveyEntry anchor, int level)
    {
        for(int x = 0; x < level; x++)
        {
            String value = identity.get(LEVELS.get(x));

            if(value != null && !value.equals(anchor.getDetails().get(LEVELS.get(x))))
            {
                return false;
            }
        }

        return true;
    }
}
