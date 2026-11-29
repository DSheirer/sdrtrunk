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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Dynamic regroup detail: adds a member to a patch (supergroup), or deletes the patch.
 */
public class DynamicRegroupDetail extends EDACSExtendedAddressingMessage
{
    private static final IntField OPTION = IntField.length3(9);
    private static final IntField SUPERGROUP = IntField.length8(20);
    private static final IntField SSN = IntField.length5(WORD_2);
    private EDACSTalkgroup mSupergroup;
    private List<Identifier> mIdentifiers;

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
     * Supergroup (patch) talkgroup
     */
    public EDACSTalkgroup getSupergroup()
    {
        if(mSupergroup == null)
        {
            mSupergroup = new EDACSTalkgroup(getMessage().getInt(SUPERGROUP));
        }

        return mSupergroup;
    }

    /**
     * SSN value, which differs by site for the same supergroup.
     */
    public int getSsn()
    {
        return getMessage().getInt(SSN);
    }

    /**
     * Value of the member of the patch.  The message does not indicate if the member is a talkgroup or a radio, so
     * this is not an identifier.
     */
    public int getMember()
    {
        return getMessage().getInt(SOURCE);
    }

    /**
     * Indicates if this message deletes the patch: the member is the supergroup itself.
     */
    public boolean isDelete()
    {
        return getMember() == getSupergroup().getValue();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getSupergroup());
        }

        return mIdentifiers;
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
            sb.append(" MEMBER:").append(getMember());
            sb.append(" OPTION:").append(getOption());
            sb.append(" SSN:").append(String.format("%02X", getSsn()));
        }

        return sb.toString();
    }
}
