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
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.Collections;
import java.util.List;

/**
 * Unit enable or disable command to a radio.
 */
public class UnitEnableDisable extends EDACSExtendedAddressingMessage
{
    private static final IntField QUALIFIER = IntField.length2(WORD_2 + 4);
    private EDACSRadio mTarget;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public UnitEnableDisable(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.UNIT_ENABLE_DISABLE;
    }

    /**
     * Qualifier value that selects the command
     */
    public int getQualifier()
    {
        return getMessage().getInt(QUALIFIER);
    }

    /**
     * Radio that the command is addressed to
     */
    public EDACSRadio getTarget()
    {
        if(mTarget == null)
        {
            mTarget = new EDACSRadio(getMessage().getInt(SOURCE), Role.TO);
        }

        return mTarget;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getTarget());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        switch(getQualifier())
        {
            case 0:
                sb.append(" TEMPORARY DISABLE");
                break;
            case 1:
                sb.append(" CORRUPT PERSONALITY");
                break;
            case 2:
                sb.append(" REVOKE LOGICAL ID");
                break;
            default:
                sb.append(" RE-ENABLE UNIT");
                break;
        }

        sb.append(" TO:").append(getTarget());
        return sb.toString();
    }
}
