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

import java.util.List;

/**
 * Decides which window a live survey of several windows visits next, and for how long.
 *
 * The first pass visits every window for a few seconds, so that the survey knows the activity of its whole range early.
 * After that, each visit goes to the window with the most to gain: signals that weren't analyzed yet count more than
 * signals tried before, signals often on the air more than signals seldom heard, and windows not visited for a while
 * more than recent ones.  A visit that may take twice as long needs twice as much to gain.  A window whose signals stay off the air loses half its priority with each visit that
 * captures nothing, so that one absent transmitter doesn't hold up the rest.  Every fourth visit goes to the window not
 * visited for the longest time, whatever its priority, to find new signals in quiet windows.
 */
final class SurveySchedule
{
    /**
     * Length of a discovery visit: finds what's on the air, and captures enough to identify a clear signal
     */
    static final long DISCOVERY_MILLIS = 5_000;
    /**
     * Shortest visit after discovery
     */
    static final long MINIMUM_MILLIS = 10_000;
    /**
     * Every visit of this number goes to the window that was visited the longest time ago
     */
    static final int COVERAGE_INTERVAL = 4;
    /**
     * A window with a lower priority isn't worth waiting for: its signals seldom show up
     */
    private static final double MINIMUM_PRIORITY = 0.02;
    private static final double MAXIMUM_AGE = 4.0;
    private static final int MAXIMUM_BACKOFF = 10;

    private final WindowState[] mWindows;
    private final long mDwellMillis;
    private final long mLimitMillis;
    private int mVisits;
    private int mSinceCoverage;
    private int mLast = -1;

    /**
     * Constructs an instance
     * @param windows of the survey: the number of them
     * @param dwellMillis longest visit to identify signals.  A visit to wait for signals off the air is twice as long.
     * @param limitMillis longest visit of any kind, or 0
     */
    SurveySchedule(int windows, long dwellMillis, long limitMillis)
    {
        mWindows = new WindowState[windows];
        mDwellMillis = dwellMillis;
        mLimitMillis = limitMillis;

        for(int x = 0; x < windows; x++)
        {
            mWindows[x] = new WindowState();
        }
    }

    /**
     * Next visit
     * @param unresolved signals of each window that the survey wants to capture: not those being analyzed
     */
    Visit next(List<List<SurveyEntry>> unresolved)
    {
        for(int x = 0; x < mWindows.length; x++)
        {
            if(mWindows[x].mVisits == 0)
            {
                return create(x, Kind.DISCOVERY);
            }
        }

        int oldest = -1;
        int best = -1;
        double bestPriority = MINIMUM_PRIORITY;

        for(int x = 0; x < mWindows.length; x++)
        {
            if(x == mLast && mWindows.length > 1)
            {
                continue;
            }

            if(oldest < 0 || mWindows[x].mLastVisit < mWindows[oldest].mLastVisit)
            {
                oldest = x;
            }

            double priority = getPriority(x, unresolved.get(x));

            if(priority > bestPriority)
            {
                best = x;
                bestPriority = priority;
            }
        }

        if(best < 0 || mSinceCoverage >= COVERAGE_INTERVAL - 1)
        {
            return create(oldest, Kind.MONITORING);
        }

        return create(best, isRefinement(best, unresolved.get(best)) ? Kind.REFINEMENT : Kind.IDENTIFICATION);
    }

    /**
     * Indicates if the window's signals were all tried before, or were off the air: they take a longer visit
     */
    private boolean isRefinement(int index, List<SurveyEntry> unresolved)
    {
        return mWindows[index].mUnproductive > 0 ||
            unresolved.stream().noneMatch(entry -> SurveyEngine.getAttempts(entry) == 0);
    }

    /**
     * Notes that a visit ended
     * @param visit from next()
     * @param productive true when it captured a signal for analysis or found a new signal
     */
    void visited(Visit visit, boolean productive)
    {
        WindowState window = mWindows[visit.window()];
        mVisits++;
        window.mVisits++;
        window.mLastVisit = mVisits;
        mLast = visit.window();

        //Discovery is too short to tell that a signal is seldom on the air
        if(visit.kind() != Kind.DISCOVERY)
        {
            window.mUnproductive = productive ? 0 : Math.min(MAXIMUM_BACKOFF, window.mUnproductive + 1);
            mSinceCoverage = visit.kind() == Kind.MONITORING ? 0 : mSinceCoverage + 1;
        }
    }

    /**
     * Number of windows visited at least once
     */
    int getCovered()
    {
        int covered = 0;

        for(WindowState window: mWindows)
        {
            if(window.mVisits > 0)
            {
                covered++;
            }
        }

        return covered;
    }

    private double getPriority(int index, List<SurveyEntry> unresolved)
    {
        WindowState window = mWindows[index];
        double value = 0;

        for(SurveyEntry entry: unresolved)
        {
            value += getValue(entry) * (0.2 + 0.8 * Math.min(1.0, entry.getDutyCycle() * 2.0));
        }

        double age = Math.min(MAXIMUM_AGE, 0.25 + (double)(mVisits - window.mLastVisit) / mWindows.length);
        //A refinement visit takes up to twice the time
        return value * age / (1 << window.mUnproductive) / (isRefinement(index, unresolved) ? 2.0 : 1.0);
    }

    /**
     * What another capture of the signal is worth
     */
    private static double getValue(SurveyEntry entry)
    {
        if(!SurveyEngine.needsAnalysis(entry))
        {
            return 0.2; //More of its baseband to keep
        }

        if(SurveyEngine.getAttempts(entry) == 0)
        {
            return 1.0;
        }

        return entry.getStatus() == SurveyEntry.Status.POSSIBLE || SurveyEvidence.isPromising(entry) ? 0.8 : 0.5;
    }

    private Visit create(int window, Kind kind)
    {
        long minimum = Math.min(MINIMUM_MILLIS, mDwellMillis);
        long maximum = switch(kind)
        {
            case DISCOVERY -> Math.min(DISCOVERY_MILLIS, mDwellMillis);
            case REFINEMENT -> mDwellMillis * 2;
            default -> mDwellMillis;
        };

        if(mLimitMillis > 0)
        {
            maximum = Math.min(maximum, mLimitMillis);
        }

        return new Visit(window, kind, Math.min(minimum, maximum), maximum);
    }

    /**
     * Purpose of a visit
     */
    enum Kind
    {
        /**
         * Finds the signals on the air
         */
        DISCOVERY("Discovery"),
        /**
         * Captures signals on the air that weren't analyzed yet
         */
        IDENTIFICATION("Identification"),
        /**
         * Looks for new signals in the window not visited for the longest time
         */
        MONITORING("Monitoring"),
        /**
         * Waits for signals that weren't identified, or that were off the air
         */
        REFINEMENT("Refinement");

        private final String mLabel;

        Kind(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * Visit to a window
     * @param window index
     * @param kind of visit
     * @param minimumMillis that it lasts
     * @param maximumMillis that it lasts, while there are signals to wait for
     */
    record Visit(int window, Kind kind, long minimumMillis, long maximumMillis)
    {
    }

    private static class WindowState
    {
        private int mVisits;
        private int mLastVisit;
        private int mUnproductive;
    }
}
