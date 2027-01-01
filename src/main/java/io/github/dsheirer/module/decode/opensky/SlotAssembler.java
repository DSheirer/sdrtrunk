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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.sample.Listener;

/**
 * Assembles the symbols of each slot into a message.  Slots are continuous, so when a slot is complete the next slot
 * starts without a sync, for a limited number of slots, so that a missed sync doesn't lose a slot.  A sync always
 * starts a new slot.  Symbols that aren't part of a slot are reported with a sync loss message.
 */
class SlotAssembler
{
    /** Slots that can start without a sync, before the assembler waits for a sync. */
    static final int PREDICTED_SLOTS = 3;
    /**
     * Consecutive headers with the same channel index that identify this channel.  A channel sends at most three in a row
     * with another channel's index.
     */
    private static final int CHANNEL_HEADERS = 4;
    private final Listener<IMessage> mMessages;
    private final int[] mLevels = new int[Slot.LENGTH];
    private OpenSkyMessage mPrevious;
    private final ControlFramer mControl = new ControlFramer();
    private final LocalTalkerDetector mLocalTalkerDetector = new LocalTalkerDetector();
    private int mCount;
    private int mTimeslot;
    private int mSyncErrors;
    private int mPredicted = -1;
    private long mLost;
    private boolean mStarted;
    /** Index of this channel at the site, or zero before it's identified */
    private int mChannel;
    private int mCandidateChannel;
    private int mCandidateHeaders;
    /** Syncs of the mode in the last valid header */
    private int[][] mSyncs = Slot.ANY_SYNC;

    /**
     * Constructs an instance
     * @param messages listener for slot and sync loss messages
     */
    SlotAssembler(Listener<IMessage> messages)
    {
        mMessages = messages;
    }

    /**
     * Starts a slot at a sync.  The sync's symbols are the first symbols of the slot, still to be received.
     * @param syncErrors fixed sync symbols that don't match
     * @param timestamp of the sync
     */
    void start(int syncErrors, long timestamp)
    {
        mLost += mCount;

        if(mStarted && mLost > 0)
        {
            mPrevious = null;
            mControl.reset();
            mLocalTalkerDetector.reset();
            mMessages.receive(new SyncLossMessage(timestamp, (int)Math.min(Integer.MAX_VALUE, 2 * mLost),
                Protocol.OPENSKY));
        }

        mStarted = true;
        mLost = 0;
        mSyncErrors = syncErrors;
        mPredicted = 0;
        mCount = 0;
    }

    /** Indicates if a slot is being assembled. */
    boolean isActive()
    {
        return mPredicted >= 0;
    }

    /**
     * Syncs to search for.  Only the sync of the known mode is used while slots are assembled, since searching for both
     * finds twice as many false syncs in the content.
     */
    int[][] getSyncs()
    {
        return isActive() ? mSyncs : Slot.ANY_SYNC;
    }

    /** Symbols of the current slot received so far. */
    int getCount()
    {
        return mCount;
    }

    /** Stops assembling slots and forgets the previous slot, until the next sync. */
    void reset()
    {
        mPredicted = -1;
        mCount = 0;
        mLost = 0;
        mStarted = false;
        mControl.reset();
        mLocalTalkerDetector.reset();
        mPrevious = null;
        mChannel = 0;
        mCandidateHeaders = 0;
        mSyncs = Slot.ANY_SYNC;
    }

    /** Identifies this channel from the slot headers. */
    private void updateChannel(Header header)
    {
        if(!header.isValid())
        {
            return;
        }

        mCandidateHeaders = header.getChannel() == mCandidateChannel ? mCandidateHeaders + 1 : 1;
        mCandidateChannel = header.getChannel();

        if(mCandidateHeaders >= CHANNEL_HEADERS)
        {
            mChannel = mCandidateChannel;
        }
    }

    /**
     * Processes the next symbol.
     * @param level 0 to 3
     * @param timestamp of the symbol
     */
    void receive(int level, long timestamp)
    {
        if(!isActive())
        {
            mLost++;
            return;
        }

        mLevels[mCount++] = level;

        if(mCount == Slot.LENGTH)
        {
            int errors = mPredicted == 0 ? mSyncErrors : Slot.countSyncErrors(mLevels, 0, getSyncs());
            //Four timeslots, in slot order.  The first after a loss of sync is arbitrary, except for the slot type.
            mTimeslot = mPrevious != null ? (mTimeslot + 1) % OpenSkyMessage.TIMESLOTS :
                mLevels[Slot.TYPE] == 3 ? 1 : 0;
            mPrevious = new OpenSkyMessage(timestamp, mLevels, errors, mPredicted > 0, mPrevious, mControl, mTimeslot,
                mChannel);
            updateChannel(mPrevious.getHeader());

            if(mPrevious.getHeader().isValid())
            {
                mSyncs = mPrevious.isSceneOfIncident() ? Slot.SOI_SYNC : Slot.NETWORK_SYNC;
            }

            mPrevious.setLocalTalker(!mPrevious.isSceneOfIncident() &&
                mLocalTalkerDetector.process(mPrevious.getHeader()));

            if(!mPrevious.isPredicted())
            {
                //The message recognizes a sync with an uplink echo, that the framer missed
                mPredicted = 0;
            }

            mMessages.receive(mPrevious);
            mCount = 0;
            //Continue with the next slot, which a sync can replace
            mPredicted = mPredicted < PREDICTED_SLOTS ? mPredicted + 1 : -1;
        }
    }
}
