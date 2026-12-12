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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.CommunicationMode;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Data traffic channel of a superframe payload frame.  Type 1 data carries 288 bits of user data without error
 * correction.  Type 2 data (and the attached data of a voice call) carries four 40-bit blocks (160 bits) of user data,
 * each protected by a CRC-7 and Hamming (12,8) coding (clause 11.3).
 */
public class DataPayload extends DPMRMessage
{
    private final CommunicationMode mMode;
    private final int mFrameNumber;

    /**
     * Constructs an instance
     * @param message user data (288 bits for type 1 or 160 bits for type 2)
     * @param timestamp of the frame
     * @param valid true if the data passed error detection (type 2) or the CCH is valid (type 1)
     * @param mode communications mode for the payload
     * @param frameNumber of the payload frame in the superframe (0 - 3), or -1 when unknown
     */
    public DataPayload(CorrectedBinaryMessage message, long timestamp, boolean valid, CommunicationMode mode,
                       int frameNumber)
    {
        super(message, timestamp, valid);
        mMode = mode;
        mFrameNumber = frameNumber;
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.DATA_PAYLOAD;
    }

    /**
     * Communications mode of the payload
     */
    public CommunicationMode getCommunicationMode()
    {
        return mMode;
    }

    /**
     * Payload frame number in the superframe (0 - 3), or -1 when unknown.
     */
    public int getFrameNumber()
    {
        return mFrameNumber;
    }

    /**
     * User data bytes
     */
    public byte[] getData()
    {
        return getMessage().toByteArray();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" ").append(mMode);

        if(mFrameNumber >= 0)
        {
            sb.append(" FRAME:").append(mFrameNumber + 1);
        }

        return sb.append(" DATA:").append(getMessage().toHexString()).toString();
    }
}
