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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Base class for SDS transport layer (SDS-TL) PDUs (EN 300 392-2 clause 29.4)
 */
public abstract class SdsTlMessage extends SdsMessage
{
    private static final IntField PROTOCOL_IDENTIFIER = IntField.range(0, 7);

    protected SdsTlMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public SdsProtocolIdentifier getProtocolIdentifier()
    {
        return SdsProtocolIdentifier.fromValue(getInt(PROTOCOL_IDENTIFIER));
    }

    /**
     * Length of the storage/forward control conditional elements: validity period, forward address type and address
     * @param start bit index of the validity period
     */
    protected int getForwardingLength(int start)
    {
        if(start + 8 > length())
        {
            return 0;
        }

        int type = getMessage().getInt(start + 5, start + 7);

        int addressLength = switch(type)
        {
            case 0 -> 8;
            case 1 -> 24;
            case 2 -> 48;
            case 3 ->
            {
                //Number of external subscriber number digits, digits and a dummy digit for an odd count
                int digits = start + 16 <= length() ? getMessage().getInt(start + 8, start + 15) : 0;
                yield 8 + 4 * (digits + digits % 2);
            }
            default -> 0;
        };

        return 8 + addressLength;
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(' ').append(getProtocolIdentifier());
    }
}
