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

package io.github.dsheirer.gui.playlist.radioreference;

import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.ScrambleParameters;
import io.github.dsheirer.rrapi.type.RadioNetwork;
import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.identifier.talkgroup.LTRTalkgroup;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.identifier.talkgroup.UnknownTalkgroupIdentifier;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.dmr.channel.TimeslotFrequency;
import io.github.dsheirer.module.decode.dmr.identifier.DMRTalkgroup;
import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.module.decode.mpt1327.identifier.MPT1327Talkgroup;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNTalkgroupIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.passport.identifier.PassportTalkgroup;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.identifier.talkgroup.LTRTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.MPT1327TalkgroupFormatter;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.rrapi.type.Flavor;
import io.github.dsheirer.rrapi.type.Site;
import io.github.dsheirer.rrapi.type.SiteFrequency;
import io.github.dsheirer.rrapi.type.System;
import io.github.dsheirer.rrapi.type.SystemInformation;
import io.github.dsheirer.rrapi.type.Tag;
import io.github.dsheirer.rrapi.type.Talkgroup;
import io.github.dsheirer.rrapi.type.Type;
import io.github.dsheirer.rrapi.type.Voice;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Utility class for decoding type, flavor and voice for systems and formatting talkgroups according to user preferences.
 */
public class RadioReferenceDecoder
{
    private static final Logger mLog = LoggerFactory.getLogger(RadioReferenceDecoder.class);

    //Downlink frequencies in MHz of the 900 MHz trunking band
    private static final double NINE_HUNDRED_BAND_MINIMUM = 935.0;
    private static final double NINE_HUNDRED_BAND_MAXIMUM = 941.0;

    private Settings mSettings;
    private Map<Integer,Flavor> mFlavorMap;
    private Map<Integer,Tag> mTagMap;
    private Map<Integer,Type> mTypeMap;
    private Map<Integer,Voice> mVoiceMap;

    /**
     * Constructs an instance
     * @param settings for settings lookup
     * @param typeMap from radio reference
     * @param flavorMap from radio reference
     * @param voiceMap from radio reference
     * @param tagMap from radio reference
     */
    public RadioReferenceDecoder(Settings settings, Map<Integer,Type> typeMap,
                                 Map<Integer,Flavor> flavorMap, Map<Integer,Voice> voiceMap, Map<Integer,Tag> tagMap)
    {
        mSettings = settings;
        mTypeMap = typeMap;
        mFlavorMap = flavorMap;
        mVoiceMap = voiceMap;
        mTagMap = tagMap;
    }

    /**
     * Converts radio reference formatted talkgroup values to sdrtrunk decimal format
     * @param talkgroup to convert
     * @param system to identify the protocol
     * @return sdrtrunk formatted decimal value
     */
    public int getTalkgroupValue(Talkgroup talkgroup, System system)
    {
        Protocol protocol = getProtocol(system);

        switch(protocol)
        {
            case LTR:
                int value = talkgroup.getDecimalValue();
                int area = (value >= 100000 ? 1 : 0);
                int home = ((value % 100000) / 1000);
                int group = (value % 1000);
                return LTRTalkgroup.create(area, home, group);
            case MPT1327:
                int mptValue = talkgroup.getDecimalValue();
                int prefix = (mptValue / 10000);
                int ident = (mptValue % 10000);
                return MPT1327Talkgroup.encode(prefix, ident);
            default:
                return talkgroup.getDecimalValue();
        }
    }

    /**
     * Converts the talkgroup value to the format used by radio reference
     * @param value of the talkgroup
     * @param protocol for the talkgroup
     * @return radio reference formatted talkgroup
     */
    public static int convertToRadioReferenceTalkgroup(int value, Protocol protocol)
    {
        switch(protocol)
        {
            case LTR:
                int area = LTRTalkgroupFormatter.getArea(value);
                int home = LTRTalkgroupFormatter.getLcn(value);
                int group = LTRTalkgroupFormatter.getTalkgroup(value);
                return (area * 100000) + (home * 1000) + group;
            case MPT1327:
                int prefix = MPT1327TalkgroupFormatter.getPrefix(value);
                int ident = MPT1327TalkgroupFormatter.getIdent(value);
                return (prefix * 10000) + ident;
            default:
                return value;
        }
    }

    /**
     * Creates a talkgroup identifier for the talkgroup using the protocol for the system
     * @param talkgroup with value
     * @param system with protocol
     * @return identifier
     */
    public TalkgroupIdentifier getIdentifier(Talkgroup talkgroup, System system)
    {
        Protocol protocol = getProtocol(system);
        int value = getTalkgroupValue(talkgroup, system);

        switch(protocol)
        {
            case APCO25:
                return APCO25Talkgroup.create(value);
            case DMR:
                return DMRTalkgroup.create(value);
            case EDACS:
                Flavor flavor = getFlavor(system);
                return flavor != null && !isExtendedAddressing(flavor.getName()) ? new EDACSStandardTalkgroup(value) :
                    new EDACSTalkgroup(value);
            case LTR:
                return LTRTalkgroup.create(value);
            case MPT1327:
                return MPT1327Talkgroup.createTo(value);
            case MOTOROLA_TYPE_II:
                return new MotorolaTypeIITalkgroup(value);
            case NXDN:
                return NXDNTalkgroupIdentifier.createTo(value);
            case OPENSKY:
                return new OpenSkyTalkgroupIdentifier(value);
            case TETRA:
                return TetraTalkgroupIdentifier.createTo(value);
            case PASSPORT:
                return PassportTalkgroup.create(value);
            default:
                return UnknownTalkgroupIdentifier.create(value);
        }
    }

    /**
     * Creates a talkgroup alias identifier for the specified radio reference talkgroup and system protocol
     * @param talkgroup to alias
     * @param system to identify the protocol
     * @return aliased talkgroup
     */
    public io.github.dsheirer.alias.id.talkgroup.Talkgroup getTalkgroupAliasId(Talkgroup talkgroup, System system)
    {
        Protocol protocol = getProtocol(system);
        int value = getTalkgroupValue(talkgroup, system);
        return new io.github.dsheirer.alias.id.talkgroup.Talkgroup(protocol, value);
    }

    /**
     * Creates an alias for the specified radio reference talkgroup and a talkgroup alias id for the value.
     * @param talkgroup to alias
     * @param system to identify the protocol
     * @param aliasList for the alias
     * @param group for the alias (optional null)
     * @return alias
     */
    public Alias createAlias(Talkgroup talkgroup, System system, String aliasList, String group)
    {
        Alias alias = new Alias(talkgroup.getAlphaTag());
        alias.setAliasListName(aliasList);
        alias.setGroup(group);
        alias.addAliasID(getTalkgroupAliasId(talkgroup, system));
        return alias;
    }

    /**
     * Formats the talkgroup value according to the system's protocol and user preferences
     */
    public String format(Talkgroup talkgroup, System system)
    {
        return mSettings.getTalkgroupFormatSettings().format(getIdentifier(talkgroup, system));
    }

    /**
     * Looks up the tags for the talkgroup.
     *
     * Note: even though the talkgroup has an array of tags, each tag only has a tag value and not a tag description,
     * so we have to replace the tag with a lookup tag.
     * @param talkgroup that optionally contains a tags array
     * @return tags identified for the talkgroup
     */
    public List<Tag> getTags(Talkgroup talkgroup)
    {
        List<Tag> tags = new ArrayList<>();

        if(talkgroup != null && talkgroup.getTags() != null)
        {
            for(Tag tag: talkgroup.getTags())
            {
                tags.add(mTagMap.get(tag.getTagId()));
            }
        }

        return tags;
    }

    /**
     * Provides the radio reference Type for the system
     */
    public Type getType(System system)
    {
        if(system != null)
        {
            return mTypeMap.get(system.getTypeId());
        }

        return null;
    }

    /**
     * Provides the radio reference Type for the system information instance
     */
    public Type getType(SystemInformation systemInformation)
    {
        if(systemInformation != null)
        {
            return mTypeMap.get(systemInformation.getTypeId());
        }

        return null;
    }

    /**
     * Provides the radio reference Flavor for the system
     */
    public Flavor getFlavor(System system)
    {
        if(system != null)
        {
            return mFlavorMap.get(system.getFlavorId());
        }

        return null;
    }

    /**
     * Provides the radio reference Flavor for the system information instance
     */
    public Flavor getFlavor(SystemInformation systemInformation)
    {
        if(systemInformation != null)
        {
            return mFlavorMap.get(systemInformation.getFlavorId());
        }

        return null;
    }

    /**
     * Provides the radio reference voice/traffic channel protocol for the system
     */
    public Voice getVoice(System system)
    {
        if(system != null)
        {
            return mVoiceMap.get(system.getVoiceId());
        }

        return null;
    }

    /**
     * Indicates if the system has a protocol supported by sdrtrunk
     */
    public boolean hasSupportedProtocol(System system)
    {
        return getProtocol(system) != Protocol.UNKNOWN;
    }

    /**
     * Indicates if this is an LTR (standard, net or passport) system
     */
    public boolean isLTR(System system)
    {
        return getType(system) != null && getType(system).getName().toLowerCase().contentEquals("ltr");
    }

    /**
     * Indicates if each frequency of the system's sites needs its own channel: LTR, where every repeater carries its
     * own trunking data, and OpenSky, where the decoder doesn't follow calls to other frequencies.
     */
    public boolean isRepeaterSystem(System system)
    {
        return isLTR(system) || getProtocol(system) == Protocol.OPENSKY;
    }

    /**
     * Indicates if the voice type is one that the Motorola Type II decoder follows: analog, or analog mixed with
     * APCO25.  The decoder follows the analog calls of a mixed system and reports the APCO25 calls without
     * decoding them.  A system that is exclusively APCO25 voice is handled as a hybrid system.
     */
    private static boolean isMotorolaTypeIIVoice(Voice voice)
    {
        return voice != null && isMotorolaTypeIIVoice(voice.getName());
    }

    /**
     * Indicates if the voice type name is one that the Motorola Type II decoder follows.
     * @param voiceName of the radio reference voice type, which can be null
     */
    static boolean isMotorolaTypeIIVoice(String voiceName)
    {
        return voiceName != null && (voiceName.contentEquals("Analog") || voiceName.contentEquals("Analog/FM") ||
            voiceName.contentEquals("Analog and APCO-25 Common Air Interface"));
    }

    /**
     * Indicates if the system is a hybrid Motorola system using a legacy Type II control channel with
     * APCO25 CAI voice channels.
     */
    public boolean isHybridMotorolaP25(System system)
    {
        return getType(system) != null && getType(system).getName().contentEquals("Motorola") &&
            getProtocol(system) == Protocol.APCO25;
    }

    /**
     * Indicates if the site is a simulcast site.
     * @param site to inspect
     * @return true if the site employs LSM modulation
     */
    public boolean isLSM(Site site)
    {
        if(site != null)
        {
            if(site.getModulation() != null && site.getModulation().contentEquals("LSM"))
            {
                return true;
            }
            else if(site.getDescription() != null && site.getDescription().contains("Simulcast"))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Indicates if the specified site is a DMR Connect Plus site that has site frequencies that can be converted
     * to timeslot frequencies
     * @param systemInformation to determine the system type
     * @param site containing site frequencies
     */
    public boolean hasTimeslotFrequencies(SystemInformation systemInformation, Site site)
    {
        Type type = getType(systemInformation);
        Flavor flavor = getFlavor(systemInformation);
        return type != null && flavor != null && type.getName().contains("DMR") && !site.getSiteFrequencies().isEmpty();
    }

    /**
     * Creates a list of timeslot to frequency mappings from the radio reference site's list of site frequencies for a
     * MotoTRBO Connect Plus site
     * @param systemInformation to detect the system type (DMR) and flavor (Connect Plus).
     * @param site containing 1 or more site frequencies
     * @return list of timeslot frequency mappings or an empty list.
     */
    public List<TimeslotFrequency> getTimeslotFrequencies(SystemInformation systemInformation, Site site)
    {
        if(hasTimeslotFrequencies(systemInformation, site))
        {
            List<TimeslotFrequency> frequencies = new ArrayList<>();

            for(SiteFrequency siteFrequency: site.getSiteFrequencies())
            {
                int lcn = siteFrequency.getLogicalChannelNumber();

                if(siteFrequency.getChannelId() != null)
                {
                    try
                    {
                        lcn = Integer.parseInt(siteFrequency.getChannelId());
                    }
                    catch(Exception e)
                    {
                        //Do nothing, we couldn't parse the LSN from the channel ID value
                    }
                }

                TimeslotFrequency timeslotFrequency = new TimeslotFrequency();
                timeslotFrequency.setNumber(lcn);
                timeslotFrequency.setDownlinkFrequency(siteFrequency.getFrequencyHz());
                frequencies.add(timeslotFrequency);
            }

            return frequencies;
        }

        return Collections.emptyList();
    }

    /**
     * Indicates if the specified site is an NXDN site that has site frequencies that can be converted
     * to channel frequency map
     * @param systemInformation to determine the system type
     * @param site containing site frequencies
     */
    public boolean hasChannelMap(SystemInformation systemInformation, Site site)
    {
        Type type = getType(systemInformation);
        return type != null && type.getName().contains("NXDN") && !site.getSiteFrequencies().isEmpty();
    }

    /**
     * Creates a channel frequency map listing from the radio reference site's list of site frequencies for the site
     * @param systemInformation to detect the system type (NXDN)
     * @param site containing 1 or more site frequencies
     * @return list of timeslot frequency mappings or an empty list.
     */
    public List<ChannelFrequency> getChannelMap(SystemInformation systemInformation, Site site)
    {
        if(hasChannelMap(systemInformation, site))
        {
            List<ChannelFrequency> frequencies = new ArrayList<>();

            for(SiteFrequency siteFrequency: site.getSiteFrequencies())
            {
                int lcn = siteFrequency.getLogicalChannelNumber();

                if(siteFrequency.getChannelId() != null)
                {
                    try
                    {
                        lcn = Integer.parseInt(siteFrequency.getChannelId());
                    }
                    catch(Exception e)
                    {
                        //Do nothing, we couldn't parse the LSN from the channel ID value
                    }
                }

                frequencies.add(new ChannelFrequency(lcn, siteFrequency.getFrequencyHz(), 0));
            }

            return frequencies;
        }

        return Collections.emptyList();
    }

    /**
     * Identifies the sdrtrunk protocol used by the system.
     * @param system to identify
     * @return protocol or UNKNOWN if the protocol is not supported by sdrtrunk.
     */
    public Protocol getProtocol(System system)
    {
        if(system == null)
        {
            return Protocol.UNKNOWN;
        }

        Type type = getType(system);
        Flavor flavor = getFlavor(system);
        Voice voice = getVoice(system);

        switch(type.getName())
        {
            case "DMR":
                return Protocol.DMR;
            case "LTR":
                if(flavor != null)
                {
                    if(flavor.getName().contentEquals("Standard") || flavor.getName().contentEquals("Net"))
                    {
                        return Protocol.LTR;
                    }
                    else if(flavor.getName().contentEquals("Passport"))
                    {
                        return Protocol.PASSPORT;
                    }
                }
                return Protocol.LTR;
            case "MPT-1327":
                return Protocol.MPT1327;
            case "Project 25":
                return Protocol.APCO25;
            case "Motorola":
                if(isMotorolaTypeIIVoice(voice))
                {
                    return Protocol.MOTOROLA_TYPE_II;
                }
                else if(voice.getName().contentEquals("APCO-25 Common Air Interface Exclusive"))
                {
                    return Protocol.APCO25;
                }
                break;
            case "NXDN":
                return Protocol.NXDN;
            case "EDACS":
                //EDACS SCAT is not supported
                if(flavor == null || !isSupportedEDACS(flavor.getName()))
                {
                    break;
                }
                return Protocol.EDACS;
            case "TETRA":
                return Protocol.TETRA;
            case "OpenSky":
                //Only 9600 baud OpenSky is supported
                if(flavor == null || !isSupportedOpenSky(flavor.getName()))
                {
                    break;
                }
                return Protocol.OPENSKY;
            case "Midland CMS":
            case "iDEN":
            case "SmarTrunk":
            case "Other":
            default:
        }

//        mLog.info("Type:" + type + " Flavor:" + flavor + " Voice:" + voice);

        return Protocol.UNKNOWN;
    }

    /**
     * Decoder type for the specified system, if supported.
     * @param system requiring a decoder type
     * @return decoder type or null.
     */
    public DecoderType getDecoderType(System system)
    {
        return getDecoderType(system, null);
    }

    /**
     * Decoder type for the specified system, if supported.
     * @param system requiring a decoder type
     * @return decoder type or null.
     */
    public DecoderType getDecoderType(System system, Site site)
    {
        Type type = getType(system);
        Flavor flavor = getFlavor(system);
        Voice voice = getVoice(system);

        if(type != null && flavor != null && voice != null)
        {
            switch(type.getName())
            {
                case "DMR":
                    return DecoderType.DMR;
                case "LTR":
                    if(flavor.getName().contentEquals("Net"))
                    {
                        return DecoderType.LTR_NET;
                    }
                    else if(flavor.getName().contentEquals("Passport"))
                    {
                        return DecoderType.PASSPORT;
                    }
                    else
                    {
                        return DecoderType.LTR;
                    }
                case "MPT-1327":
                    return DecoderType.MPT1327;
                case "Project 25":
                    if(flavor.getName().contentEquals("Phase II"))
                    {
                        return DecoderType.P25_PHASE2;
                    }
                    else if(flavor.getName().contentEquals("Phase I"))
                    {
                        return DecoderType.P25_PHASE1;
                    }
                    break;
                case "Motorola":
                    if(isMotorolaTypeIIVoice(voice))
                    {
                        return DecoderType.MOTOROLA_TYPE_II;
                    }
                    else if(voice.getName().contentEquals("APCO-25 Common Air Interface Exclusive"))
                    {
                        return DecoderType.P25_PHASE1;
                    }
                    break;
                case "NXDN":
                    return DecoderType.NXDN;

                case "EDACS":
                    //EDACS SCAT is not supported
                    if(flavor == null || !isSupportedEDACS(flavor.getName()))
                    {
                        break;
                    }
                    return DecoderType.EDACS;
                case "TETRA":
                    return DecoderType.TETRA;
                case "OpenSky":
                    //Only 9600 baud OpenSky is supported
                    if(!isSupportedOpenSky(flavor.getName()))
                    {
                        break;
                    }
                    return DecoderType.OPENSKY;
                case "Midland CMS":
                case "iDEN":
                case "SmarTrunk":
                case "Other":
                default:
            }
        }

        return null;
    }

    /**
     * Creates a channel decode configuration for the specified site.
     * @param decoderType to create
     * @param site information and frequencies
     * @param systemInformation with frequency mapping
     * @return decode configuration
     */
    public DecodeConfiguration getDecodeConfiguration(DecoderType decoderType, Site site, SystemInformation systemInformation)
    {
        if(decoderType == null)
        {
            return null;
        }

        switch(decoderType)
        {
            case DMR:
                DecodeConfigDMR dmr = new DecodeConfigDMR();
                List<TimeslotFrequency> timeslotFrequencies = getTimeslotFrequencies(systemInformation, site);
                dmr.setTimeslotMap(timeslotFrequencies);
                return dmr;
            case NXDN:
                Flavor flavor = getFlavor(systemInformation);

                TransmissionMode mode = TransmissionMode.M4800;

                /**
                 * 9600 bps Flavors
                 * ----------------------------
                 * 29 - NEXEDGE 9600
                 * 45 - Conventional Networked
                 *
                 * 4800 bps Flavors
                 * ---------------------------
                 * 11 - Narrowband Networked
                 * 42 - NEXEDGE 4800
                 * 44 - Icom IDAS Type C
                 *
                 * Type-D (also 4800 bps)  Flavors
                 * ---------------------------
                 * 36 - Icom IDAS Type D
                 * 47 - Kenwood Type D
                 */
                mode = switch(flavor.getName())
                {
                    case "NEXEDGE 9600", "Conventional Networked" -> TransmissionMode.M9600;
                    case "Icom IDAS Type D", "Kenwood Type D" -> TransmissionMode.TYPE_D;
                    default -> TransmissionMode.M4800;
                };

                DecodeConfigNXDN nxdn = new DecodeConfigNXDN(mode);
                List<ChannelFrequency> channelMap = getChannelMap(systemInformation, site);
                nxdn.setChannelMap(channelMap);
                return nxdn;
            case EDACS:
                //The RadioReference site frequencies carry the logical channel number (LCN) of each frequency
                DecodeConfigEDACS edacs = new DecodeConfigEDACS();

                //EDACS Security Key (ESK) can't be detected from the control channel, and without the setting the
                //messages of an ESK system are decoded as other messages.  The system flavor says if it is used.
                Flavor edacsFlavor = getFlavor(systemInformation);
                edacs.setEsk(edacsFlavor != null && isEsk(edacsFlavor.getName()));

                //The addressing and the control channel rate can't be detected either
                if(edacsFlavor != null)
                {
                    edacs.setAddressing(isExtendedAddressing(edacsFlavor.getName()) ? Addressing.EXTENDED :
                        Addressing.STANDARD);
                    edacs.setSignalRate(isNarrowband(edacsFlavor.getName()) ? SignalRate.NARROWBAND :
                        SignalRate.WIDEBAND);
                }

                if(site != null)
                {
                    int maximumLcn = 0;

                    for(SiteFrequency siteFrequency : site.getSiteFrequencies())
                    {
                        maximumLcn = Math.max(maximumLcn, siteFrequency.getLogicalChannelNumber());
                    }

                    if(maximumLcn > 0)
                    {
                        long[] lcnFrequencies = new long[maximumLcn];

                        for(SiteFrequency siteFrequency : site.getSiteFrequencies())
                        {
                            int lcn = siteFrequency.getLogicalChannelNumber();

                            if(lcn > 0)
                            {
                                lcnFrequencies[lcn - 1] = siteFrequency.getFrequencyHz();
                            }
                        }

                        StringBuilder sb = new StringBuilder();

                        for(int x = 0; x < maximumLcn; x++)
                        {
                            if(x > 0)
                            {
                                sb.append(",");
                            }

                            sb.append(lcnFrequencies[x]);
                        }

                        edacs.setLcnFrequencies(sb.toString());
                    }
                }

                return edacs;
            case P25_PHASE1:
                DecodeConfiguration p1config = DecoderFactory.getDecodeConfiguration(decoderType);

                if(isLSM(site))
                {
                    if(p1config instanceof DecodeConfigP25Phase1)
                    {
                        ((DecodeConfigP25Phase1)p1config).setModulation(Modulation.CQPSK);
                    }
                }
                return p1config;
            case P25_PHASE2:
                DecodeConfigP25Phase2 config = new DecodeConfigP25Phase2();

                int nac = 0;

                if(site != null && site.getNac() != null)
                {
                    try
                    {
                        nac = Integer.parseInt(site.getNac(), 16);
                    }
                    catch(Exception e)
                    {
                        //Do nothing
                    }
                }

                int wacn = 0;
                int system = 0;

                if(systemInformation != null && systemInformation.getRadioNetworks() != null &&
                    !systemInformation.getRadioNetworks().isEmpty())
                {
                    RadioNetwork radioNetwork = systemInformation.getRadioNetworks().get(0);

                    if(radioNetwork.getWacn() != null)
                    {
                        try
                        {
                            wacn = Integer.parseInt(radioNetwork.getWacn(), 16);
                        }
                        catch(Exception e)
                        {
                            //Do nothing
                        }
                    }

                    if(radioNetwork.getSystemId() != null)
                    {
                        try
                        {
                            system = Integer.parseInt(radioNetwork.getSystemId(), 16);
                        }
                        catch(Exception e)
                        {
                            //Do nothing
                        }
                    }
                }

                config.setScrambleParameters(new ScrambleParameters(wacn, system, nac));
                return config;
            case MOTOROLA_TYPE_II:
                DecodeConfigMotorolaTypeII typeII = new DecodeConfigMotorolaTypeII();
                typeII.setBandplanType(getMotorolaTypeIIBandplanType(site));
                return typeII;
            default:
                return DecoderFactory.getDecodeConfiguration(decoderType);
        }
    }

    /**
     * Sets the site number of a Motorola Type II channel configuration from the radio reference site, so that the
     * calls of another site that is received on the same control channel frequency are not followed.
     * @param config to update, which is changed only when it is a Motorola Type II configuration
     * @param site from radio reference
     * @param importSite true to set the site number, false to leave it at any site
     */
    public static void setMotorolaTypeIISite(DecodeConfiguration config, Site site, boolean importSite)
    {
        if(importSite && site != null && config instanceof DecodeConfigMotorolaTypeII typeII)
        {
            typeII.setSite(site.getSiteNumber());
        }
    }

    /**
     * Indicates if an OpenSky system flavor or site protocol name is one that the OpenSky decoder supports: 9600 baud.
     * @param name of the radio reference system flavor or site protocol
     * @return true if the name is for a supported system
     */
    public static boolean isSupportedOpenSky(String name)
    {
        return name != null && name.contains("9600");
    }

    /**
     * Indicates if an EDACS system flavor or site protocol name is one that the EDACS decoder supports: Standard,
     * Networked, Narrowband or Extended Addressing (EA).  EDACS SCAT is not supported.
     * @param name of the radio reference system flavor or site protocol
     * @return true if the name is for a supported system
     */
    public static boolean isSupportedEDACS(String name)
    {
        if(name == null)
        {
            return false;
        }

        String lower = name.toLowerCase(Locale.ROOT);
        return !lower.contains("scat") && (isExtendedAddressing(name) || isNarrowband(name) ||
            lower.contains("standard") || lower.contains("networked"));
    }

    /**
     * Indicates if an EDACS system flavor or site protocol name is for a system with 4800 baud control channels.
     * @param name of the radio reference system flavor or site protocol
     * @return true if the name is for a narrowband system
     */
    public static boolean isNarrowband(String name)
    {
        return name != null && name.toLowerCase(Locale.ROOT).contains("narrowband");
    }

    /**
     * Indicates if an EDACS system flavor or site protocol name is for an Extended Addressing (EA) system.  EDACS
     * Standard and Networked systems use other control channel messages.
     * @param name of the radio reference system flavor or site protocol
     * @return true if the name is for an Extended Addressing system
     */
    public static boolean isExtendedAddressing(String name)
    {
        if(name == null)
        {
            return false;
        }

        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("extended addressing") || lower.matches(".*\\bea\\b.*");
    }

    /**
     * Indicates if an EDACS system flavor or site protocol name is for a system that uses EDACS Security Key (ESK),
     * for example Extended Addressing w/ESK.
     * @param name of the radio reference system flavor or site protocol
     * @return true if the name is for an ESK system
     */
    public static boolean isEsk(String name)
    {
        return name != null && name.toLowerCase(Locale.ROOT).matches(".*\\besk\\b.*");
    }

    /**
     * Selects the Motorola Type II band plan from the frequencies of the site.  A site in the 800 MHz band gets the
     * rebanded plan: radio reference does not indicate which of the 800 MHz plans a system uses, and the user can
     * change it in the channel editor.
     * @param site with frequencies
     * @return band plan type
     */
    static BandplanType getMotorolaTypeIIBandplanType(Site site)
    {
        if(site != null && site.getSiteFrequencies() != null)
        {
            for(SiteFrequency siteFrequency : site.getSiteFrequencies())
            {
                if(NINE_HUNDRED_BAND_MINIMUM <= siteFrequency.getFrequency() &&
                    siteFrequency.getFrequency() <= NINE_HUNDRED_BAND_MAXIMUM)
                {
                    return BandplanType.NINE_HUNDRED;
                }
            }
        }

        return BandplanType.EIGHT_HUNDRED_REBANDED;
    }
}
