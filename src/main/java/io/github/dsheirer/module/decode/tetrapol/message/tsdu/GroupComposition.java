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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * D_GROUP_COMPOSITION: identifies the open channel groups (OG) that compose a group (PAS 0001-3-2).  The GROUP_ID
 * (12 bits) is followed by the OG_NB count (4 bits) and the 12-bit group identities.
 */
public class GroupComposition extends Tsdu
{
    private static final IntField GROUP_ID = IntField.length12(8);
    private static final IntField OG_NB = IntField.length4(20);
    private static final int GROUPS_OFFSET = 24;

    /**
     * Constructs an instance
     */
    public GroupComposition(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Composed group identity
     */
    public int getGroupId()
    {
        return getIntSafe(GROUP_ID);
    }

    /**
     * Number of open channel groups listed, limited to the groups contained in the message
     */
    public int getGroupCount()
    {
        int count = getIntSafe(OG_NB);
        return Math.min(count, (getMessage().size() - GROUPS_OFFSET) / 12);
    }

    /**
     * Listed group identity
     * @param index 0 to getGroupCount() - 1
     */
    public int getGroup(int index)
    {
        int offset = GROUPS_OFFSET + index * 12;
        return getMessage().getInt(offset, offset + 11);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" GROUP:").append(getGroupId()).append(" COMPOSED OF GROUPS:");

        for(int x = 0; x < getGroupCount(); x++)
        {
            sb.append(x == 0 ? "" : ",").append(getGroup(x));
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();
        identifiers.add(TetrapolTalkgroupIdentifier.createTo(getGroupId()));
        return identifiers;
    }
}
