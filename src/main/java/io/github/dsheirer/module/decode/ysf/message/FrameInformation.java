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
import io.github.dsheirer.bits.IntField;

/**
 * Frame Information Channel (FICH) carried by every YSF frame: 32 bits of frame information followed by a 16-bit
 * CRC.  Describes the frame type, data type, frame and block numbering, routing and the digital group ID.
 */
public class FrameInformation
{
    private static final IntField FRAME_INDICATOR = IntField.length2(0);
    private static final IntField CALLSIGN_INFORMATION = IntField.length2(2);
    private static final IntField CALL_MODE = IntField.length2(4);
    private static final IntField BLOCK_NUMBER = IntField.length2(6);
    private static final IntField BLOCK_TOTAL = IntField.length2(8);
    private static final IntField FRAME_NUMBER = IntField.length3(10);
    private static final IntField FRAME_TOTAL = IntField.length3(13);
    private static final int NARROW_DEVIATION = 17;
    private static final IntField MESSAGE_ROUTING = IntField.length3(18);
    private static final int VOIP = 21;
    private static final IntField DATA_TYPE = IntField.length2(22);
    private static final int SQUELCH_CODE_DISABLED = 24;
    private static final IntField DIGITAL_GROUP_ID = IntField.length7(25);

    private final CorrectedBinaryMessage mMessage;
    private final boolean mValid;
    private final boolean mPredicted;

    /**
     * Constructs an instance
     * @param message containing the 48-bit FICH content (32 information bits and CRC)
     * @param valid true if the CRC passed
     * @param predicted true if the content was not received intact and was predicted from the previous frame
     */
    public FrameInformation(CorrectedBinaryMessage message, boolean valid, boolean predicted)
    {
        mMessage = message;
        mValid = valid;
        mPredicted = predicted;
    }

    /**
     * FICH binary content
     */
    public CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * Indicates if the FICH passed the CRC check, or was predicted from a previous FICH that passed the CRC check.
     */
    public boolean isValid()
    {
        return mValid;
    }

    /**
     * Indicates if this FICH was not received intact and was predicted from the FICH of the previous frame.
     */
    public boolean isPredicted()
    {
        return mPredicted;
    }

    /**
     * Frame indicator (FI): header, communication, terminator or test frame.
     */
    public FrameIndicator getFrameIndicator()
    {
        return FrameIndicator.fromValue(mMessage.getInt(FRAME_INDICATOR));
    }

    /**
     * Callsign information (CS).  The specification defines a value of 2 (callsigns 1, 2 and 3 assigned) only.
     */
    public int getCallsignInformation()
    {
        return mMessage.getInt(CALLSIGN_INFORMATION);
    }

    /**
     * Call mode (CM)
     */
    public CallMode getCallMode()
    {
        return CallMode.fromValue(mMessage.getInt(CALL_MODE));
    }

    /**
     * Block number (BN) for data full rate block transfers.
     */
    public int getBlockNumber()
    {
        return mMessage.getInt(BLOCK_NUMBER);
    }

    /**
     * Block total (BT) for data full rate block transfers.  Value is the highest block number.
     */
    public int getBlockTotal()
    {
        return mMessage.getInt(BLOCK_TOTAL);
    }

    /**
     * Frame number (FN) within the repeating (rolling) frame sequence.
     */
    public int getFrameNumber()
    {
        return mMessage.getInt(FRAME_NUMBER);
    }

    /**
     * Frame total (FT): the highest frame number in the repeating frame sequence.
     */
    public int getFrameTotal()
    {
        return mMessage.getInt(FRAME_TOTAL);
    }

    /**
     * Indicates if the transmitter uses narrow deviation.
     */
    public boolean isNarrowDeviation()
    {
        return mMessage.get(NARROW_DEVIATION);
    }

    /**
     * Message routing (MR)
     */
    public MessageRouting getMessageRouting()
    {
        return MessageRouting.fromValue(mMessage.getInt(MESSAGE_ROUTING));
    }

    /**
     * Indicates if the message was relayed via the internet (VoIP/WIRES-X).
     */
    public boolean isVoIP()
    {
        return mMessage.get(VOIP);
    }

    /**
     * Data type (DT)
     */
    public DataType getDataType()
    {
        return DataType.fromValue(mMessage.getInt(DATA_TYPE));
    }

    /**
     * Indicates if the squelch code is disabled (SQL type).
     */
    public boolean isSquelchCodeDisabled()
    {
        return mMessage.get(SQUELCH_CODE_DISABLED);
    }

    /**
     * Digital group ID (DG-ID), defined in the specification as the squelch code (SQL code).  Radios use 0 - 99.
     */
    public int getDigitalGroupId()
    {
        return mMessage.getInt(DIGITAL_GROUP_ID);
    }

    /**
     * Indicates if this is the voice full rate sub-header frame (CC0) that carries callsign data 3 and two voice
     * frames.  It's the only voice full rate communication frame with a frame total of 1.
     */
    public boolean isVoiceFullRateSubHeader()
    {
        return getFrameIndicator() == FrameIndicator.COMMUNICATION && getDataType() == DataType.VOICE_FULL_RATE &&
            getFrameNumber() == 0 && getFrameTotal() == 1;
    }

    /**
     * Predicts the FICH content of the next communication frame in the rolling frame sequence: the frame number
     * advances and wraps after the frame total.  Header frames are followed by frame number zero.
     * @return predicted FICH, or null if the next frame can't be predicted from this FICH.
     */
    public FrameInformation predictNext()
    {
        if(!isValid())
        {
            return null;
        }

        FrameIndicator frameIndicator = getFrameIndicator();

        if(frameIndicator == FrameIndicator.TERMINATOR || frameIndicator == FrameIndicator.TEST)
        {
            return null;
        }

        CorrectedBinaryMessage next = mMessage.getSubMessage(0, mMessage.size());
        next.setCorrectedBitCount(0);

        if(frameIndicator == FrameIndicator.HEADER)
        {
            next.setInt(1, FRAME_INDICATOR);
            next.setInt(0, FRAME_NUMBER);

            //Voice full rate: the sub-header (frame total 1) follows the header
            if(getDataType() == DataType.VOICE_FULL_RATE)
            {
                next.setInt(1, FRAME_TOTAL);
            }
        }
        else if(isVoiceFullRateSubHeader())
        {
            //The second voice full rate frame after the header is frame 1 of 1, and then frame 0 of 0 thereafter
            next.setInt(1, FRAME_NUMBER);
        }
        else if(getDataType() == DataType.VOICE_FULL_RATE)
        {
            next.setInt(0, FRAME_NUMBER);
            next.setInt(0, FRAME_TOTAL);
        }
        else
        {
            int frameNumber = getFrameNumber() + 1;
            next.setInt(frameNumber > getFrameTotal() ? 0 : frameNumber, FRAME_NUMBER);
        }

        return new FrameInformation(next, true, true);
    }

    /**
     * Compact description for message display, ie: CC DN FN:2/7 DG-ID:0
     */
    public String getSummary()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getFrameIndicator().getLabel()).append(" ").append(getDataType().getShortLabel());
        sb.append(" FN:").append(getFrameNumber()).append("/").append(getFrameTotal());

        if(getBlockTotal() > 0)
        {
            sb.append(" BN:").append(getBlockNumber()).append("/").append(getBlockTotal());
        }

        sb.append(" DG-ID:").append(getDigitalGroupId());

        if(isVoIP())
        {
            sb.append(" VOIP");
        }

        if(isPredicted())
        {
            sb.append(" [FICH PREDICTED]");
        }

        return sb.toString();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getSummary());
        sb.append(" CALL MODE:").append(getCallMode());
        sb.append(" ROUTING:").append(getMessageRouting());
        sb.append(isNarrowDeviation() ? " NARROW" : " WIDE").append(" DEVIATION");
        return sb.toString();
    }
}
