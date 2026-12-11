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

package io.github.dsheirer.module.decode.ysf.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.ysf.message.DataType;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import io.github.dsheirer.util.ByteUtil;
import java.util.Collections;
import java.util.List;

/**
 * Data unit (DT1 - DT13): a fragment of the data (ie GPS position or text) that the radio sends alongside the
 * callsign data in the rolling frame sequence.  V/D mode type 2 units carry 10 octets and the other data types carry
 * 20 octets.  The data assembler reassembles the units of a frame sequence into a radio data message.
 */
public class DataUnit extends YSFMessage
{
    private final int mUnitIndex;

    /**
     * Constructs an instance
     * @param message with the dewhitened data channel unit
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the unit passed the CRC check
     * @param unitIndex of the data channel unit within the frame: 0 for DCH-1, 1 for DCH-2 (data full rate frames)
     */
    public DataUnit(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp, boolean valid,
                    int unitIndex)
    {
        super(message, frameInformation, timestamp, valid);
        mUnitIndex = unitIndex;
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.DATA_UNIT;
    }

    /**
     * Index of the data channel unit within the frame: 0 for DCH-1 and 1 for DCH-2 (data full rate frames).
     */
    public int getUnitIndex()
    {
        return mUnitIndex;
    }

    /**
     * Data unit number (1 - 13) from the position of the unit in the rolling frame sequence.  Callsign data occupies
     * frames 0 - 2 of V/D mode type 1, frames 0 - 5 of V/D mode type 2 and the first three units of data full rate.
     */
    public int getDataUnitNumber()
    {
        FrameInformation fich = getFrameInformation();
        int frameNumber = fich.getFrameNumber();

        return switch(fich.getDataType())
        {
            case VD_MODE_1 -> frameNumber - 2;
            case VD_MODE_2 -> frameNumber - 5;
            case DATA_FULL_RATE -> frameNumber * 2 + mUnitIndex - 2;
            default -> 0;
        };
    }

    /**
     * Length of the data unit in octets: 10 for V/D mode type 2, otherwise 20.
     */
    public int getOctetLength()
    {
        return getFrameInformation().getDataType() == DataType.VD_MODE_2 ? 10 : 20;
    }

    /**
     * Data unit octets
     */
    public byte[] getData()
    {
        return getMessage().getSubMessage(0, getOctetLength() * 8).toByteArray();
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("DT").append(getDataUnitNumber()).append(" DATA:")
            .append(ByteUtil.toHexString(getData())).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
