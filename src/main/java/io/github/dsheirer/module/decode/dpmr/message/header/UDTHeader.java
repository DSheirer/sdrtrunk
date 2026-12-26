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
import io.github.dsheirer.module.decode.dpmr.message.UDTFormat;

/**
 * Unified data transport (UDT) header (MT = 14, clause 5.2.15): 1 - 4 Appended_Data frames follow.
 */
public class UDTHeader extends HeaderMessage
{
    private static final IntField UDT_FORMAT = IntField.length3(52);
    private static final int COMPLEMENTARY = 60;
    private static final IntField APPENDED_DATA_COUNT = IntField.length2(64);
    private static final IntField SYMBOL_COUNT = IntField.length6(66);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public UDTHeader(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.UDT_HEADER;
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

    /**
     * Format of the data in the Appended_Data frames
     */
    public UDTFormat getUDTFormat()
    {
        return UDTFormat.fromValue(getMessage().getInt(UDT_FORMAT));
    }

    /**
     * Indicates if the appended data is complementary data that supports another service (true) or user data (false)
     */
    public boolean isComplementaryData()
    {
        return getMessage().get(COMPLEMENTARY);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        sb.append(" FORMAT:").append(getUDTFormat());
        sb.append(isComplementaryData() ? " COMPLEMENTARY DATA" : " USER DATA");
        sb.append(" APPENDED DATA FRAMES:").append(getAppendedDataCount());

        if(getSymbolCount() > 0)
        {
            sb.append(" SYMBOLS:").append(getSymbolCount());
        }

        return sb.toString();
    }
}
