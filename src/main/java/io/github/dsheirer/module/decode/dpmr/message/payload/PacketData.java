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
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Type 3 packet data frame (clause 11.4): the 41-bit packet parameters (PAR) followed by the data bits.  The parameters
 * carry the data frame number, the number of data bytes in the transmit item and a CRC-16 of the data field.
 */
public class PacketData extends DPMRMessage
{
    private static final int PARAMETERS_LENGTH = 41;
    private static final IntField FRAME_NUMBER = IntField.length3(0);
    private static final IntField DATA_BYTE_COUNT = IntField.length8(3);
    private static final IntField DATA_CRC = IntField.length16(25);

    /**
     * Constructs an instance
     * @param message packet parameters (41 bits) followed by the data bits
     * @param timestamp of the frame
     * @param valid true if the packet parameters passed error detection
     */
    public PacketData(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.PACKET_DATA;
    }

    /**
     * Data frame number in the transmit item (0 - 7)
     */
    public int getFrameNumber()
    {
        return getMessage().getInt(FRAME_NUMBER);
    }

    /**
     * Total number of data bytes in the transmit item
     */
    public int getDataByteCount()
    {
        return getMessage().getInt(DATA_BYTE_COUNT);
    }

    /**
     * CRC-16 of the data field of the transmit item
     */
    public int getDataCRC()
    {
        return getMessage().getInt(DATA_CRC);
    }

    /**
     * Data bits of this frame
     */
    public CorrectedBinaryMessage getData()
    {
        return getMessage().getSubMessage(PARAMETERS_LENGTH, getMessage().size());
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" FRAME:").append(getFrameNumber() + 1)
            .append(" BYTES:").append(getDataByteCount())
            .append(String.format(" CRC:%04X", getDataCRC()))
            .append(" DATA:").append(getData().toHexString()).toString();
    }
}
