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
 * DMO DM-RESERVED: channel reservation signalling
 */
public class DmReserved extends DmMessage
{
    private static final IntField CHANNEL_RESERVATION_TYPE = IntField.range(0, 0);
    private static final IntField RESERVATION_TIME_REMAINING = IntField.range(1, 6);
    private static final int TIMING_CHANGE_ALLOWED = 7;
    private static final int REQUESTS_INVITED = 8;
    private static final int CHANGEOVER_REQUESTS_INVITED = 9;
    private static final IntField REQUESTS_BITMAP = IntField.range(0, 7);
    private static final IntField POWER_CLASS = IntField.range(0, 2);
    private static final IntField PRIORITY_LEVEL = IntField.range(0, 1);
    private int mRequestsBitmap = -1;
    private int mPowerClass = -1;
    private boolean mPowerControlAllowed;
    private int mPriorityLevel = -1;
    private boolean mDualWatchSynchronization;
    private boolean mTwoFrequencyCall;

    public DmReserved(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
        int pointer = 10;

        if(isRequestsInvited())
        {
            mRequestsBitmap = getInt(REQUESTS_BITMAP, pointer);
            pointer += 8;
        }

        mPowerClass = getInt(POWER_CLASS, pointer);
        pointer += 3;
        mPowerControlAllowed = getMessage().get(pointer++);
        mPriorityLevel = getInt(PRIORITY_LEVEL, pointer);
        pointer += 2;
        mDualWatchSynchronization = getMessage().get(pointer++);
        mTwoFrequencyCall = getMessage().get(pointer++);
    }

    public int getChannelReservationType()
    {
        return getInt(CHANNEL_RESERVATION_TYPE);
    }

    public int getReservationTimeRemaining()
    {
        return getInt(RESERVATION_TIME_REMAINING);
    }

    public boolean isTimingChangeAllowed()
    {
        return getMessage().get(TIMING_CHANGE_ALLOWED);
    }

    public boolean isRequestsInvited()
    {
        return getMessage().get(REQUESTS_INVITED);
    }

    public boolean isChangeoverRequestsInvited()
    {
        return getMessage().get(CHANGEOVER_REQUESTS_INVITED);
    }

    public int getRequestsBitmap()
    {
        return mRequestsBitmap;
    }

    public int getPowerClass()
    {
        return mPowerClass;
    }

    public boolean isPowerControlAllowed()
    {
        return mPowerControlAllowed;
    }

    public int getPriorityLevel()
    {
        return mPriorityLevel;
    }

    public boolean isDualWatchSynchronization()
    {
        return mDualWatchSynchronization;
    }

    public boolean isTwoFrequencyCall()
    {
        return mTwoFrequencyCall;
    }

    @Override
    public String getPduName()
    {
        return "DM-RESERVED";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" CHANNEL RESERVATION TYPE:").append(getChannelReservationType());
        sb.append(" RESERVATION TIME REMAINING:").append(getReservationTimeRemaining());

        if(isTimingChangeAllowed())
        {
            sb.append(" TIMING CHANGE ALLOWED");
        }

        if(isRequestsInvited())
        {
            sb.append(" REQUESTS INVITED");
        }

        if(isChangeoverRequestsInvited())
        {
            sb.append(" CHANGEOVER REQUESTS INVITED");
        }

        if(getRequestsBitmap() >= 0)
        {
            sb.append(" REQUESTS BITMAP:").append(getRequestsBitmap());
        }

        sb.append(" POWER CLASS:").append(getPowerClass());

        if(isPowerControlAllowed())
        {
            sb.append(" POWER CONTROL ALLOWED");
        }

        sb.append(" PRIORITY LEVEL:").append(getPriorityLevel());

        if(isDualWatchSynchronization())
        {
            sb.append(" DUAL WATCH SYNCHRONIZATION");
        }

        if(isTwoFrequencyCall())
        {
            sb.append(" TWO FREQUENCY CALL");
        }
    }
}
