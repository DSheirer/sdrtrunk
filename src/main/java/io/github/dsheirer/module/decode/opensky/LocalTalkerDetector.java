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
package io.github.dsheirer.module.decode.opensky;

import java.util.HashMap;
import java.util.Map;

/**
 * Detects calls where the radio that talks is at this site, on the channel that carries the call.
 *
 * The site sets a header bit from the first header of these calls (see Header.isCallAnnounced).  In other calls the bit is
 * only set later, when the channel announces the call, so the start of the call has to be observed.  On Centerpoint
 * Energy, a call that several sites carried had the bit from the start at one site at most, and that site sent the voice
 * 145 to 205 ms earlier than it sent the voice of other calls, relative to another site.
 */
class LocalTalkerDetector
{
    /** Slots without a header for the call, after which the same call number is another call: 1.5 seconds */
    private static final int CALL_SLOTS = 51;
    /** Slots since a decoded header, up to which the first header of a call can't have been missed for long */
    private static final int HEADER_SLOTS = 4;
    private final Map<Integer, Call> mCalls = new HashMap<>();
    private long mSlot;
    private long mLastHeader = Long.MIN_VALUE / 2;

    /** Forgets the calls, when slots are lost. */
    void reset()
    {
        mCalls.clear();
        mLastHeader = Long.MIN_VALUE / 2;
    }

    /**
     * Processes the header of the next slot.
     * @return true if the header's active call has a talker at this site.  False when that isn't known.
     */
    boolean process(Header header)
    {
        mSlot++;

        if(!header.isValid())
        {
            return false;
        }

        boolean observed = mSlot - mLastHeader <= HEADER_SLOTS;
        mLastHeader = mSlot;

        if(header.getCallNumber() == 0)
        {
            return false;
        }

        mCalls.values().removeIf(call -> mSlot - call.mLastSlot > CALL_SLOTS);
        int key = header.getGroup() << 9 | header.getCallChannel() << 4 | header.getCallNumber();
        Call call = mCalls.computeIfAbsent(key,
            k -> new Call(observed && header.isCallAnnounced() && !header.isCallAnnouncement()));
        call.mLastSlot = mSlot;
        return call.mLocal;
    }

    private static class Call
    {
        private final boolean mLocal;
        private long mLastSlot;

        private Call(boolean local)
        {
            mLocal = local;
        }
    }
}
