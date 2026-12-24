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
 * Cancels the dynamic regrouping of a radio (TSB 69.3 6.2.4.11).
 */
public class StandardCancelDynamicRegroup extends EDACSStandardMessage
{
    private static final IntField KNOB = IntField.length3(11);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardCancelDynamicRegroup(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.CANCEL_DYNAMIC_REGROUP;
    }

    /**
     * Knob position of the radio, 1 to 8
     */
    public int getKnobPosition()
    {
        return getMessage().getInt(KNOB) + 1;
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
        sb.append(" TO:").append(getTarget());
        sb.append(" KNOB:").append(getKnobPosition());
        return sb.toString();
    }
}
