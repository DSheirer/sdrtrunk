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

package io.github.dsheirer.module.decode.ysf.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;

/**
 * Base YSF message.  Each message type has a parser class that parses fields on demand from the binary message.
 */
public abstract class YSFMessage implements IMessage
{
    protected static final int OCTET_0 = 0;
    protected static final int OCTET_1 = 8;
    protected static final int OCTET_2 = 16;
    protected static final int OCTET_3 = 24;
    protected static final int OCTET_4 = 32;
    protected static final int OCTET_5 = 40;
    protected static final int OCTET_6 = 48;
    protected static final int OCTET_7 = 56;
    protected static final int OCTET_8 = 64;
    protected static final int OCTET_9 = 72;
    protected static final int OCTET_10 = 80;
    protected static final int OCTET_11 = 88;
    protected static final int OCTET_12 = 96;
    protected static final int OCTET_13 = 104;
    protected static final int OCTET_14 = 112;
    protected static final int OCTET_15 = 120;
    protected static final int OCTET_16 = 128;
    protected static final int OCTET_17 = 136;
    protected static final int OCTET_18 = 144;
    protected static final int OCTET_19 = 152;
    /**
     * Callsign field length in characters (octets)
     */
    protected static final int CALLSIGN_LENGTH = 10;
    /**
     * Radio ID and remarks field length in characters (octets)
     */
    protected static final int RADIO_ID_LENGTH = 5;

    private final CorrectedBinaryMessage mMessage;
    private final FrameInformation mFrameInformation;
    private final long mTimestamp;
    private boolean mValid;

    /**
     * Constructs an instance
     * @param message binary content
     * @param frameInformation (FICH) from the frame that carried the message
     * @param timestamp of the frame
     * @param valid true if the message content passed error detection
     */
    protected YSFMessage(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp,
                         boolean valid)
    {
        mMessage = message;
        mFrameInformation = frameInformation;
        mTimestamp = timestamp;
        mValid = valid;
    }

    /**
     * Message type
     */
    public abstract YSFMessageType getMessageType();

    /**
     * Binary message content
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * Frame information channel (FICH) of the frame that carried this message.
     */
    public FrameInformation getFrameInformation()
    {
        return mFrameInformation;
    }

    @Override
    public long getTimestamp()
    {
        return mTimestamp;
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    /**
     * Sets the valid flag
     */
    public void setValid(boolean valid)
    {
        mValid = valid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.YSF;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    /**
     * Message prefix with the CRC status and the frame information summary.
     */
    protected StringBuilder getMessageBuilder()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        if(mFrameInformation != null)
        {
            sb.append(mFrameInformation.getSummary()).append(" ");
        }

        return sb;
    }

    /**
     * Parses a fixed length ASCII text field from the message.  Trailing spaces and nulls are removed and
     * non-printable characters are shown as a period.
     * @param offset of the first character (octet)
     * @param characters count of characters (octets)
     * @return parsed text
     */
    protected String getText(int offset, int characters)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < characters; x++)
        {
            int start = offset + x * 8;
            int value = getMessage().getInt(start, start + 7);
            sb.append(value >= 0x20 && value < 0x7F ? (char)value : (value == 0 ? ' ' : '.'));
        }

        return sb.toString().stripTrailing();
    }

    /**
     * Indicates if the callsign or radio ID field value addresses all stations: blank, all asterisks (the Yaesu
     * radio default for group/CQ calls) or ALL.
     */
    public static boolean isAllStations(String value)
    {
        if(value == null || value.isBlank() || value.equalsIgnoreCase("ALL"))
        {
            return true;
        }

        return value.chars().allMatch(c -> c == '*');
    }
}
