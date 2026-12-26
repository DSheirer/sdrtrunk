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

package io.github.dsheirer.module.decode.dpmr.message.payload;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationFormat;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Control channel (CCH) of a superframe payload frame (clause 5.2.1.1).  Each of the four frames of a superframe
 * carries 12 bits of the called (frames 1 and 2) or calling (frames 3 and 4) address, so that receivers can join a
 * transmission late, plus the communications mode and the slow data (SLD) field.
 */
public class ControlChannel extends DPMRMessage
{
    private static final IntField FRAME_NUMBER = IntField.length2(0);
    private static final IntField ADDRESS_FRAGMENT = IntField.length12(2);
    private static final IntField COMMUNICATION_MODE = IntField.length3(14);
    private static final IntField VERSION = IntField.length2(17);
    private static final IntField COMMUNICATION_FORMAT = IntField.length2(19);
    private static final int EMERGENCY_PRIORITY = 21;
    private static final int PRESERVATION = 22;
    //Slow data in a voice superframe (M = 1): two bytes, each preceded by a continuation flag
    private static final int SLOW_DATA_CONTINUATION_1 = 23;
    private static final IntField SLOW_DATA_BYTE_1 = IntField.length8(24);
    private static final int SLOW_DATA_CONTINUATION_2 = 32;
    private static final IntField SLOW_DATA_BYTE_2 = IntField.length8(33);
    //Slow data with type 1 or 2 data (and voice + attached data): data position, format, continuation and length
    private static final IntField DATA_POSITION = IntField.length2(28);
    private static final IntField DATA_FORMAT = IntField.length4(30);
    private static final int DATA_CONTINUATION = 34;
    private static final IntField DATA_LENGTH = IntField.length6(35);

    /**
     * Constructs an instance
     * @param message 41-bit CCH content
     * @param timestamp of the frame
     * @param valid true if the CCH passed error detection
     */
    public ControlChannel(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    /**
     * Communications mode (M) field value from the message.
     */
    public static CommunicationMode getCommunicationMode(CorrectedBinaryMessage message)
    {
        return CommunicationMode.fromValue(message.getInt(COMMUNICATION_MODE));
    }

    /**
     * Frame number (FN) field value from the message.
     */
    public static int getFrameNumber(CorrectedBinaryMessage message)
    {
        return message.getInt(FRAME_NUMBER);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.CONTROL_CHANNEL;
    }

    /**
     * Frame number in the superframe (0 - 3 for frames 1 - 4)
     */
    public int getFrameNumber()
    {
        return getFrameNumber(getMessage());
    }

    /**
     * Indicates if the address fragment is part of the called party address (frames 1 and 2) or the calling party
     * address (frames 3 and 4).
     */
    public boolean isCalledPartyFragment()
    {
        return getFrameNumber() < 2;
    }

    /**
     * Indicates if the address fragment is the most significant (frames 1 and 3) or the least significant (frames 2 and
     * 4) 12 bits of the address.
     */
    public boolean isMostSignificantFragment()
    {
        return getFrameNumber() % 2 == 0;
    }

    /**
     * 12-bit address fragment
     */
    public int getAddressFragment()
    {
        return getMessage().getInt(ADDRESS_FRAGMENT);
    }

    /**
     * Communications mode (M)
     */
    public CommunicationMode getCommunicationMode()
    {
        return getCommunicationMode(getMessage());
    }

    /**
     * Version (V)
     */
    public int getVersion()
    {
        return getMessage().getInt(VERSION);
    }

    /**
     * Communications format (F)
     */
    public CommunicationFormat getCommunicationFormat()
    {
        return CommunicationFormat.fromValue(getMessage().getInt(COMMUNICATION_FORMAT));
    }

    /**
     * Emergency priority (EP)
     */
    public boolean isEmergency()
    {
        return getMessage().get(EMERGENCY_PRIORITY);
    }

    /**
     * Preservation (PM) flag, used by BS downlinks.
     */
    public boolean isPreservation()
    {
        return getMessage().get(PRESERVATION);
    }

    /**
     * Indicates if the slow data field carries user data bytes (voice + slow data mode).
     */
    public boolean hasSlowData()
    {
        return getCommunicationMode() == CommunicationMode.VOICE_SLOW_DATA;
    }

    /**
     * First slow data byte
     */
    public int getSlowDataByte1()
    {
        return getMessage().getInt(SLOW_DATA_BYTE_1);
    }

    /**
     * Indicates that the user data is terminated by the first slow data byte.
     */
    public boolean isSlowDataTerminatedByByte1()
    {
        return getMessage().get(SLOW_DATA_CONTINUATION_1);
    }

    /**
     * Second slow data byte
     */
    public int getSlowDataByte2()
    {
        return getMessage().getInt(SLOW_DATA_BYTE_2);
    }

    /**
     * Indicates that the user data is terminated by the second slow data byte.
     */
    public boolean isSlowDataTerminatedByByte2()
    {
        return getMessage().get(SLOW_DATA_CONTINUATION_2);
    }

    /**
     * Indicates if the payload of this frame is data (type 1 or 2 data, or the attached data of a voice call) per the
     * data position field.
     */
    public boolean isDataPosition()
    {
        return getMessage().getInt(DATA_POSITION) == 3;
    }

    /**
     * Type 1 or 2 data format
     */
    public String getDataFormat()
    {
        return switch(getMessage().getInt(DATA_FORMAT))
        {
            case 0 -> "STATUS TEXT";
            case 1 -> "PRE-CODED";
            case 2 -> "FREE TEXT";
            case 3 -> "SHORT FILE";
            case 4 -> "USER DEFINED 1";
            case 5 -> "USER DEFINED 2";
            case 6 -> "USER DEFINED 3";
            case 7 -> "USER DEFINED 4";
            default -> "RESERVED";
        };
    }

    /**
     * Indicates if the type 1 or 2 data finishes in this frame.
     */
    public boolean isDataFinished()
    {
        return getMessage().get(DATA_CONTINUATION);
    }

    /**
     * Type 1 or 2 data length field value
     */
    public int getDataLength()
    {
        return getMessage().getInt(DATA_LENGTH);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" FRAME:").append(getFrameNumber() + 1);
        sb.append(isCalledPartyFragment() ? " TO" : " FROM");
        sb.append(isMostSignificantFragment() ? " MSB:" : " LSB:");
        sb.append(String.format("%03X", getAddressFragment()));
        sb.append(" MODE:").append(getCommunicationMode());
        sb.append(" FORMAT:").append(getCommunicationFormat());

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        if(isPreservation())
        {
            sb.append(" PRESERVED");
        }

        if(hasSlowData())
        {
            sb.append(String.format(" SLOW DATA:%02X%s %02X%s", getSlowDataByte1(),
                isSlowDataTerminatedByByte1() ? "(END)" : "", getSlowDataByte2(),
                isSlowDataTerminatedByByte2() ? "(END)" : ""));
        }
        else if(getCommunicationMode() == CommunicationMode.DATA_TYPE_1 ||
            getCommunicationMode() == CommunicationMode.DATA_TYPE_2 ||
            getCommunicationMode() == CommunicationMode.VOICE_ATTACHED_DATA)
        {
            sb.append(isDataPosition() ? " DATA:" + getDataFormat() + " LENGTH:" + getDataLength() +
                (isDataFinished() ? " FINISHED" : "") : " NO DATA");
        }

        return sb.toString();
    }
}
