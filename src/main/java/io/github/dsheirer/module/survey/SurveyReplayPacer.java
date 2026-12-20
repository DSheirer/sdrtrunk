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
package io.github.dsheirer.module.survey;

import io.github.dsheirer.source.wave.ReplayGate;

/**
 * Paces a recording that a survey replays as fast as possible.  The replay reads up to the frame position that the
 * survey permits and then waits, so that the survey looks at the recording's activity at the same points in the
 * recording's time as it does in real time, however fast the replay runs.  The frames sent so far are the survey's
 * clock.
 */
public class SurveyReplayPacer implements ReplayGate
{
    private long mPermitted;
    private long mSent;
    private boolean mOpen;
    private boolean mEnded;

    @Override
    public synchronized long permit(long framesSent) throws InterruptedException
    {
        mSent = framesSent;
        notifyAll();

        while(!mOpen && mPermitted <= framesSent)
        {
            wait();
        }

        return mOpen ? Long.MAX_VALUE : mPermitted;
    }

    /**
     * Permits the replay to read the frames, and waits until it has sent them, the recording ended or the wait timed
     * out
     * @param frames to permit beyond the frames permitted so far
     * @param timeoutMillis longest wait
     * @return true if the replay sent the frames
     * @throws InterruptedException when the survey is stopped while waiting
     */
    public synchronized boolean advance(long frames, long timeoutMillis) throws InterruptedException
    {
        mPermitted = Math.max(mPermitted, mSent) + Math.max(1, frames);
        notifyAll();
        long deadline = System.currentTimeMillis() + timeoutMillis;

        while(!mOpen && !mEnded && mSent < mPermitted)
        {
            long remaining = deadline - System.currentTimeMillis();

            if(remaining <= 0)
            {
                return false;
            }

            wait(remaining);
        }

        return mSent >= mPermitted;
    }

    /**
     * Frames that the replay sent so far
     */
    public synchronized long getFramesSent()
    {
        return mSent;
    }

    /**
     * Tells the pacer that the recording ended, so that a survey waiting for frames goes on
     */
    public synchronized void ended()
    {
        mEnded = true;
        notifyAll();
    }

    /**
     * Opens the gate: the replay reads on without waiting, e.g. once the survey ended
     */
    public synchronized void open()
    {
        mOpen = true;
        notifyAll();
    }
}
