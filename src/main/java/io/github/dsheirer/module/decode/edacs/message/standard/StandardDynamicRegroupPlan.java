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
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;

/**
 * Dynamic regroup plan bitmap: the resident and active plans of one bank of 8 plans (TSB 69.3 6.2.4.14).
 */
public class StandardDynamicRegroupPlan extends EDACSStandardMessage
{
    private static final int BANK = 11;
    private static final IntField RESIDENT = IntField.length8(12);
    private static final IntField ACTIVE = IntField.length8(20);

    /**
     * Constructs an instance
     * @param frame of 240 bits that followed the sync pattern, with the polarity corrected
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     * @param timestamp for the message
     */
    public StandardDynamicRegroupPlan(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DYNAMIC_REGROUP_PLAN;
    }

    /**
     * Plan bank, 0 or 1
     */
    public int getBank()
    {
        return getMessage().get(BANK) ? 1 : 0;
    }

    /**
     * Bitmap of the plans in the bank that are resident (loaded).
     */
    public int getResidentPlans()
    {
        return getMessage().getInt(RESIDENT);
    }

    /**
     * Bitmap of the plans in the bank that are active.
     */
    public int getActivePlans()
    {
        return getMessage().getInt(ACTIVE);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(" BANK:").append(getBank());
        sb.append(" RESIDENT:").append(String.format("%02X", getResidentPlans()));
        sb.append(" ACTIVE:").append(String.format("%02X", getActivePlans()));
        return sb.toString();
    }
}
