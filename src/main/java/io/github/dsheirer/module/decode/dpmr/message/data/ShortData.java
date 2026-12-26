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

package io.github.dsheirer.module.decode.dpmr.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import io.github.dsheirer.module.decode.dpmr.message.UDTFormat;
import java.util.ArrayList;
import java.util.List;

/**
 * Short data reassembled from the Appended_Data frames that follow a short data delivery or UDT header.  The message
 * holds the 64-bit data blocks of the appended data frames in order.
 */
public class ShortData extends DPMRMessage
{
    private static final int BLOCK_LENGTH = 64;
    private final UDTFormat mFormat;
    private final int mSymbolCount;
    private final List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param message concatenated 64-bit appended data blocks
     * @param timestamp of the final appended data frame
     * @param format of the data
     * @param symbolCount of characters or digits in the data from the header, or 0 when not specified
     * @param identifiers of the header (calling and called parties)
     */
    public ShortData(CorrectedBinaryMessage message, long timestamp, UDTFormat format, int symbolCount,
                     List<Identifier> identifiers)
    {
        super(message, timestamp, true);
        mFormat = format;
        mSymbolCount = symbolCount;
        mIdentifiers = new ArrayList<>(identifiers);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SHORT_DATA;
    }

    /**
     * Data format
     */
    public UDTFormat getFormat()
    {
        return mFormat;
    }

    /**
     * Text for the ISO 7 bit (9 characters per block, plus a fill bit) and ISO 8 bit formats, or the digits for the BCD
     * format, limited to the header's symbol count when specified.
     */
    public String getText()
    {
        StringBuilder sb = new StringBuilder();
        int blocks = getMessage().size() / BLOCK_LENGTH;

        for(int block = 0; block < blocks; block++)
        {
            int offset = block * BLOCK_LENGTH;

            if(mFormat == UDTFormat.BCD)
            {
                for(int x = 0; x < BLOCK_LENGTH; x += 4)
                {
                    int digit = getMessage().getInt(offset + x, offset + x + 3);

                    if(digit == 0xF)
                    {
                        return limit(sb);
                    }

                    sb.append(digit == 0xA ? '*' : digit == 0xB ? '#' : digit > 9 ? '?' : (char)('0' + digit));
                }
            }
            else
            {
                int width = mFormat == UDTFormat.ISO_7 ? 7 : 8;

                for(int x = 0; x + width <= BLOCK_LENGTH; x += width)
                {
                    int value = getMessage().getInt(offset + x, offset + x + width - 1);
                    sb.append(value >= 0x20 && value != 0x7F ? (char)value : (value == 0 ? ' ' : '.'));
                }
            }
        }

        return limit(sb);
    }

    /**
     * Limits the text to the symbol count when specified.
     */
    private String limit(StringBuilder sb)
    {
        if(mSymbolCount > 0 && sb.length() > mSymbolCount)
        {
            sb.setLength(mSymbolCount);
        }

        return sb.toString().stripTrailing();
    }

    /**
     * Indicates if the format is text (or digits) that getText() can render.
     */
    public boolean isText()
    {
        return mFormat == UDTFormat.ISO_7 || mFormat == UDTFormat.ISO_8 || mFormat == UDTFormat.BCD;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" ").append(mFormat);

        if(isText())
        {
            sb.append(" TEXT:").append(getText());
        }
        else
        {
            sb.append(" DATA:").append(getMessage().toHexString());
        }

        return sb.toString();
    }
}
