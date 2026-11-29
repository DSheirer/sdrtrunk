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

package io.github.dsheirer.module.decode.edacs.message.ea;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Dynamic regroup detail: adds a radio or talkgroup to a patch (supergroup), or deletes the patch.
 *
 * The field layout is from DSD-FME edacs-fme.c, which worked it out from live systems with the L3Harris P25 regroup
 * messages as a guide.
 */
public class DynamicRegroupDetail extends EDACSExtendedAddressingMessage
{
    private static final IntField OPTION = IntField.length3(9);
    private static final IntField SUPERGROUP = IntField.length8(20);
    private static final IntField SSN = IntField.length5(WORD_2);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public DynamicRegroupDetail(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DYNAMIC_REGROUP_DETAIL;
    }

    /**
     * Option value: 7 for an active patch.
     */
    public int getOption()
    {
        return getMessage().getInt(OPTION);
    }

    /**
     * Supergroup (patch) talkgroup value
     */
    public int getSupergroup()
    {
        return getMessage().getInt(SUPERGROUP);
    }

    /**
     * SSN value, which differs by site for the same supergroup.
     */
    public int getSsn()
    {
        return getMessage().getInt(SSN);
    }

    /**
     * Radio or talkgroup value that is a member of the patch
     */
    public int getTarget()
    {
        return getMessage().getInt(SOURCE);
    }

    /**
     * Indicates if this message deletes the patch: the target is the supergroup itself.
     */
    public boolean isDelete()
    {
        return getTarget() == getSupergroup();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" SUPERGROUP:").append(getSupergroup());

        if(isDelete())
        {
            sb.append(" PATCH DELETE");
        }
        else
        {
            sb.append(" MEMBER:").append(getTarget());
            sb.append(" OPTION:").append(getOption());
            sb.append(" SSN:").append(String.format("%02X", getSsn()));
        }

        return sb.toString();
    }
}
