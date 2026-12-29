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

package io.github.dsheirer.settings.identifier;

import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.settings.AbstractSettings;
import io.github.dsheirer.settings.SettingsType;
import io.github.dsheirer.settings.identifier.talkgroup.APCO25TalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.AnalogTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.DMRTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.EDACSTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.FleetsyncTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.LTRTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.MPT1327TalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.MotorolaTypeIITalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.MDC1200RadioFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.PagerCapcodeFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.NXDNTalkgroupFormatter;
import io.github.dsheirer.settings.identifier.talkgroup.PassportTalkgroupFormatter;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Specifies and applies settings for formatting identifiers
 */
public class TalkgroupFormatSettings extends AbstractSettings
{
    private static final Logger LOGGER = LoggerFactory.getLogger(TalkgroupFormatSettings.class);
    private final Map<Protocol,IntegerFormat> mTalkgroupFormatProtocolMap = new EnumMap<>(Protocol.class);
    private final Map<Protocol,Boolean> mTalkgroupFixedWidthProtocolMap = new EnumMap<>(Protocol.class);

    /**
     * Constructs an instance of identifier formatting setting.
     *
     * @param updateListener to be notified when this setting is updated
     */
    public TalkgroupFormatSettings(Listener<SettingsType> updateListener)
    {
        super(updateListener);
        loadProperties();
    }

    /**
     * Formats an identifier
     *
     * @param identifier to format
     * @return formatted string representing the identifier or null if the identifier is null
     */
    public String format(Identifier identifier)
    {
        if(identifier == null)
        {
            return null;
        }

        switch(identifier.getForm())
        {
            case TALKGROUP:
                if(identifier instanceof TalkgroupIdentifier)
                {
                    return formatTalkgroupIdentifier((TalkgroupIdentifier)identifier);
                }
                break;
            case PATCH_GROUP:
                if(identifier instanceof PatchGroupIdentifier)
                {
                    return formatPatchGroupIdentifier((PatchGroupIdentifier)identifier);
                }
                break;
            case RADIO:
                if(identifier instanceof RadioIdentifier)
                {
                    return formatRadioIdentifier((RadioIdentifier)identifier);
                }
                break;
        }

        return identifier.toString();
    }

    @Override
    public SettingsType getSettingsType()
    {
        return SettingsType.TALKGROUP_FORMAT;
    }

    /**
     * Loads persisted properties on startup
     */
    private void loadProperties()
    {
        for(Protocol protocol : Protocol.IDENTIFIER_FORMAT_PROTOCOLS)
        {
            mTalkgroupFixedWidthProtocolMap.put(protocol, Setting.TALKGROUP_FIXED_WIDTH.with(protocol.name()).getBoolean(getDefaultFixedWidth(protocol)));

            try
            {
                String format = Setting.TALKGROUP_FORMAT.with(protocol.name()).get(getDefaultFormat(protocol).name());
                mTalkgroupFormatProtocolMap.put(protocol, IntegerFormat.valueOf(format));
            }
            catch(Exception e)
            {
                //If there is a problem parsing the enum entry, default to DECIMAL
                mTalkgroupFormatProtocolMap.put(protocol, getDefaultFormat(protocol));
            }
        }
    }

    /**
     * Default format for each protocol
     */
    public static IntegerFormat getDefaultFormat(Protocol protocol)
    {
        switch(protocol)
        {
            case FLEETSYNC:
            case LTR:
            case LTR_NET:
            case MPT1327:
                return IntegerFormat.FORMATTED;
            case AM:
            case APCO25:
            case DMR:
            case EDACS:
            case FLEX:
            case MDC1200:
            case MOTOROLA_TYPE_II:
            case NBFM:
            case NXDN:
            case OPENSKY:
            case PASSPORT:
            case POCSAG:
            case DPMR:
            case TETRA:
            case TETRAPOL:
            case YSF:
            case UNKNOWN:
                return IntegerFormat.DECIMAL;
            default:
                LOGGER.warn("Unrecognized protocol for default format: " + protocol);
                return IntegerFormat.DECIMAL;
        }
    }

    public static Set<IntegerFormat> getFormats(Protocol protocol)
    {
        switch(protocol)
        {
            case FLEETSYNC:
            case LTR:
            case LTR_NET:
            case MPT1327:
                return IntegerFormat.DECIMAL_FORMATTED;
            case EDACS:
                return IntegerFormat.DECIMAL_FORMATTED_HEXADECIMAL;
            case OPENSKY:
                //The radio ID is sent as decimal digits
                return EnumSet.of(IntegerFormat.DECIMAL);
            case AM:
            case APCO25:
            case DMR:
            case FLEX:
            case MDC1200:
            case MOTOROLA_TYPE_II:
            case NBFM:
            case NXDN:
            case PASSPORT:
            case POCSAG:
            case DPMR:
            case TETRA:
            case TETRAPOL:
            case YSF:
            case UNKNOWN:
                return IntegerFormat.DECIMAL_HEXADECIMAL;
            default:
//                mLog.warn("Unrecognized protocol for talkgroup/radio formatting: " + protocol);
                return IntegerFormat.DECIMAL_HEXADECIMAL;
        }
    }

    public static boolean getDefaultFixedWidth(Protocol protocol)
    {
        switch(protocol)
        {
            case FLEX:
            case MDC1200:
            case OPENSKY:
            case PASSPORT:
            case POCSAG:
            case YSF:
                return false;
            case AM:
            case APCO25:
            case DMR:
            case EDACS:
            case FLEETSYNC:
            case LTR:
            case LTR_NET:
            case MPT1327:
            case MOTOROLA_TYPE_II:
            case NBFM:
            case NXDN:
            case DPMR:
            case TETRA:
            case TETRAPOL:
                return true;
            case UNKNOWN:
            default:
                LOGGER.warn("Unrecognized protocol for default/fixed width: " + protocol);
                return true;
        }
    }

    /**
     * User setting for formatting talkgroups for the specified protocol
     *
     * @param protocol specified
     * @return format
     */
    public IntegerFormat getTalkgroupFormat(Protocol protocol)
    {
        IntegerFormat format = null;

        if(mTalkgroupFormatProtocolMap.containsKey(protocol))
        {
            format = mTalkgroupFormatProtocolMap.get(protocol);
        }

        if(format == null || !getFormats(protocol).contains(format))
        {
            format = getDefaultFormat(protocol);
        }

        return format;
    }

    /**
     * Sets the formatting for talkgroup identifiers by protocol
     *
     * @param protocol for the talkgroup
     * @param talkgroupFormat
     */
    public void setTalkgroupFormat(Protocol protocol, IntegerFormat talkgroupFormat)
    {
        IntegerFormat existing = mTalkgroupFormatProtocolMap.get(protocol);

        if(existing == null || existing != talkgroupFormat)
        {
            mTalkgroupFormatProtocolMap.put(protocol, talkgroupFormat);
            Setting.TALKGROUP_FORMAT.with(protocol.name()).put(talkgroupFormat.name());
            notifySettingsUpdated();
        }
    }

    /**
     * Sets the fixed-width for talkgroup identifiers by protocol
     *
     * @param protocol for the talkgroup
     * @param fixedWidth
     */
    public void setTalkgroupFormat(Protocol protocol, boolean fixedWidth)
    {
        mTalkgroupFixedWidthProtocolMap.put(protocol, fixedWidth);
        Setting.TALKGROUP_FIXED_WIDTH.with(protocol.name()).putBoolean(fixedWidth);
        notifySettingsUpdated();
    }

    /**
     * Indicates if talkgroups for the specified protocol should be prepadded to a fixed length using '0' padding characters
     *
     * @param protocol to prepad
     * @return true if the talkgroups should be fixed length/prepadded.
     */
    public boolean isTalkgroupFixedWidth(Protocol protocol)
    {
        Boolean fixedWidth = mTalkgroupFixedWidthProtocolMap.get(protocol);

        if(fixedWidth == null)
        {
            fixedWidth = false;
        }

        return fixedWidth;
    }

    /**
     * Sets the talkgroup for the specified protocol to the fixed width argument.
     *
     * @param protocol to set
     * @param fixedWidth true for prepadded (0) fixed width values or false for no prepadding.
     */
    public void setTalkgroupFixedWidth(Protocol protocol, boolean fixedWidth)
    {
        if(isTalkgroupFixedWidth(protocol) != fixedWidth)
        {
            mTalkgroupFixedWidthProtocolMap.put(protocol, fixedWidth);
            Setting.TALKGROUP_FIXED_WIDTH.with(protocol.name()).putBoolean(fixedWidth);
            notifySettingsUpdated();
        }
    }

    /**
     * Formats the identifier according to user specified settings for number format and length.
     *
     * @param talkgroupIdentifier to format
     * @return formatted talkgroups
     */
    private String formatTalkgroupIdentifier(TalkgroupIdentifier talkgroupIdentifier)
    {
        switch(talkgroupIdentifier.getProtocol())
        {
            case AM:
                return AnalogTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.AM),
                        isTalkgroupFixedWidth(Protocol.AM));
            case APCO25:
                return APCO25TalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.APCO25),
                    isTalkgroupFixedWidth(Protocol.APCO25));
            case DMR:
                return DMRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.DMR),
                    isTalkgroupFixedWidth(Protocol.DMR));
            case EDACS:
                return EDACSTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.EDACS),
                    isTalkgroupFixedWidth(Protocol.EDACS));
            case FLEETSYNC:
                return FleetsyncTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.FLEETSYNC),
                    isTalkgroupFixedWidth(Protocol.FLEETSYNC));
            case LTR:
                return LTRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.LTR),
                    isTalkgroupFixedWidth(Protocol.LTR));
            case MOTOROLA_TYPE_II:
                return MotorolaTypeIITalkgroupFormatter.format(talkgroupIdentifier,
                    getTalkgroupFormat(Protocol.MOTOROLA_TYPE_II), isTalkgroupFixedWidth(Protocol.MOTOROLA_TYPE_II));
            case MPT1327:
                return MPT1327TalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.MPT1327),
                    isTalkgroupFixedWidth(Protocol.MPT1327));
            case NBFM:
                return AnalogTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.NBFM),
                        isTalkgroupFixedWidth(Protocol.NBFM));
            case NXDN:
                return NXDNTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.NXDN),
                        isTalkgroupFixedWidth(Protocol.NXDN));
            case OPENSKY:
                return DMRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.OPENSKY),
                    isTalkgroupFixedWidth(Protocol.OPENSKY));
            case DPMR:
                return DMRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.DPMR),
                    isTalkgroupFixedWidth(Protocol.DPMR));
            case TETRA:
                return DMRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.TETRA),
                    isTalkgroupFixedWidth(Protocol.TETRA));
            case TETRAPOL:
                return DMRTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.TETRAPOL),
                    isTalkgroupFixedWidth(Protocol.TETRAPOL));
            case YSF:
                return AnalogTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.YSF),
                    isTalkgroupFixedWidth(Protocol.YSF));
            case PASSPORT:
                return PassportTalkgroupFormatter.format(talkgroupIdentifier, getTalkgroupFormat(Protocol.PASSPORT),
                    isTalkgroupFixedWidth(Protocol.PASSPORT));
            default:
                return talkgroupIdentifier.toString();
        }
    }

    /**
     * Formats the identifier according to user specified settings for number format and length.
     *
     * @param patchGroupIdentifier to format
     * @return formatted talkgroups
     */
    private String formatPatchGroupIdentifier(PatchGroupIdentifier patchGroupIdentifier)
    {
        switch(patchGroupIdentifier.getProtocol())
        {
            case APCO25:
                return APCO25TalkgroupFormatter.format(patchGroupIdentifier, getTalkgroupFormat(Protocol.APCO25),
                    isTalkgroupFixedWidth(Protocol.APCO25));
            case OPENSKY:
                PatchGroup patchGroup = patchGroupIdentifier.getValue();
                return "P:" + formatTalkgroupIdentifier(patchGroup.getPatchGroup()) +
                    patchGroup.getPatchedTalkgroupIdentifiers().stream().map(this::formatTalkgroupIdentifier)
                        .collect(Collectors.joining(",", "[", "]"));
            default:
                return patchGroupIdentifier.toString();
        }
    }

    /**
     * Formats the identifier according to user specified settings for number format and length.
     *
     * @param radioIdentifier to format
     * @return formatted radio ID
     */
    private String formatRadioIdentifier(RadioIdentifier radioIdentifier)
    {
        switch(radioIdentifier.getProtocol())
        {
            case APCO25:
                return APCO25TalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.APCO25),
                    isTalkgroupFixedWidth(Protocol.APCO25));
            case DMR:
                return DMRTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.DMR),
                    isTalkgroupFixedWidth(Protocol.DMR));
            case EDACS:
                return EDACSTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.EDACS),
                    isTalkgroupFixedWidth(Protocol.EDACS));
            case MDC1200:
                return MDC1200RadioFormatter.format(radioIdentifier.getValue(), getTalkgroupFormat(Protocol.MDC1200),
                    isTalkgroupFixedWidth(Protocol.MDC1200));
            case MOTOROLA_TYPE_II:
                return MotorolaTypeIITalkgroupFormatter.format(radioIdentifier,
                    getTalkgroupFormat(Protocol.MOTOROLA_TYPE_II), isTalkgroupFixedWidth(Protocol.MOTOROLA_TYPE_II));
            case NXDN:
                return NXDNTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.NXDN),
                        isTalkgroupFixedWidth(Protocol.NXDN));
            case FLEX:
            case POCSAG:
                return PagerCapcodeFormatter.format(radioIdentifier.getValue(),
                    getTalkgroupFormat(radioIdentifier.getProtocol()), isTalkgroupFixedWidth(radioIdentifier.getProtocol()));
            case DPMR:
                return DMRTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.DPMR),
                    isTalkgroupFixedWidth(Protocol.DPMR));
            case TETRA:
                return DMRTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.TETRA),
                    isTalkgroupFixedWidth(Protocol.TETRA));
            case PASSPORT:
                return PassportTalkgroupFormatter.format(radioIdentifier, getTalkgroupFormat(Protocol.PASSPORT),
                    isTalkgroupFixedWidth(Protocol.PASSPORT));
            default:
                return radioIdentifier.toString();
        }
    }
}
