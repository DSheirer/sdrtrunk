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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMO DM-TX ACCEPT: the master hands over the channel
 */
public class DmTxAccept extends DmMessage
{
    private static final int TIMING_CHANGE_ANNOUNCED = 0;
    private static final IntField TIMING_ADJUSTMENT = IntField.range(0, 11);
    private int mTimingAdjustment = -1;

    public DmTxAccept(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
        int pointer = 1;

        if(isTimingChangeAnnounced())
        {
            mTimingAdjustment = getInt(TIMING_ADJUSTMENT, pointer);
            pointer += 12;
        }

    }

    public boolean isTimingChangeAnnounced()
    {
        return getMessage().get(TIMING_CHANGE_ANNOUNCED);
    }

    public int getTimingAdjustment()
    {
        return mTimingAdjustment;
    }

    @Override
    public String getPduName()
    {
        return "DM-TX ACCEPT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isTimingChangeAnnounced())
        {
            sb.append(" TIMING CHANGE ANNOUNCED");
        }

        if(getTimingAdjustment() >= 0)
        {
            sb.append(" TIMING ADJUSTMENT:").append(getTimingAdjustment());
        }
    }
}
