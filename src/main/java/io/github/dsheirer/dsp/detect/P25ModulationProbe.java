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
package io.github.dsheirer.dsp.detect;

import io.github.dsheirer.dsp.detect.SignalTypeDetector.SignalType;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;

/**
 * Channel module for a hover listening P25 Phase 1 channel that reports, once, when a P25 signal is
 * on the frequency but the channel's decoder isn't decoding it: the sign that the channel has the wrong modulation
 * (C4FM for a simulcast LSM system).  Radio Reference doesn't list the modulation.
 *
 * The signal is recognised from the channel's baseband by {@link SignalTypeDetector}, which sees the P25 pattern in
 * either modulation.  On a recording of a simulcast system the C4FM decoder produced no message at all in 647 seconds
 * while the LSM decoder produced 93 voice frames, and the detector recognised P25 throughout the transmissions.
 */
public class P25ModulationProbe extends Module implements IComplexSamplesListener, IMessageListener,
    ISourceEventListener
{
    /**
     * A decoder with the right modulation produces a message within a few hundred milliseconds of a transmission
     * (0.1 s after the signal is recognised, on a recording).  The wait is short so that little of the first
     * transmission is lost.
     */
    public static final double UNDECODED_SECONDS = 0.75;
    /**
     * A gap this long in the signal starts the wait again
     */
    public static final double SIGNAL_GAP_SECONDS = 1.0;

    private final SignalTypeDetector mDetector;
    private final Runnable mListener;
    private double mSampleRate;
    private long mSamples;
    private long mSignalStart = -1;
    private long mSignalLast = -1;
    private volatile boolean mDecoded;
    private volatile boolean mReported;

    /**
     * Constructs an instance
     * @param sampleRate of the channel in Hertz
     * @param listener run once, on the channel's thread, when a P25 signal has gone undecoded
     */
    public P25ModulationProbe(double sampleRate, Runnable listener)
    {
        mSampleRate = sampleRate;
        mDetector = new SignalTypeDetector(sampleRate);
        mListener = listener;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return samples -> {
            if(mReported || mDecoded)
            {
                return;
            }

            boolean report;

            synchronized(mDetector)
            {
                SignalType type = mDetector.process(samples.i(), samples.q());
                mSamples += samples.i().length;
                report = update(type == SignalType.P25_PHASE1, mSamples, mSampleRate);
            }

            if(report && !mDecoded)
            {
                mReported = true;
                mListener.run();
            }
        };
    }

    /**
     * Follows the signal.
     * @param recognised true when P25 was recognised in the samples just processed
     * @param samples processed so far
     * @return true when P25 has been on the frequency for the undecoded time without a gap
     */
    boolean update(boolean recognised, long samples, double sampleRate)
    {
        if(mSignalLast >= 0 && samples - mSignalLast > SIGNAL_GAP_SECONDS * sampleRate)
        {
            mSignalStart = -1;
            mSignalLast = -1;
        }

        if(recognised)
        {
            if(mSignalStart < 0)
            {
                mSignalStart = samples;
            }

            mSignalLast = samples;
            return samples - mSignalStart >= UNDECODED_SECONDS * sampleRate;
        }

        return false;
    }

    @Override
    public Listener<IMessage> getMessageListener()
    {
        return message -> {
            //Any valid P25 message means the decoder has the signal
            if(message instanceof P25P1Message && message.isValid())
            {
                mDecoded = true;
            }
        };
    }

    /**
     * Indicates if the channel's decoder has decoded a P25 message
     */
    public boolean hasDecoded()
    {
        return mDecoded;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return event -> {
            if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                synchronized(mDetector)
                {
                    mSampleRate = event.getValue().doubleValue();
                    mDetector.setSampleRate(mSampleRate);
                    mSamples = 0;
                    mSignalStart = -1;
                    mSignalLast = -1;
                }
            }
        };
    }

    @Override
    public void reset()
    {
    }

    @Override
    public void start()
    {
    }

    @Override
    public void stop()
    {
    }
}
