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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * TSDU with a CAUSE information element as the first octet following the CODOP: D_REJECT, D_REFUSAL, D_RELEASE,
 * D_RETURN, D_HOOK_ON_INVITATION, D_DATA_END and D_GROUP_IDLE.
 */
public class CauseTsdu extends Tsdu
{
    private static final IntField CAUSE = IntField.length8(8);

    /**
     * Constructs an instance
     */
    public CauseTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Cause value
     */
    public int getCauseValue()
    {
        return getIntSafe(CAUSE);
    }

    /**
     * Cause
     */
    public Cause getCause()
    {
        return Cause.fromValue(getCauseValue());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();

        if(hasOctets(2))
        {
            Cause cause = getCause();
            sb.append(" CAUSE:").append(cause == Cause.UNKNOWN ? String.format("%02X", getCauseValue()) :
                cause.toString());
        }

        if(getLength() > 2)
        {
            sb.append(" DATA:").append(toHex(2, getLength()));
        }

        return sb.toString();
    }
}
