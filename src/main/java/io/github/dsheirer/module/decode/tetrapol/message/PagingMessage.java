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

package io.github.dsheirer.module.decode.tetrapol.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import java.util.Collections;
import java.util.List;

/**
 * Paging channel (PCH) message (PAS 0001-3-3): a bi-block of 16 octets with an 8-octet activation bitmap followed by
 * four link addresses (Z, Y, X) of paged radio terminals.  A no station address (Y=7, X=0) is an unused entry.
 */
public class PagingMessage extends TetrapolMessage
{
    private static final int ADDRESSES_OFFSET = 64;
    private static final int ADDRESS_COUNT = 4;

    /**
     * Constructs an instance
     */
    public PagingMessage(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    /**
     * Activation bitmap as hex
     */
    public String getActivationBitmap()
    {
        return toHex(0, 8);
    }

    private int getAddressY(int index)
    {
        int offset = ADDRESSES_OFFSET + index * 16;
        return getMessage().getInt(IntField.range(offset + 1, offset + 3));
    }

    private int getAddressX(int index)
    {
        int offset = ADDRESSES_OFFSET + index * 16;
        return getMessage().getInt(IntField.range(offset + 4, offset + 15));
    }

    /**
     * Indicates if the address entry is used
     */
    public boolean isAddressUsed(int index)
    {
        return !(getAddressY(index) == 7 && getAddressX(index) == 0);
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.PAGING;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("PAGING ACTIVATION BITMAP:").append(getActivationBitmap());
        boolean any = false;

        for(int x = 0; x < ADDRESS_COUNT; x++)
        {
            if(isAddressUsed(x))
            {
                sb.append(any ? "," : " PAGED:").append(getAddressY(x)).append(".")
                    .append(String.format("%03X", getAddressX(x)));
                any = true;
            }
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
