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

package io.github.dsheirer.module.decode.edacs.message.standard;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * System assigned ID (TSB 69.3 6.2.4.8): a patch of a talkgroup to a system assigned group.
 */
public class StandardSystemAssignedId extends EDACSStandardMessage
{
    private static final IntField SYSTEM_ASSIGNED_GROUP = IntField.length11(6);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardSystemAssignedId(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.SYSTEM_ASSIGNED_ID;
    }

    /**
     * System assigned group
     */
    public int getSystemAssignedGroup()
    {
        return getMessage().getInt(SYSTEM_ASSIGNED_GROUP);
    }

    /**
     * Talkgroup
     */
    public EDACSStandardTalkgroup getGroup()
    {
        return talkgroup(GROUP);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getGroup());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" SGID:").append(getSystemAssignedGroup());
        sb.append(" GROUP:");
        appendGroup(sb, getGroup());
        return sb.toString();
    }
}
