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
package io.github.dsheirer.gui.spectrum.layer;

/**
 * Decides when hover listening starts and stops from the mouse position over a spectral display.
 *
 * Listening starts once the mouse has rested on one frequency for the rest time, so that sweeping the mouse across
 * the display starts nothing.  It stops when the mouse leaves the display or moves off the signal: further from the
 * frequency it started at than the hold distance.  After a stop, or a start that couldn't find anything to play, the
 * mouse has to move and rest again before the next start.
 */
public class HoverListenTracker
{
    /**
     * What the caller should do after an update
     */
    public enum Action
    {
        NONE, START, STOP
    }

    public static final long REST_MILLISECONDS = 600;
    /**
     * The mouse counts as resting while it stays within this many pixels, or this many Hertz when a pixel is narrower
     */
    public static final double REST_PIXELS = 3.0;
    public static final long REST_MINIMUM_HERTZ = 500;
    /**
     * Listening holds while the mouse stays within this many pixels of where it started, but at least within half of a
     * 12.5 kHz channel
     */
    public static final double HOLD_PIXELS = 6.0;
    public static final long HOLD_MINIMUM_HERTZ = 6_250;

    private boolean mListening;
    private boolean mAttempted;
    private long mListenFrequency;
    private long mRestFrequency = Long.MIN_VALUE;
    private long mRestStart;

    /**
     * Indicates if listening is under way
     */
    public boolean isListening()
    {
        return mListening;
    }

    /**
     * Frequency the mouse rested at when listening started
     */
    public long getListenFrequency()
    {
        return mListenFrequency;
    }

    /**
     * Updates the tracker with the mouse position.
     * @param cursorFrequency under the mouse in Hertz, or null when the mouse isn't over the display or listening is off
     * @param hertzPerPixel of the display at its current zoom
     * @param now in milliseconds
     * @return action to take
     */
    public Action update(Long cursorFrequency, double hertzPerPixel, long now)
    {
        if(cursorFrequency == null)
        {
            mRestFrequency = Long.MIN_VALUE;
            mAttempted = false;
            return stop();
        }

        if(mListening)
        {
            long hold = Math.max(HOLD_MINIMUM_HERTZ, Math.round(HOLD_PIXELS * hertzPerPixel));

            if(Math.abs(cursorFrequency - mListenFrequency) > hold)
            {
                mRestFrequency = cursorFrequency;
                mRestStart = now;
                mAttempted = false;
                return stop();
            }

            return Action.NONE;
        }

        long rest = Math.max(REST_MINIMUM_HERTZ, Math.round(REST_PIXELS * hertzPerPixel));

        if(mRestFrequency == Long.MIN_VALUE || Math.abs(cursorFrequency - mRestFrequency) > rest)
        {
            mRestFrequency = cursorFrequency;
            mRestStart = now;
            mAttempted = false;
            return Action.NONE;
        }

        if(!mAttempted && now - mRestStart >= REST_MILLISECONDS)
        {
            mAttempted = true;
            mListening = true;
            mListenFrequency = mRestFrequency;
            return Action.START;
        }

        return Action.NONE;
    }

    /**
     * Reports that the start found nothing to play or failed, so listening isn't under way.  The mouse has to move
     * and rest again before the next start.
     */
    public void startFailed()
    {
        mListening = false;
    }

    private Action stop()
    {
        if(mListening)
        {
            mListening = false;
            return Action.STOP;
        }

        return Action.NONE;
    }
}
