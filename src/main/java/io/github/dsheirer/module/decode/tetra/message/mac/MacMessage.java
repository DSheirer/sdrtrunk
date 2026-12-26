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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;

/**
 * Base class for MAC PDUs (EN 300 392-2 clause 21.4).  The binary message starts at the first bit of the PDU and may
 * extend past the end of the PDU when the block carries more than one PDU (see getPduLength()).
 */
public abstract class MacMessage extends TetraMessage
{
    protected MacMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Number of bits that this PDU occupies in the MAC block
     */
    public int getPduLength()
    {
        return length();
    }

    /**
     * Bit index of the TM-SDU (or fragment), or -1 when the PDU does not carry one
     */
    public int getTmSduStart()
    {
        return -1;
    }

    /**
     * Indicates if fill bits are present at the end of the PDU
     */
    protected boolean hasFillBits()
    {
        return false;
    }

    /**
     * TM-SDU with fill bits removed, or null if not present
     */
    public CorrectedBinaryMessage getTmSdu()
    {
        int start = getTmSduStart();
        int end = Math.min(getPduLength(), length());

        if(start < 0 || start >= end)
        {
            return null;
        }

        if(hasFillBits())
        {
            //Fill bits are a one followed by zeros
            end = getMessage().previousSetBit(end - 1);
        }

        return end > start ? getMessage().getSubMessage(start, end) : null;
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        CorrectedBinaryMessage sdu = getTmSdu();

        if(sdu != null)
        {
            sb.append(" TM-SDU LENGTH:").append(sdu.size());
        }
    }
}
