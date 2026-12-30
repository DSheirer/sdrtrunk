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
package io.github.dsheirer.module.decode.tonealert;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Finds the tones heard on a station alert channel, matched or not, from the two-tone detector block measurements, so
 * that a page that wasn't detected can be checked: a tone is a run of clean tone blocks at a steady frequency lasting
 * at least 0.2 seconds.  Each tone is compared with the page tones.
 */
public class StationAlertToneTracker implements TwoToneDetector.BlockListener
{
    static final int MINIMUM_BLOCKS = 4;
    static final double NEAR_PERCENT = 5.0;
    private static final double STEADY_PERCENT = 2.0;
    private static final int MAXIMUM_MISSED_BLOCKS = 1;
    private static final long BLOCK_MILLISECONDS = (long)TwoToneDetector.BLOCK_MILLISECONDS;
    static final long TONE_OUT_GAP_MILLISECONDS = 250;
    //Longer than the 0.2 s steps of the hi-lo warble that follows some pages
    static final double TONE_OUT_MINIMUM_SECONDS = 0.3;

    /**
     * Two sequential tones that aren't this channel's page, such as another station's tone out.
     * @param time of the first tone in epoch milliseconds
     * @param first tone
     * @param second tone
     * @param ourTones true when both tones are this channel's page tones but the page didn't alert
     */
    public record ToneOut(long time, StationAlertLog.Tone first, StationAlertLog.Tone second, boolean ourTones)
    {
        /**
         * @return true when the other tone out has the same tones
         */
        public boolean sameTones(ToneOut other)
        {
            return other != null && close(first.frequency(), other.first.frequency()) &&
                close(second.frequency(), other.second.frequency());
        }

        private static boolean close(double a, double b)
        {
            return Math.abs(a - b) <= a * STEADY_PERCENT / 100;
        }
    }

    private final String mChannel;
    private final List<StationAlertToneSet> mToneSets;
    private final double mTolerancePercent;
    private final LongSupplier mWallClock;
    private final Supplier<String> mTransmission;
    private final Consumer<StationAlertLog.Tone> mListener;
    private int mBlocks;
    private int mMissed;
    private double mFrequencySum;
    private long mStart;
    private long mEnd;
    private String mStartTransmission;
    private StationAlertLog.Tone mPrevious;
    private long mPreviousEnd;
    private Consumer<ToneOut> mToneOutListener;

    /**
     * Constructs an instance
     * @param channel name
     * @param toneA frequency in hertz
     * @param toneB frequency in hertz
     * @param tolerancePercent of the page tones
     * @param minimumAMilliseconds of tone A for a page
     * @param minimumBMilliseconds of tone B for a page
     * @param wallClock in epoch milliseconds
     * @param transmission file name of the current transmission recording, or null
     * @param listener for the tones
     */
    public StationAlertToneTracker(String channel, double toneA, double toneB, double tolerancePercent,
                                   int minimumAMilliseconds, int minimumBMilliseconds, LongSupplier wallClock,
                                   Supplier<String> transmission, Consumer<StationAlertLog.Tone> listener)
    {
        this(channel, List.of(legacySet(toneA, toneB, minimumAMilliseconds, minimumBMilliseconds)), tolerancePercent,
            wallClock, transmission, listener);
    }

    /**
     * Constructs an instance for every tone set on the channel.
     */
    public StationAlertToneTracker(String channel, List<StationAlertToneSet> toneSets, double tolerancePercent,
                                   LongSupplier wallClock, Supplier<String> transmission,
                                   Consumer<StationAlertLog.Tone> listener)
    {
        mChannel = channel;
        mToneSets = toneSets != null ? new ArrayList<>(toneSets) : new ArrayList<>();
        mTolerancePercent = tolerancePercent;
        mWallClock = wallClock;
        mTransmission = transmission;
        mListener = listener;
    }

    private static StationAlertToneSet legacySet(double toneA, double toneB, int minimumA, int minimumB)
    {
        StationAlertToneSet toneSet = new StationAlertToneSet();
        toneSet.setToneA(toneA);
        toneSet.setToneB(toneB);
        toneSet.setMinimumAMilliseconds(minimumA);
        toneSet.setMinimumBMilliseconds(minimumB);
        return toneSet;
    }

    /**
     * Sets the listener for tone outs that aren't this channel's page.
     */
    public void setToneOutListener(Consumer<ToneOut> listener)
    {
        mToneOutListener = listener;
    }

    @Override
    public void block(double frequency, boolean tone)
    {
        if(tone)
        {
            if(mBlocks > 0 && Math.abs(frequency - mean()) <= mean() * STEADY_PERCENT / 100)
            {
                mBlocks++;
                mFrequencySum += frequency;
                mMissed = 0;
                mEnd = mWallClock.getAsLong();
                return;
            }

            finish();
            mBlocks = 1;
            mFrequencySum = frequency;
            mMissed = 0;
            mEnd = mWallClock.getAsLong();
            mStart = mEnd - BLOCK_MILLISECONDS;
            mStartTransmission = mTransmission.get();
        }
        else if(mBlocks > 0 && ++mMissed > MAXIMUM_MISSED_BLOCKS)
        {
            finish();
        }
    }

    @Override
    public void reset()
    {
        finish();
        mPrevious = null;
    }

    private double mean()
    {
        return mFrequencySum / mBlocks;
    }

    private void finish()
    {
        if(mBlocks >= MINIMUM_BLOCKS)
        {
            double frequency = mean();
            double seconds = mBlocks * TwoToneDetector.BLOCK_MILLISECONDS / 1000.0;
            String closest = "";
            double off = Double.POSITIVE_INFINITY;
            double minimumSeconds = 0;

            for(StationAlertToneSet toneSet: mToneSets)
            {
                if(toneSet.getKind() == StationAlertToneSet.Kind.LONG_TONE)
                {
                    double candidate = (frequency - toneSet.getLongTone()) / toneSet.getLongTone() * 100;

                    if(Math.abs(candidate) < Math.abs(off))
                    {
                        closest = "Long";
                        off = candidate;
                        minimumSeconds = toneSet.getMinimumLongMilliseconds() / 1000.0;
                    }
                }
                else
                {
                    double offA = (frequency - toneSet.getToneA()) / toneSet.getToneA() * 100;
                    double offB = (frequency - toneSet.getToneB()) / toneSet.getToneB() * 100;

                    if(Math.abs(offA) < Math.abs(off))
                    {
                        closest = "A";
                        off = offA;
                        minimumSeconds = toneSet.getMinimumAMilliseconds() / 1000.0;
                    }

                    if(Math.abs(offB) < Math.abs(off))
                    {
                        closest = "B";
                        off = offB;
                        minimumSeconds = toneSet.getMinimumBMilliseconds() / 1000.0;
                    }
                }
            }

            if(!Double.isFinite(off))
            {
                off = 0;
            }

            String match = "";

            if(!closest.isEmpty() && Math.abs(off) <= mTolerancePercent)
            {
                match = seconds >= minimumSeconds ? closest : closest + " short";
            }
            else if(!closest.isEmpty() && Math.abs(off) <= NEAR_PERCENT)
            {
                match = "near " + closest;
            }

            String transmission = mStartTransmission != null ? mStartTransmission : "";
            StationAlertLog.Tone tone = new StationAlertLog.Tone(mStart, mChannel, frequency, seconds, closest, off,
                match, transmission);
            mListener.accept(tone);
            pair(tone);
        }

        mBlocks = 0;
        mMissed = 0;
        mFrequencySum = 0;
        mStartTransmission = null;
    }

    /**
     * Pairs the tone with the tone right before it.  A pair that is this channel's page isn't reported because the
     * page has its own event.
     */
    private void pair(StationAlertLog.Tone tone)
    {
        StationAlertLog.Tone previous = mPrevious;
        long previousEnd = mPreviousEnd;
        mPrevious = tone;
        mPreviousEnd = mEnd;

        if(previous == null || tone.time() - previousEnd > TONE_OUT_GAP_MILLISECONDS ||
            previous.seconds() < TONE_OUT_MINIMUM_SECONDS || tone.seconds() < TONE_OUT_MINIMUM_SECONDS ||
            ToneOut.close(previous.frequency(), tone.frequency()))
        {
            return;
        }

        mPrevious = null;

        //A completed page already has its own event.  A short tone B still reports as our tones.
        if(isOurPage(previous, tone) && "A".equals(previous.match()) && "B".equals(tone.match()))
        {
            return;
        }

        boolean ourTones = isOurPage(previous, tone);

        if(mToneOutListener != null)
        {
            mToneOutListener.accept(new ToneOut(previous.time(), previous, tone, ourTones));
        }
    }

    private boolean isOurPage(StationAlertLog.Tone first, StationAlertLog.Tone second)
    {
        for(StationAlertToneSet toneSet: mToneSets)
        {
            if(toneSet.getKind() == StationAlertToneSet.Kind.TWO_TONE &&
                matches(first, toneSet.getToneA()) && matches(second, toneSet.getToneB()))
            {
                return true;
            }
        }

        return false;
    }

    private boolean matches(StationAlertLog.Tone tone, double frequency)
    {
        return frequency > 0 && Math.abs(tone.frequency() - frequency) <= frequency * mTolerancePercent / 100;
    }
}
