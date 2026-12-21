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
 * D_GROUP_REJECT: group communication activation rejected (also D_ECH_REJECT and D_OC_REJECT).
 */
public class GroupReject extends GroupTsdu
{
    private static final IntField CAUSE = IntField.length8(40);

    /**
     * Constructs an instance
     */
    public GroupReject(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Cause
     */
    public Cause getCause()
    {
        return Cause.fromValue(getIntSafe(CAUSE));
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getGroupBuilder();

        if(hasOctets(6))
        {
            sb.append(" CAUSE:").append(getCause());
        }

        return sb.toString();
    }
}
