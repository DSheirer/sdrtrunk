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
 * Dynamic regroup plan bitmap.  Each word reports the resident and active plans of one bank of 8 plans.
 */
public class DynamicRegroupPlan extends EDACSExtendedAddressingMessage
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
    public DynamicRegroupPlan(CorrectedBinaryMessage frame, boolean esk, long timestamp)
    {
        super(frame, esk, timestamp);
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.DYNAMIC_REGROUP_PLAN;
    }

    /**
     * Plan bank that a word reports.
     * @param word 1 or 2
     * @return bank 0 or 1
     */
    public int getBank(int word)
    {
        return getMessage().get(BANK + getOffset(word)) ? 1 : 0;
    }

    /**
     * Bitmap of the plans in the bank that are resident (loaded).
     * @param word 1 or 2
     * @return bitmap of 8 plans
     */
    public int getResidentPlans(int word)
    {
        return getMessage().getInt(RESIDENT, getOffset(word));
    }

    /**
     * Bitmap of the plans in the bank that are active.
     * @param word 1 or 2
     * @return bitmap of 8 plans
     */
    public int getActivePlans(int word)
    {
        return getMessage().getInt(ACTIVE, getOffset(word));
    }

    private static int getOffset(int word)
    {
        return word == 2 ? WORD_2 : 0;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        for(int word = 1; word <= 2; word++)
        {
            sb.append(" BANK:").append(getBank(word));
            sb.append(" RESIDENT:").append(String.format("%02X", getResidentPlans(word)));
            sb.append(" ACTIVE:").append(String.format("%02X", getActivePlans(word)));
        }

        return sb.toString();
    }
}
