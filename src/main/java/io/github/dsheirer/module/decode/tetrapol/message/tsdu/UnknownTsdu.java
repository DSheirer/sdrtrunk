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

/**
 * TSDU that is not decoded in detail: displays the operation and the octets.
 */
public class UnknownTsdu extends Tsdu
{
    /**
     * Constructs an instance
     */
    public UnknownTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();

        if(getLength() > 1)
        {
            sb.append(" DATA:").append(toHex(1, getLength()));
        }

        return sb.toString();
    }
}
