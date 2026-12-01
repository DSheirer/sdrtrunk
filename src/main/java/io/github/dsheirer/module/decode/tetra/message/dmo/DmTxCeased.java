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
 * DMO DM-TX CEASED: end of transmission with channel reservation
 */
public class DmTxCeased extends DmMessage
{
    private static final IntField RESERVATION_TIME_REMAINING = IntField.range(0, 5);
    private static final int TIMING_CHANGE_ALLOWED = 6;
    private static final int REQUESTS_INVITED = 7;
    private static final int CHANGEOVER_REQUESTS_INVITED = 8;
    private static final IntField REQUESTS_BITMAP = IntField.range(0, 7);
    private static final IntField TIMING_ADJUSTMENT = IntField.range(0, 11);
    private static final IntField PRIORITY_LEVEL = IntField.range(0, 1);
    private static final IntField CEASE_CAUSE = IntField.range(0, 3);
    private int mRequestsBitmap = -1;
    private boolean mRecentUserPriority;
    private boolean mTimingChangeAnnounced;
    private int mTimingAdjustment = -1;
    private int mPriorityLevel = -1;
    private int mCeaseCause = -1;

    public DmTxCeased(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
        int pointer = 9;

        if(isRequestsInvited())
        {
            mRequestsBitmap = getInt(REQUESTS_BITMAP, pointer);
            pointer += 8;
        }

        mRecentUserPriority = getMessage().get(pointer++);
        mTimingChangeAnnounced = getMessage().get(pointer++);

        if(isTimingChangeAnnounced())
        {
            mTimingAdjustment = getInt(TIMING_ADJUSTMENT, pointer);
            pointer += 12;
        }

        mPriorityLevel = getInt(PRIORITY_LEVEL, pointer);
        pointer += 2;
        mCeaseCause = getInt(CEASE_CAUSE, pointer);
        pointer += 4;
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

    public boolean isRecentUserPriority()
    {
        return mRecentUserPriority;
    }

    public boolean isTimingChangeAnnounced()
    {
        return mTimingChangeAnnounced;
    }

    public int getTimingAdjustment()
    {
        return mTimingAdjustment;
    }

    public int getPriorityLevel()
    {
        return mPriorityLevel;
    }

    public int getCeaseCause()
    {
        return mCeaseCause;
    }

    @Override
    public String getPduName()
    {
        return "DM-TX CEASED";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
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

        if(isRecentUserPriority())
        {
            sb.append(" RECENT USER PRIORITY");
        }

        if(isTimingChangeAnnounced())
        {
            sb.append(" TIMING CHANGE ANNOUNCED");
        }

        if(getTimingAdjustment() >= 0)
        {
            sb.append(" TIMING ADJUSTMENT:").append(getTimingAdjustment());
        }

        sb.append(" PRIORITY LEVEL:").append(getPriorityLevel());
        sb.append(" CEASE CAUSE:").append(getCeaseCause());
    }
}
