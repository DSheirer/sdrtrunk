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
 * D_GROUP_PAGING: pages the members of a group communication (also D_OC_PAGING and D_PRIORITY_GRP_WAITING).
 */
public class GroupPaging extends GroupTsdu
{
    private static final IntField KEY_REFERENCE = IntField.length8(32);

    /**
     * Constructs an instance
     */
    public GroupPaging(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Key reference
     */
    public int getKeyReference()
    {
        return getIntSafe(KEY_REFERENCE);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getGroupBuilder();

        if(hasOctets(5))
        {
            sb.append(" ").append(KeyReference.format(getKeyReference()));
        }

        return sb.toString();
    }
}
