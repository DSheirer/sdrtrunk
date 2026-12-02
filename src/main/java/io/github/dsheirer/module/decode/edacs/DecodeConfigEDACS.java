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

package io.github.dsheirer.module.decode.edacs;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * EDACS decode configuration.
 *
 * The decoder is for EDACS Extended Addressing (EA) wideband (9600 baud) systems with ProVoice digital voice.  An
 * analog call is sent to the NBFM decoder, which has not been tested on a live system.  EDACS Standard and Networked
 * addressing and EDACS narrowband are not supported.
 */
public class DecodeConfigEDACS extends DecodeConfiguration
{
    public static final int TRAFFIC_CHANNEL_LIMIT_DEFAULT_EDACS = 4;
    public static final int CHANNEL_ROTATION_DELAY_MINIMUM_MS = 400;
    public static final int CHANNEL_ROTATION_DELAY_DEFAULT_MS = 2000;
    public static final int CHANNEL_ROTATION_DELAY_MAXIMUM_MS = 2000;

    /**
     * Auto follows the channel grant, so that a ProVoice call is never sent to the analog decoder, where it is heard
     * as noise.
     */
    public static final VoiceMode VOICE_MODE_DEFAULT = VoiceMode.AUTO;

    /**
     * Default ProVoice voice marker.  Other systems may use another value.
     */
    public static final String PROVOICE_VOICE_MARKER_DEFAULT = "2175";

    /**
     * Value of an LCN frequency entry that is not a frequency
     */
    public static final long NOT_A_FREQUENCY = -1;

    /**
     * Lowest value that is taken for a frequency.  A lower value is a frequency in other units, or a mistake.
     */
    public static final long MINIMUM_FREQUENCY_HZ = 1_000_000;
    private static final String FREQUENCY_SEPARATOR = ",";

    //Frequencies in Hertz are at most 10 digits, which also keeps the value within the range of a long
    private static final Pattern HERTZ = Pattern.compile("\\d{1,10}");
    private static final Pattern MEGAHERTZ = Pattern.compile("\\d{1,4}\\.\\d{1,6}");

    private String mLcnFrequencies = "";
    private long[] mFrequencies = new long[0];
    private VoiceMode mVoiceMode = VOICE_MODE_DEFAULT;
    private int mTrafficChannelPoolSize = TRAFFIC_CHANNEL_LIMIT_DEFAULT_EDACS;
    private String mProVoiceVoiceMarker = PROVOICE_VOICE_MARKER_DEFAULT;
    private boolean mEsk = false;

    /**
     * Constructs an instance
     */
    public DecodeConfigEDACS()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public DecoderType getDecoderType()
    {
        return DecoderType.EDACS;
    }

    /**
     * Frequency of each logical channel number (LCN), as a comma separated list that starts with LCN 1.  An entry is
     * a whole number of Hertz, or megahertz with a decimal point.  An LCN without a frequency is an empty or zero
     * entry.
     */
    @JacksonXmlProperty(isAttribute = false, localName = "lcnFrequencies")
    public String getLcnFrequencies()
    {
        return mLcnFrequencies;
    }

    /**
     * Sets the frequency of each logical channel number (LCN).  An entry that is not a frequency leaves its LCN
     * without one: see getLcnFrequencyProblems().
     * @param frequencies as a comma separated list that starts with LCN 1
     */
    public void setLcnFrequencies(String frequencies)
    {
        mLcnFrequencies = frequencies != null ? frequencies : "";
        String[] values = mLcnFrequencies.split(FREQUENCY_SEPARATOR);
        long[] parsed = new long[Math.min(values.length, EDACSExtendedAddressingMessage.MAXIMUM_LCN)];

        for(int x = 0; x < parsed.length; x++)
        {
            parsed[x] = Math.max(0, parseFrequency(values[x]));
        }

        mFrequencies = parsed;
    }

    /**
     * Parses one entry of the LCN frequency list.
     * @param entry to parse: a whole number of Hertz, or megahertz with a decimal point
     * @return frequency in Hertz, 0 for an empty or zero entry, or NOT_A_FREQUENCY
     */
    public static long parseFrequency(String entry)
    {
        String value = entry != null ? entry.trim() : "";
        long frequency;

        if(value.isEmpty())
        {
            return 0;
        }
        else if(HERTZ.matcher(value).matches())
        {
            frequency = Long.parseLong(value);
        }
        else if(MEGAHERTZ.matcher(value).matches())
        {
            frequency = new BigDecimal(value).movePointRight(6).longValueExact();
        }
        else
        {
            return NOT_A_FREQUENCY;
        }

        return (frequency == 0 || frequency >= MINIMUM_FREQUENCY_HZ) ? frequency : NOT_A_FREQUENCY;
    }

    /**
     * Converts an LCN frequency list that is typed one entry to a line, LCN 1 first, to the list as it is stored.
     * Spaces are removed.  A line that is megahertz with a decimal comma is stored with a decimal point.  Any other
     * comma separates entries, as it does in the stored list, so that a list pasted on one line is read as it would
     * be from the playlist.
     * @param text with one entry on each line
     * @return frequencies as a comma separated list
     */
    public static String lcnFrequenciesFromLines(String text)
    {
        String[] lines = (text != null ? text : "").stripTrailing().split("\\r?\\n", -1);
        List<String> entries = new ArrayList<>();

        for(String line : lines)
        {
            String entry = line.replaceAll("\\s", "");
            entries.add(entry.matches("\\d{1,4},\\d{1,6}") ? entry.replace(',', '.') : entry);
        }

        return String.join(FREQUENCY_SEPARATOR, entries);
    }

    /**
     * Describes each entry of an LCN frequency list that can't be used: an entry that is not a frequency, which
     * leaves its LCN without one, and entries beyond the highest LCN.
     * @param frequencies as a comma separated list that starts with LCN 1
     * @return descriptions, empty when every entry can be used
     */
    public static List<String> getLcnFrequencyProblems(String frequencies)
    {
        List<String> problems = new ArrayList<>();

        if(frequencies == null || frequencies.isBlank())
        {
            return problems;
        }

        String[] values = frequencies.split(FREQUENCY_SEPARATOR);

        for(int x = 0; x < values.length && x < EDACSExtendedAddressingMessage.MAXIMUM_LCN; x++)
        {
            if(parseFrequency(values[x]) == NOT_A_FREQUENCY)
            {
                problems.add("LCN " + (x + 1) + ": [" + values[x].trim() + "] is not a frequency");
            }
        }

        if(values.length > EDACSExtendedAddressingMessage.MAXIMUM_LCN)
        {
            problems.add(values.length + " entries: only LCN 1 to " + EDACSExtendedAddressingMessage.MAXIMUM_LCN +
                " are used");
        }

        return problems;
    }

    /**
     * Describes each entry of this configuration's LCN frequency list that can't be used.
     * @return descriptions, empty when every entry can be used
     */
    @JsonIgnore
    public List<String> getLcnFrequencyProblems()
    {
        return getLcnFrequencyProblems(mLcnFrequencies);
    }

    /**
     * Frequency for a logical channel number (LCN).
     * @param lcn logical channel number, 1-25
     * @return frequency in Hertz, or 0 if the LCN has no frequency
     */
    public long getFrequency(int lcn)
    {
        return (0 < lcn && lcn <= mFrequencies.length) ? mFrequencies[lcn - 1] : 0;
    }

    /**
     * Voice mode for traffic channels
     */
    @JacksonXmlProperty(isAttribute = false, localName = "voiceMode")
    public VoiceMode getVoiceMode()
    {
        return mVoiceMode;
    }

    /**
     * Sets the voice mode for traffic channels.
     * @param mode to use, or null for the default
     */
    public void setVoiceMode(VoiceMode mode)
    {
        mVoiceMode = mode != null ? mode : VOICE_MODE_DEFAULT;
    }

    /**
     * Voice mode for the traffic channel of a call.
     * @param digital true if the channel grant is for a digital (ProVoice) call
     * @return the configured voice mode, or in auto mode the voice mode of the grant
     */
    public VoiceMode resolveVoiceMode(boolean digital)
    {
        if(mVoiceMode == VoiceMode.AUTO)
        {
            return digital ? VoiceMode.PROVOICE : VoiceMode.ANALOG;
        }

        return mVoiceMode;
    }

    /**
     * Maximum number of simultaneous traffic channels
     */
    @JacksonXmlProperty(isAttribute = true, localName = "traffic_channel_pool_size")
    public int getTrafficChannelPoolSize()
    {
        return mTrafficChannelPoolSize;
    }

    /**
     * Sets the maximum number of simultaneous traffic channels.
     * @param size of the traffic channel pool
     */
    public void setTrafficChannelPoolSize(int size)
    {
        mTrafficChannelPoolSize = Math.max(0, size);
    }

    /**
     * The 16-bit marker, as up to 4 hexadecimal digits, that every ProVoice voice frame on the system carries.  Frames
     * without it are signalling and are not treated as voice.  Empty to treat every frame as voice.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "provoice_voice_marker")
    public String getProVoiceVoiceMarker()
    {
        return mProVoiceVoiceMarker;
    }

    /**
     * Sets the ProVoice voice marker.  A value that is not 1-4 hexadecimal digits is stored as empty.  A null value,
     * as when loading a playlist that has no voice marker, leaves the default in place.
     * @param marker as hexadecimal digits
     */
    public void setProVoiceVoiceMarker(String marker)
    {
        if(marker != null)
        {
            String trimmed = marker.trim().toUpperCase();
            mProVoiceVoiceMarker = trimmed.matches("[0-9A-F]{1,4}") ? trimmed : "";
        }
    }

    /**
     * ProVoice voice marker value, or FrameMessage.VOICE_MARKER_NONE when frames are not checked for it.
     */
    @JsonIgnore
    public int getProVoiceVoiceMarkerValue()
    {
        return mProVoiceVoiceMarker.isEmpty() ? FrameMessage.VOICE_MARKER_NONE :
            Integer.parseInt(mProVoiceVoiceMarker, 16);
    }

    /**
     * Indicates if the system uses EDACS Security Key (ESK).  An ESK control channel carries the same messages with
     * the message type changed by a fixed mask.  Voice is not affected.  ESK can't be detected from the control
     * channel, since a masked message type is also a valid message type, so the user sets it.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "esk")
    public boolean isEsk()
    {
        return mEsk;
    }

    /**
     * Sets the EDACS Security Key (ESK) setting.
     * @param esk true if the system uses ESK
     */
    public void setEsk(boolean esk)
    {
        mEsk = esk;
    }

    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        return new ChannelSpecification(50000.0, 12500, 6000.0, 7000.0);
    }
}
