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

package io.github.dsheirer.module.decode.tetra.message.llc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.coding.TetraFrameCheckSequence;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Basic link PDU, where the second bit of the LLC PDU type indicates that a frame check sequence is present.  The
 * frame check sequence covers the TL-SDU, and the PDU is invalid when it fails.
 */
public abstract class BasicLinkMessage extends LlcMessage
{
    protected BasicLinkMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);

        if(hasFcs())
        {
            setValid(TetraFrameCheckSequence.check(message, getSduStart(),
                message.size() - TetraFrameCheckSequence.LENGTH));
        }
    }

    @Override
    public boolean hasFcs()
    {
        return (getLlcPduType() & 0x4) != 0;
    }
}
