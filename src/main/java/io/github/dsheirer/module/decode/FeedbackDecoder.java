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

package io.github.dsheirer.module.decode;

import io.github.dsheirer.sample.Listener;
import java.util.Arrays;
import io.github.dsheirer.source.ISourceEventProvider;
import io.github.dsheirer.source.SourceEvent;

/**
 * Decoder that provides feedback to signal source(s) via SourceEvent broadcasts and supports registering source
 * event listeners.
 */
public abstract class FeedbackDecoder extends PrimaryDecoder implements ISourceEventProvider
{
    private static final double TWO_PI = 2 * Math.PI;
    private Listener<SourceEvent> mSourceEventListener;
    private volatile Listener<Float> mSymbolListener;
    private volatile ISymbolSampleListener mSymbolSampleListener;
    //Modulation last sent to the symbol sample listener (decoder thread), and cleared when the listener is set or
    //removed so that a re-registered listener receives the modulation again
    private volatile boolean mModulationSent = false;
    private SymbolModulation mModulation;
    //Signal magnitude delay for the modulation analysis display (decoder thread only): samples of delay, the magnitude
    //history carried across sample buffers, and whether the history follows the previous buffer
    private double mMagnitudeDelay = 0.0;
    private float[] mMagnitudeHistory = new float[0];
    private boolean mMagnitudeActive = false;
    private double mSampleRate;

    /**
     * Sets the decimated final sample rate that will be used for reporting decoder PLL errors.
     * @param rate in Hertz
     */
    protected void setDecimatedSampleRate(double rate)
    {
        mSampleRate = rate;
    }

    /**
     * Protocol description suitable for display in the user interface
     * @return description
     */
    public abstract String getProtocolDescription();

    /**
     * Registers the listener to receive source events from this decoder
     */
    @Override
    public void setSourceEventListener(Listener<SourceEvent> listener)
    {
        mSourceEventListener = listener;
    }

    /**
     * Deregisters the listener from receiving source events from this decoder.
     */
    @Override
    public void removeSourceEventListener()
    {
        mSourceEventListener = null;
    }

    /**
     * Broadcasts the specified source event to the optional registered source event listener
     */
    public void broadcast(SourceEvent sourceEvent)
    {
        if(mSourceEventListener != null)
        {
            mSourceEventListener.receive(sourceEvent);
        }
    }

    /**
     * Processes the current phase-locked loop (PLL) measurement and sends to the channel frequency error manager to
     * correct the error by mixing the incoming sample stream to remove the error.
     *
     * Note: this source event error measurement is rebroadcast by the ProcessingChain and received by the
     * ChannelFrequencyErrorManager that lives within the TunerChannelSource where it adjusts the channel's mixer to
     * incrementally correct and drive the error toward zero in concert with the parent tuner's auto PPM correction.
     *
     * @param pllError as measured in the decoder, in Radians.
     */
    public void processPLLError(float pllError)
    {
        long correctionRequestHertz = (long)(mSampleRate / TWO_PI * pllError);
        broadcast(SourceEvent.frequencyCorrectionRequest(correctionRequestHertz));
    }

    /**
     * Registers the listener to receive demodulated symbols.
     * @param listener to receive symbols.
     */
    public void setSymbolListener(Listener<Float> listener)
    {
        mSymbolListener = listener;
    }

    /**
     * Removes any registered symbol listener
     */
    public void removeSymbolListener()
    {
        mSymbolListener = null;
    }

    /**
     * Registers the listener to receive demodulated symbols with the complex sample at each symbol instant.
     * @param listener to receive symbols and samples.
     */
    public void setSymbolSampleListener(ISymbolSampleListener listener)
    {
        mSymbolSampleListener = listener;
        mModulationSent = false;
    }

    /**
     * Removes any registered symbol sample listener
     */
    public void removeSymbolSampleListener()
    {
        mSymbolSampleListener = null;
        mModulationSent = false;
    }

    /**
     * Indicates if a symbol sample listener is registered, so decoders only provide the complex samples while
     * something displays them.
     */
    public boolean hasSymbolSampleListener()
    {
        return mSymbolSampleListener != null;
    }

    /**
     * Complex samples for the modulation analysis display, provided only while a symbol sample listener is
     * registered.  Display only: it does not affect decoding.
     * @param i inphase samples ahead of the demodulator
     * @param q quadrature samples ahead of the demodulator
     * @return inphase and quadrature samples, or null when there is no listener.
     */
    protected float[][] getSymbolSamples(float[] i, float[] q)
    {
        return mSymbolSampleListener != null ? new float[][]{i, q} : null;
    }

    /**
     * Sets the delay that aligns the signal magnitude, ahead of an FM demodulator, with the demodulated samples: half
     * a sample for the demodulator (the phase change between consecutive samples) plus the receive filter's
     * (taps - 1) / 2, which is taps / 2.  Decoder thread only.
     * @param receiveFilterTaps number of taps in the receive (pulse shaping) filter after the demodulator.
     */
    protected void setSymbolMagnitudeDelay(int receiveFilterTaps)
    {
        mMagnitudeDelay = receiveFilterTaps / 2.0;
        mMagnitudeActive = false;
    }

    /**
     * Signal magnitude for the modulation analysis display, aligned with the demodulated samples (see
     * setSymbolMagnitudeDelay()), provided only while a symbol sample listener is registered.  The magnitude is
     * delayed rather than the complex samples, since interpolating the complex samples of an FM signal between samples
     * reduces their magnitude with the phase change.  Display only: it does not affect decoding.  Decoder thread only.
     * @param i inphase samples ahead of the demodulator
     * @param q quadrature samples ahead of the demodulator
     * @return delayed magnitudes, or null when there is no listener.
     */
    protected float[] getSymbolMagnitudes(float[] i, float[] q)
    {
        if(mSymbolSampleListener == null)
        {
            mMagnitudeActive = false;
            return null;
        }

        int whole = (int)Math.floor(mMagnitudeDelay);
        double fraction = mMagnitudeDelay - whole;
        int historyLength = whole + 1;

        if(!mMagnitudeActive || mMagnitudeHistory.length != historyLength)
        {
            //Don't reuse magnitudes from before the listener was (re)registered
            mMagnitudeHistory = new float[historyLength];
            Arrays.fill(mMagnitudeHistory, Float.NaN);
            mMagnitudeActive = true;
        }

        //Magnitudes of the history followed by this buffer
        float[] magnitudes = new float[historyLength + i.length];
        System.arraycopy(mMagnitudeHistory, 0, magnitudes, 0, historyLength);

        for(int x = 0; x < i.length; x++)
        {
            magnitudes[historyLength + x] = (float)Math.sqrt(i[x] * i[x] + q[x] * q[x]);
        }

        //Output n is the magnitude at n - delay: between buffer positions n + historyLength - whole - 1 and the next
        float[] delayed = new float[i.length];

        for(int x = 0; x < i.length; x++)
        {
            int index = x + historyLength - whole - 1;
            delayed[x] = (float)(magnitudes[index + 1] + (magnitudes[index] - magnitudes[index + 1]) * fraction);
        }

        System.arraycopy(magnitudes, magnitudes.length - historyLength, mMagnitudeHistory, 0, historyLength);
        return delayed;
    }

    /**
     * Broadcasts the demodulated symbol to a symbol listener.
     * @param symbol in range 0 to +/- PI radians
     */
    public void broadcast(float symbol)
    {
        Listener<Float> symbolListener = mSymbolListener;

        if(symbolListener != null)
        {
            symbolListener.receive(symbol);
        }
    }

    /**
     * Broadcasts the demodulated symbol with its traces to a symbol sample listener (see ISymbolSampleListener).
     * Decoder thread only.
     * @param modulation parameters of the symbols
     * @param symbol in range 0 to +/- PI radians
     * @param deviation trace in Hertz
     * @param magnitude trace
     * @param i trace, or null
     * @param q trace, or null
     */
    public void broadcastSymbolSample(SymbolModulation modulation, float symbol, float[] deviation, float[] magnitude,
                                      float[] i, float[] q)
    {
        ISymbolSampleListener sampleListener = mSymbolSampleListener;

        if(sampleListener != null)
        {
            if(!mModulationSent || !modulation.equals(mModulation))
            {
                mModulationSent = true;
                mModulation = modulation;
                sampleListener.modulation(modulation);
            }

            sampleListener.receive(symbol, deviation, magnitude, i, q);
        }
    }

    /**
     * Notifies a symbol sample listener that the next symbol doesn't immediately follow the previous symbol (for
     * example when bursts are missing).
     * @param symbols periods missing between the previous symbol and the next, beyond the usual one, or Float.NaN when
     * not known.
     */
    public void broadcastSymbolGap(float symbols)
    {
        ISymbolSampleListener sampleListener = mSymbolSampleListener;

        if(sampleListener != null)
        {
            sampleListener.gap(symbols);
        }
    }
}
