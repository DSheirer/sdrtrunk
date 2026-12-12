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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Short data delivery header (MT = 1 with M = 6 and MI_TYPE = 0, clause 5.2.2.3): Appended_Data frames with the short data follow.
 */
public class ShortDataDeliveryHeader extends HeaderMessage
{
    private static final IntField APPENDED_DATA_COUNT = IntField.length2(64);
    private static final IntField SYMBOL_COUNT = IntField.length6(66);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public ShortDataDeliveryHeader(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SHORT_DATA_DELIVERY;
    }

    /**
     * Number of Appended_Data (UDT) frames that follow this header (UAD + 1).
     */
    @Override
    public int getAppendedDataCount()
    {
        return getMessage().getInt(APPENDED_DATA_COUNT) + 1;
    }

    /**
     * Number of symbols (characters or BCD digits) in the short data, or 0 when not applicable.
     */
    public int getSymbolCount()
    {
        return getMessage().getInt(SYMBOL_COUNT);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        sb.append(" APPENDED DATA FRAMES:").append(getAppendedDataCount());
        sb.append(" SYMBOLS:").append(getSymbolCount());

        if(isEmergency())
        {
            sb.append(" EMERGENCY");
        }

        return sb.toString();
    }
}
