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
import io.github.dsheirer.module.Module;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Channel module that watches the channel's complex baseband for a digital voice signal and reports, once, the first
 * one it recognises that the channel isn't already decoding.  Added to every hover listening channel: an FM channel
 * expects none of them, and a digital channel expects its own, so that another user's signal on the frequency is
 * recognised whatever the Radio Reference listing says.
 */
public class SignalTypeProbe extends Module implements IComplexSamplesListener, ISourceEventListener
{
    private final SignalTypeDetector mDetector;
    private final Consumer<SignalType> mListener;
    private final Set<SignalType> mExpected;
    private volatile boolean mReported;

    /**
     * Constructs an instance
     * @param sampleRate of the channel in Hertz
     * @param expected signal types that the channel's own decoder handles, which aren't reported
     * @param listener called once, on the channel's thread, with the signal type recognised
     */
    public SignalTypeProbe(double sampleRate, Set<SignalType> expected, Consumer<SignalType> listener)
    {
        mDetector = new SignalTypeDetector(sampleRate);
        mExpected = expected;
        mListener = listener;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return samples -> {
            if(!mReported)
            {
                SignalType type;

                synchronized(mDetector)
                {
                    type = mDetector.process(samples.i(), samples.q());
                }

                if(type != null && !mExpected.contains(type))
                {
                    mReported = true;
                    mListener.accept(type);
                }
            }
        };
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return event -> {
            if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                synchronized(mDetector)
                {
                    mDetector.setSampleRate(event.getValue().doubleValue());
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
