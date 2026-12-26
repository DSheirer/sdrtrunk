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
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.List;

/**
 * Dynamic regrouping of a radio to a talkgroup (TSB 69.3 6.2.4.20).
 */
public class StandardDynamicRegroup extends EDACSStandardMessage
{
    private static final IntField FLEET_BITS = IntField.length3(11);
    private static final IntField PLAN = IntField.length4(WORD_2 + 7);
    private static final IntField TYPE = IntField.length2(WORD_2 + 11);
    private static final IntField KNOB = IntField.length3(WORD_2 + 13);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardDynamicRegroup(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DYNAMIC_REGROUP_DETAIL;
    }

    /**
     * Fleet bits
     */
    public int getFleetBits()
    {
        return getMessage().getInt(FLEET_BITS);
    }

    /**
     * Regroup plan
     */
    public int getPlan()
    {
        return getMessage().getInt(PLAN);
    }

    /**
     * Type value: how the radio selects the talkgroup
     */
    public int getType()
    {
        return getMessage().getInt(TYPE);
    }

    /**
     * Knob position of the radio, 1 to 8
     */
    public int getKnobPosition()
    {
        return getMessage().getInt(KNOB) + 1;
    }

    /**
     * Radio that is regrouped
     */
    public EDACSRadio getTarget()
    {
        return radio(LOGICAL_ID, Role.TO);
    }

    /**
     * Talkgroup that the radio is regrouped to
     */
    public EDACSStandardTalkgroup getGroup()
    {
        return talkgroup(WORD_2_GROUP);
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
        sb.append(" GROUP:");
        appendGroup(sb, getGroup());
        sb.append(" PLAN:").append(getPlan());
        sb.append(" KNOB:").append(getKnobPosition());
        sb.append(" FLEET BITS:").append(getFleetBits());
        sb.append(switch(getType())
        {
            case 0 -> " FORCED SELECT, NO DESELECT";
            case 1 -> " FORCED SELECT, OPTIONAL DESELECT";
            case 2 -> " RESERVED";
            default -> " OPTIONAL SELECT";
        });
        return sb.toString();
    }
}
