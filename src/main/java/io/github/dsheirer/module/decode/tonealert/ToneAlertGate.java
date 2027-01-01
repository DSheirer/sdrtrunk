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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * Station alert audio gate for a channel, modeled on a Minitor pager.
 *
 * When the station alert mode is closed, channel audio is muted until the two-tone page is detected.  On detection
 * the audio opens immediately and the Minitor alert sound replaces the channel audio until the page tones end.  The
 * audio then stays open for the hold time and closes.  A repeated page plays the alert again and restarts the hold
 * time.  When the mode is open, all channel audio plays and pages still sound the alert.
 *
 * The call control is told when the gate's audio opens and closes.  The NBFM decoder starts and ends the channel's
 * calls from the noise squelch, so every transmission is a call and the gate only mutes its audio.
 */
public class ToneAlertGate implements TwoToneDetector.Listener
{
    private static final Logger mLog = LoggerFactory.getLogger(ToneAlertGate.class);

    public interface CallControl
    {
        void callStart();
        void callContinuation();
        void callEnd();
    }

    public interface PageListener
    {
        void pageDetected();
    }

    private final List<Slot> mSlots = new ArrayList<>();
    private final CallControl mCallControl;
    private final LongSupplier mClock;
    private final BooleanSupplier mMonitorOpen;
    private final long mHoldMilliseconds;
    private String mDescription;
    private Slot mAlertingSlot;
    private boolean mCallActive;
    private long mHoldUntil;
    private PageListener mPageListener;

    /**
     * Constructs an instance
     * @param toneA frequency in hertz
     * @param toneB frequency in hertz
     * @param tolerancePercent tone frequency tolerance
     * @param holdSeconds that the audio stays open after the page tones end
     * @param alertTone that plays while the page tones sound
     * @param callControl for the channel call state
     * @param clock that provides the current time in milliseconds
     * @param monitorOpen that indicates if the station alert mode is open
     */
    public ToneAlertGate(double toneA, double toneB, double tolerancePercent, int holdSeconds,
                         MinitorAlertTone alertTone, CallControl callControl, LongSupplier clock,
                         BooleanSupplier monitorOpen)
    {
        this(toneA, toneB, tolerancePercent, holdSeconds, TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS,
            TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS, alertTone, callControl, clock, monitorOpen);
    }

    /**
     * Constructs an instance
     * @param toneA frequency in hertz
     * @param toneB frequency in hertz
     * @param tolerancePercent tone frequency tolerance
     * @param holdSeconds that the audio stays open after the page tones end
     * @param minimumAMilliseconds minimum duration of tone A
     * @param minimumBMilliseconds minimum duration of tone B
     * @param alertTone that plays while the page tones sound
     * @param callControl for the channel call state
     * @param clock that provides the current time in milliseconds
     * @param monitorOpen that indicates if the station alert mode is open
     */
    public ToneAlertGate(double toneA, double toneB, double tolerancePercent, int holdSeconds,
                         int minimumAMilliseconds, int minimumBMilliseconds, MinitorAlertTone alertTone,
                         CallControl callControl, LongSupplier clock, BooleanSupplier monitorOpen)
    {
        mCallControl = callControl;
        mClock = clock;
        mMonitorOpen = monitorOpen;
        mHoldMilliseconds = holdSeconds * 1000L;
        addSlot(new TwoToneDetector(toneA, toneB, tolerancePercent, minimumAMilliseconds, minimumBMilliseconds,
            null), alertTone, "A " + toneA + " Hz / B " + toneB + " Hz");
        mDescription = mSlots.getFirst().description;
    }

    /**
     * Constructs a gate for every configured tone set on the channel.
     */
    public ToneAlertGate(List<StationAlertToneSet> toneSets, double tolerancePercent, int holdSeconds,
                         CallControl callControl, LongSupplier clock, BooleanSupplier monitorOpen)
    {
        mCallControl = callControl;
        mClock = clock;
        mMonitorOpen = monitorOpen;
        mHoldMilliseconds = holdSeconds * 1000L;

        for(StationAlertToneSet toneSet: toneSets)
        {
            if(toneSet == null || !toneSet.isConfigured())
            {
                continue;
            }

            TwoToneDetector detector = toneSet.getKind() == StationAlertToneSet.Kind.LONG_TONE ?
                TwoToneDetector.forLongTone(toneSet.getLongTone(), tolerancePercent,
                    toneSet.getMinimumLongMilliseconds(), null) :
                new TwoToneDetector(toneSet.getToneA(), toneSet.getToneB(), tolerancePercent,
                    toneSet.getMinimumAMilliseconds(), toneSet.getMinimumBMilliseconds(), null);
            addSlot(detector, new MinitorAlertTone(toneSet.getAlertSound()), toneSet.getDescription());
        }

        if(mSlots.isEmpty())
        {
            throw new IllegalArgumentException("Station alert needs at least one configured tone set");
        }

        mDescription = mSlots.getFirst().description;
    }

    /**
     * Creates a gate that uses the application station alert mode.
     * @param clock in milliseconds of the channel sample stream, so that recordings that play faster than real time
     * hold the audio open for the same stream time as a live channel
     */
    public static ToneAlertGate create(double toneA, double toneB, double tolerancePercent, int holdSeconds,
                                       CallControl callControl, LongSupplier clock)
    {
        return create(toneA, toneB, tolerancePercent, holdSeconds, TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS,
            TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS, callControl, clock);
    }

    /**
     * Creates a gate that uses the application station alert mode.
     * @param minimumAMilliseconds minimum duration of tone A
     * @param minimumBMilliseconds minimum duration of tone B
     * @param clock in milliseconds of the channel sample stream, so that recordings that play faster than real time
     * hold the audio open for the same stream time as a live channel
     */
    public static ToneAlertGate create(double toneA, double toneB, double tolerancePercent, int holdSeconds,
                                       int minimumAMilliseconds, int minimumBMilliseconds, CallControl callControl,
                                       LongSupplier clock)
    {
        return new ToneAlertGate(toneA, toneB, tolerancePercent, holdSeconds, minimumAMilliseconds,
            minimumBMilliseconds, new MinitorAlertTone(), callControl, clock, StationAlertMode::isOpen);
    }

    /**
     * Creates a gate for the channel tone sets that uses the application station alert mode.
     */
    public static ToneAlertGate create(List<StationAlertToneSet> toneSets, double tolerancePercent, int holdSeconds,
                                       CallControl callControl, LongSupplier clock)
    {
        return new ToneAlertGate(toneSets, tolerancePercent, holdSeconds, callControl, clock, StationAlertMode::isOpen);
    }

    private void addSlot(TwoToneDetector detector, MinitorAlertTone alertTone, String description)
    {
        Slot slot = new Slot(detector, alertTone, description);
        detector.setDetectionListener(slot);
        mSlots.add(slot);
    }

    /**
     * Sets the listener that is notified of each detected page, such as the page recorder.
     */
    public void setPageListener(PageListener listener)
    {
        mPageListener = listener;
    }

    /**
     * Sets the listener that receives the tone detector's measurement of every block, such as the tone log.
     */
    public void setBlockListener(TwoToneDetector.BlockListener listener)
    {
        mSlots.getFirst().detector.setBlockListener(listener);
    }

    /**
     * Processes a buffer of 8 kHz demodulated audio received while the carrier is present.
     * @param audio buffer
     * @return audio to play: the channel audio, the alert sound, or null to mute the buffer
     */
    public float[] process(float[] audio)
    {
        for(Slot slot: mSlots)
        {
            slot.detector.process(audio);
        }

        boolean audioOpen = mAlertingSlot != null || mMonitorOpen.getAsBoolean() || mClock.getAsLong() < mHoldUntil;

        if(!audioOpen)
        {
            endCall();
            return null;
        }

        if(mCallActive)
        {
            mCallControl.callContinuation();
        }
        else
        {
            mCallActive = true;
            mCallControl.callStart();
        }

        return mAlertingSlot != null ? mAlertingSlot.alertTone.next(audio.length) : audio;
    }

    /**
     * Notifies the gate that the carrier dropped (noise squelch closed).
     */
    public void carrierLost()
    {
        for(Slot slot: mSlots)
        {
            slot.detector.reset();
        }

        mAlertingSlot = null;
        endCall();
    }

    /**
     * @return true while the gate has started a call that hasn't ended
     */
    public boolean isCallActive()
    {
        return mCallActive;
    }

    /**
     * @return description of the page tones
     */
    public String getDescription()
    {
        return mDescription;
    }

    /**
     * @return true while the alert sound is playing
     */
    public boolean isAlerting()
    {
        return mAlertingSlot != null;
    }

    /**
     * @return true while the audio is held open after a page
     */
    public boolean isHeldOpen()
    {
        return mAlertingSlot != null || mClock.getAsLong() < mHoldUntil;
    }

    @Override
    public void twoToneDetected()
    {
        if(!mSlots.isEmpty())
        {
            slotDetected(mSlots.getFirst());
        }
    }

    @Override
    public void twoToneEnded()
    {
        if(!mSlots.isEmpty())
        {
            slotEnded(mSlots.getFirst());
        }
    }

    private void slotDetected(Slot slot)
    {
        mLog.info("Station alert - page detected [" + slot.description + "]");
        mDescription = slot.description;
        mAlertingSlot = slot;
        slot.alertTone.restart();

        if(mPageListener != null)
        {
            //A recording error must not stop the alert
            try
            {
                mPageListener.pageDetected();
            }
            catch(RuntimeException e)
            {
                mLog.error("Station alert - page listener error", e);
            }
        }
    }

    private void slotEnded(Slot slot)
    {
        if(mAlertingSlot == slot)
        {
            mAlertingSlot = null;

            for(Slot other: mSlots)
            {
                if(other != slot && other.detector.isMatched())
                {
                    mAlertingSlot = other;
                    break;
                }
            }
        }

        if(mAlertingSlot == null)
        {
            mHoldUntil = mClock.getAsLong() + mHoldMilliseconds;
            mLog.info("Station alert - page tones ended, audio open for " + (mHoldMilliseconds / 1000) + " seconds");
        }
    }

    private final class Slot implements TwoToneDetector.Listener
    {
        private final TwoToneDetector detector;
        private final MinitorAlertTone alertTone;
        private final String description;

        private Slot(TwoToneDetector detector, MinitorAlertTone alertTone, String description)
        {
            this.detector = detector;
            this.alertTone = alertTone;
            this.description = description;
        }

        @Override
        public void twoToneDetected()
        {
            slotDetected(this);
        }

        @Override
        public void twoToneEnded()
        {
            slotEnded(this);
        }
    }

    private void endCall()
    {
        if(mCallActive)
        {
            mCallActive = false;
            mCallControl.callEnd();
        }
    }
}
