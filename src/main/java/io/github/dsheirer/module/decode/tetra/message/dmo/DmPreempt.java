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
 * DMO DM-PREEMPT: pre-emption request
 */
public class DmPreempt extends DmMessage
{
    private static final IntField PERCEIVED_CHANNEL_STATE = IntField.range(0, 1);
    private static final int TIMING_CHANGE_REQUIRED = 2;
    private static final IntField TIMING_ADJUSTMENT = IntField.range(0, 11);
    private static final IntField TYPE_OF_PRE_EMPTION = IntField.range(0, 3);
    private static final IntField PRIORITY_LEVEL = IntField.range(0, 1);
    private int mTimingAdjustment = -1;
    private boolean mNewCallPreEmption;
    private int mTypeOfPreEmption = -1;
    private int mPriorityLevel = -1;

    public DmPreempt(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
        int pointer = 3;

        if(isTimingChangeRequired())
        {
            mTimingAdjustment = getInt(TIMING_ADJUSTMENT, pointer);
            pointer += 12;
        }

        mNewCallPreEmption = getMessage().get(pointer++);
        mTypeOfPreEmption = getInt(TYPE_OF_PRE_EMPTION, pointer);
        pointer += 4;
        mPriorityLevel = getInt(PRIORITY_LEVEL, pointer);
        pointer += 2;
    }

    public int getPerceivedChannelState()
    {
        return getInt(PERCEIVED_CHANNEL_STATE);
    }

    public boolean isTimingChangeRequired()
    {
        return getMessage().get(TIMING_CHANGE_REQUIRED);
    }

    public int getTimingAdjustment()
    {
        return mTimingAdjustment;
    }

    public boolean isNewCallPreEmption()
    {
        return mNewCallPreEmption;
    }

    public int getTypeOfPreEmption()
    {
        return mTypeOfPreEmption;
    }

    public int getPriorityLevel()
    {
        return mPriorityLevel;
    }

    @Override
    public String getPduName()
    {
        return "DM-PREEMPT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" PERCEIVED CHANNEL STATE:").append(getPerceivedChannelState());

        if(isTimingChangeRequired())
        {
            sb.append(" TIMING CHANGE REQUIRED");
        }

        if(getTimingAdjustment() >= 0)
        {
            sb.append(" TIMING ADJUSTMENT:").append(getTimingAdjustment());
        }

        if(isNewCallPreEmption())
        {
            sb.append(" NEW CALL PRE EMPTION");
        }

        sb.append(" TYPE OF PRE EMPTION:").append(getTypeOfPreEmption());
        sb.append(" PRIORITY LEVEL:").append(getPriorityLevel());
    }
}
