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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import java.util.Arrays;

/**
 * Decoder for differential GPS (DGPS) corrections that a reference station transmits to survey equipment: Trimble
 * compact measurement records (CMR and CMR+) in HDLC frames, 9600 baud 2FSK.
 *
 * All of the protocol is in this package, except for the HDLC framing that it shares with other protocols.
 *
 * As a FeedbackDecoder, this decoder provides its soft symbols to the channel's symbol view, with the nominal frequency
 * deviation on the +/- PI/2 radian lines.  The demodulator produces a symbol for each of several clock phases, so the
 * view gets one symbol for each symbol period, from the phase with the widest eye opening.  The decoder doesn't request
 * frequency corrections.
 */
public class DgpsDecoder extends FeedbackDecoder implements IComplexSamplesListener, ISourceEventListener
{
    private static final int PHASES = DgpsDemodulator.PHASES;
    private static final float SYMBOL_VIEW_MAXIMUM = (float)Math.PI;
    private static final float SYMBOL_VIEW_LEVEL = SYMBOL_VIEW_MAXIMUM / 2.0f;
    /* Averages the eye opening of each clock phase over about 32 symbols */
    private static final float EYE_GAIN = 1.0f / 32.0f;
    private final float[] mSymbols = new float[PHASES];
    private final float[] mEyeOpenings = new float[PHASES];
    private int mPhase;
    private DgpsDemodulator mDemodulator;
    private DgpsMessageFramer mMessageFramer;
    private double mSampleRate;

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DGPS;
    }

    @Override
    public String getProtocolDescription()
    {
        return "DGPS";
    }

    /**
     * Sets the sample rate and discards any partial transmission
     * @param sampleRate of the complex samples
     * @throws IllegalArgumentException if the sample rate is too low
     */
    public void setSampleRate(double sampleRate)
    {
        mSampleRate = sampleRate;
        setDecimatedSampleRate(sampleRate);
        reset();
    }

    @Override
    public void reset()
    {
        mDemodulator = null;
        mPhase = 0;
        Arrays.fill(mEyeOpenings, 0);

        if(mSampleRate > 0)
        {
            mMessageFramer = new DgpsMessageFramer(getMessageListener());
            mDemodulator = new DgpsDemodulator(mSampleRate, this::process);
        }
    }

    /**
     * Processes the soft symbol for the next clock phase
     */
    private void process(float symbol)
    {
        mMessageFramer.process(symbol > 0);
        mSymbols[mPhase] = symbol;
        //Limit the discriminator's noise peaks, so that noise ahead of a burst doesn't dominate the average
        mEyeOpenings[mPhase] += (Math.min(Math.abs(symbol), 2.0f) - mEyeOpenings[mPhase]) * EYE_GAIN;

        if(++mPhase == PHASES)
        {
            mPhase = 0;
            int widest = 0;

            for(int x = 1; x < PHASES; x++)
            {
                if(mEyeOpenings[x] > mEyeOpenings[widest])
                {
                    widest = x;
                }
            }

            broadcast(Math.clamp(mSymbols[widest] * SYMBOL_VIEW_LEVEL, -SYMBOL_VIEW_MAXIMUM, SYMBOL_VIEW_MAXIMUM));
        }
    }

    /**
     * Processes the channel's complex samples
     */
    private void process(ComplexSamples samples)
    {
        if(mDemodulator != null && isRunning())
        {
            mMessageFramer.setTimestamp(samples.timestamp());
            mDemodulator.process(samples);
        }
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this::process;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return event -> {
            if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
            {
                setSampleRate(event.getValue().doubleValue());
            }
        };
    }
}
