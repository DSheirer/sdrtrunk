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
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Unit enable or disable command to a radio (TSB 69.3 6.2.4.17).
 */
public class StandardUnitEnableDisable extends EDACSStandardMessage
{
    private static final IntField QUALIFIER = IntField.length2(12);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardUnitEnableDisable(CorrectedBinaryMessage frame, boolean esk, long timestamp)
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
        return radio(LOGICAL_ID, Role.TO);
    }

    @Override
    protected List<Identifier> createIdentifiers()
    {
        return List.of(getTarget());
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(switch(getQualifier())
        {
            case 0 -> " TEMPORARY DISABLE";
            case 1 -> " CORRUPT PERSONALITY";
            case 2 -> " REVOKE LOGICAL ID";
            default -> " RE-ENABLE UNIT";
        });
        sb.append(" TO:").append(getTarget());
        return sb.toString();
    }
}
