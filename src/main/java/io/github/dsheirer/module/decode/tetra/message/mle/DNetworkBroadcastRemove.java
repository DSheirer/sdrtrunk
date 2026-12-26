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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.MleMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * MLE D-NWRK-BROADCAST REMOVE: neighbour cell removal
 */
public class DNetworkBroadcastRemove extends MleMessage
{
    public DNetworkBroadcastRemove(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * PDU content following the PDU type, as hexadecimal
     */
    public String getContent()
    {
        return toHex(7, length() - 7);
    }

    @Override
    public String getPduName()
    {
        return "D-NWRK-BROADCAST REMOVE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" CONTENT:").append(getContent());
    }
}
