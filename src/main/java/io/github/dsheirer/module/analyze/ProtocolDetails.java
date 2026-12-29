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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Rfss;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Site;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCAdjacentSiteStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCAdjacentSiteStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.ambtc.osp.AMBTCAdjacentStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDULCMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.AdjacentStatusBroadcast;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastExtendedExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.AdjacentStatusBroadcastImplicit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * High-level system details that a candidate's valid messages carry, e.g. the system, site and color code.  Each
 * detail counts the times each value was seen, and reports the most frequent value, so that a rare false decode
 * doesn't replace the real value.
 */
public class ProtocolDetails
{
    /**
     * Identifier forms reported as details, with their labels
     */
    private static final Map<Form,String> FORM_LABELS = new LinkedHashMap<>();

    static
    {
        FORM_LABELS.put(Form.WACN, "WACN");
        FORM_LABELS.put(Form.SYSTEM, "System");
        FORM_LABELS.put(Form.NETWORK, "Network");
        FORM_LABELS.put(Form.SITE, "Site");
        FORM_LABELS.put(Form.NETWORK_ACCESS_CODE, "NAC");
        FORM_LABELS.put(Form.RAN, "RAN");
        FORM_LABELS.put(Form.LOCATION_REGISTRATION_AREA, "LRA");
        FORM_LABELS.put(Form.CALLSIGN, "Callsign");
    }

    /**
     * Display order of the details: the larger network units first (system before site), then the access codes
     */
    private static final List<String> LABEL_ORDER = List.of("WACN", "MCC", "MNC", "System", "Network", "Area", "Site",
        "Site Location", "NAC", "RAN", "Colour Code", "LRA", "Main Carrier", "Callsign", "Channel Type", "Vendor");

    /**
     * Label of the channel's role, e.g. control or voice
     */
    public static final String CHANNEL_TYPE = "Channel Type";
    public static final String REFERENCE_STATION = "Reference Station";
    public static final String SITE_LOCATION = "Site Location";
    public static final String SOURCE_LOCATION = "Source Location";

    /**
     * Label of the non-standard vendors (manufacturer IDs) seen in the messages, which reports the most frequent few
     */
    public static final String VENDOR = "Vendor";
    private static final int VENDOR_LIMIT = 3;

    private final Map<String,Map<String,Integer>> mValues = new LinkedHashMap<>();
    private final Map<String,String> mDecisive = new LinkedHashMap<>();
    private final Map<String,OpcodeCount> mOpcodes = new LinkedHashMap<>();
    private final BiConsumer<IMessage,ProtocolDetails> mExtractor;

    /**
     * Constructs an instance
     * @param extractor of protocol-specific details that the message identifiers don't carry, e.g. the DMR color
     * code, or null
     */
    public ProtocolDetails(BiConsumer<IMessage,ProtocolDetails> extractor)
    {
        mExtractor = extractor;
    }

    /**
     * Collects the details of a valid message
     */
    public void add(IMessage message)
    {
        List<Identifier> identifiers = message.getIdentifiers();

        if(identifiers != null)
        {
            APCO25Rfss rfss = null;
            APCO25Site site = null;

            for(Identifier identifier: identifiers)
            {
                if(identifier instanceof APCO25Rfss apco25Rfss)
                {
                    rfss = apco25Rfss;
                    continue;
                }
                else if(identifier instanceof APCO25Site apco25Site)
                {
                    site = apco25Site;
                    continue;
                }

                String label = identifier != null ? FORM_LABELS.get(identifier.getForm()) : null;

                if(label != null && identifier.getValue() != null)
                {
                    add(label, identifier.toString());
                }
            }

            //A P25 site number is only unique within its RFSS, e.g. 2-003
            if(rfss != null && site != null && !isP25Neighbor(message))
            {
                add("Site", String.format("%d-%03d", rfss.getValue(), site.getValue()));
            }
        }

        if(mExtractor != null)
        {
            mExtractor.accept(message, this);
        }
    }

    /**
     * Indicates if the message describes a neighbor of the P25 site that sent it
     */
    private static boolean isP25Neighbor(IMessage message)
    {
        Object content = switch(message)
        {
            case LDU1Message ldu1 -> ldu1.getLinkControlWord();
            case TDULCMessage tdulc -> tdulc.getLinkControlWord();
            case MacMessage mac -> mac.getMacStructure();
            default -> message;
        };

        return content instanceof AdjacentStatusBroadcast ||
            content instanceof AMBTCAdjacentStatusBroadcast ||
            content instanceof LCAdjacentSiteStatusBroadcast ||
            content instanceof LCAdjacentSiteStatusBroadcastExplicit ||
            content instanceof AdjacentStatusBroadcastImplicit ||
            content instanceof AdjacentStatusBroadcastExplicit ||
            content instanceof AdjacentStatusBroadcastExtendedExplicit;
    }

    /**
     * Counts a value of a detail
     * @param label of the detail, e.g. "DCC"
     * @param value seen
     */
    public void add(String label, String value)
    {
        if(value != null && !value.isEmpty())
        {
            mValues.computeIfAbsent(label, k -> new LinkedHashMap<>()).merge(value, 1, Integer::sum);
        }
    }

    /**
     * Sets a value that the messages show for certain, e.g. a channel type that only one kind of message reveals: it
     * is reported whatever the counts of other values
     * @param label of the detail
     * @param value to report
     */
    public void addDecisive(String label, String value)
    {
        if(value != null && !value.isEmpty())
        {
            mDecisive.put(label, value);
            add(label, value);
        }
    }

    /**
     * Counts a valid message with a vendor-specific opcode, or a standard opcode that the decoder doesn't recognize,
     * for the opcode inventory
     * @param message kind that carries the opcode, e.g. "TSBK OSP"
     * @param vendor of the opcode, or OpcodeCount.STANDARD
     * @param vendorId transmitted vendor ID, or -1 when the protocol doesn't have one
     * @param opcode transmitted opcode value
     * @param name of the opcode in the decoder, or OpcodeCount.UNKNOWN
     */
    public void addOpcode(String message, String vendor, int vendorId, int opcode, String name)
    {
        OpcodeCount count = new OpcodeCount(message, vendor, vendorId, opcode, name, 1);
        mOpcodes.merge(count.key(), count, (a, b) -> a.withCount(a.count() + 1));
    }

    /**
     * Opcode inventory: the counts of the vendor-specific and unrecognized opcodes, largest count first
     */
    public List<OpcodeCount> getOpcodes()
    {
        List<OpcodeCount> opcodes = new ArrayList<>(mOpcodes.values());
        opcodes.sort(OpcodeCount.ORDER);
        return opcodes;
    }

    /**
     * Clears the collected details
     */
    public void clear()
    {
        mValues.clear();
        mDecisive.clear();
        mOpcodes.clear();
    }

    /**
     * Most frequent value of each detail, in display order, e.g. "Color Code 1", or an empty list
     */
    public List<String> getDetails()
    {
        List<String> details = new ArrayList<>();

        for(Map.Entry<String,String> entry: getDetailValues().entrySet())
        {
            String value = entry.getValue();
            details.add(value.startsWith(entry.getKey()) ? value : entry.getKey() + " " + value);
        }

        return details;
    }

    /**
     * Most frequent value of each detail, by label in display order.  The vendor detail lists the most frequent
     * vendors, most frequent first, separated by commas.
     */
    public Map<String,String> getDetailValues()
    {
        Map<String,String> details = new LinkedHashMap<>();
        List<String> labels = new ArrayList<>(LABEL_ORDER);

        //Form details in their display order, then protocol details in the order they were first seen
        for(String label: mValues.keySet())
        {
            if(!labels.contains(label))
            {
                labels.add(label);
            }
        }

        for(String label: labels)
        {
            Map<String,Integer> values = mValues.get(label);

            if(values != null && !values.isEmpty() && VENDOR.equals(label))
            {
                List<Map.Entry<String,Integer>> ranked = new ArrayList<>(values.entrySet());
                ranked.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
                List<String> vendors = new ArrayList<>();

                for(int x = 0; x < Math.min(VENDOR_LIMIT, ranked.size()); x++)
                {
                    vendors.add(ranked.get(x).getKey());
                }

                details.put(label, String.join(", ", vendors));
            }
            else if(mDecisive.containsKey(label))
            {
                details.put(label, mDecisive.get(label));
            }
            else if(values != null && !values.isEmpty())
            {
                String best = null;
                int bestCount = 0;

                for(Map.Entry<String,Integer> entry: values.entrySet())
                {
                    if(entry.getValue() > bestCount)
                    {
                        best = entry.getKey();
                        bestCount = entry.getValue();
                    }
                }

                details.put(label, best);
            }
        }

        return details;
    }
}
