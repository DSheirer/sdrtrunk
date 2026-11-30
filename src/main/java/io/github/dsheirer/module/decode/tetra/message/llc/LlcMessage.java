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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;

/**
 * Base class for Logical Link Control (LLC) PDUs (EN 300 392-2 clause 21.2)
 */
public abstract class LlcMessage extends TetraMessage
{
    private static final IntField LLC_PDU_TYPE = IntField.range(0, 3);

    protected LlcMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getLlcPduType()
    {
        return getInt(LLC_PDU_TYPE);
    }

    /**
     * Bit index of the service data unit (or segment), or -1 if the PDU doesn't carry data
     */
    public int getSduStart()
    {
        return -1;
    }

    /**
     * Indicates if the PDU ends with a 32-bit frame check sequence
     */
    public boolean hasFcs()
    {
        return false;
    }

    /**
     * Service data unit (or segment), excluding the frame check sequence, or null
     */
    public CorrectedBinaryMessage getSdu()
    {
        int start = getSduStart();
        int end = length() - (hasFcs() ? 32 : 0);

        if(start < 0 || end <= start)
        {
            return null;
        }

        return getMessage().getSubMessage(start, end);
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        CorrectedBinaryMessage sdu = getSdu();

        if(sdu != null)
        {
            sb.append(" SDU LENGTH:").append(sdu.size());
        }
    }
}
