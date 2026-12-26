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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.List;

/**
 * TSDU decoded generically from its field layout (TsduLayouts).
 */
public class LayoutTsdu extends Tsdu
{
    private final TsduLayout mLayout;
    private List<TsduLayout.DecodedField> mFields;

    /**
     * Constructs an instance
     * @param layout of the TSDU fields
     */
    public LayoutTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel,
                      TsduLayout layout)
    {
        super(message, timestamp, linkAddress, channel);
        mLayout = layout;
    }

    /**
     * Decoded fields of the TSDU, in message order
     */
    public List<TsduLayout.DecodedField> getFields()
    {
        if(mFields == null)
        {
            mFields = mLayout.decode(getMessage());
        }

        return mFields;
    }

    /**
     * Value of the first field with the label, or -1 when the TSDU doesn't have the numeric field.
     */
    public long getValue(String label)
    {
        for(TsduLayout.DecodedField field : getFields())
        {
            if(field.label().equals(label))
            {
                return field.number();
            }
        }

        return -1;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();

        for(TsduLayout.DecodedField field : getFields())
        {
            sb.append(" ").append(field);
        }

        return sb.toString();
    }
}
