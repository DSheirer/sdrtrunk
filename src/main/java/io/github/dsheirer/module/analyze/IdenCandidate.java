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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * Identifies outbound Motorola iDEN by the three sync symbols on each of four simultaneous subcarriers.
 * See Signal Identification Wiki, Integrated Digital Enhanced Network (iDEN), "iDEN Frame Structure".
 * The carrier phases are independent. Correlate coherently within a carrier, then combine magnitudes.
 * Require the same timing and frequency hypothesis to match repeatedly at the 15 ms slot interval.
 */
public class IdenCandidate extends ProtocolCandidate
{
    public static final String NAME = "iDEN";
    private static final int BAUD = 4000;
    private static final int SLOT_SYMBOLS = 60;
    private static final int PHASES = 4;
    private static final int SLOTS = 9;
    private static final int REQUIRED = 7;
    private static final int[] CARRIERS = {-6750, -2250, 2250, 6750};
    //Sync phases in degrees relative to the first symbol on each carrier.
    private static final int[][] SYNC = {{0, 0, 180}, {0, -135, -90}, {0, 135, 90}, {0, 0, 180}};
    private static final double MIN_CORRELATION_SQUARED = 0.59;
    private double mSamplesPerSymbol;
    private float[] mI;
    private float[] mQ;
    private int mPointer;
    private Template[] mTemplates;

    public IdenCandidate()
    {
        super(NAME, CandidateGroup.PROTOCOL, 3, null);
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        if(sampleRate < 20_000)
        {
            throw new IllegalArgumentException("Insufficient bandwidth for iDEN");
        }

        mSamplesPerSymbol = sampleRate / BAUD;
        int length = (int)Math.round(3 * mSamplesPerSymbol);
        //Allow sync to straddle the last slot boundary. Each block searches all slot phases independently.
        mI = new float[(int)Math.ceil(SLOTS * SLOT_SYMBOLS * mSamplesPerSymbol) + length];
        mQ = new float[mI.length];
        mPointer = 0;
        //Residual tuning error after the analyzer has centered the signal.
        mTemplates = new Template[]{new Template(sampleRate, length, 0), new Template(sampleRate, length, -600),
            new Template(sampleRate, length, 600)};
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        int offset = 0;

        while(offset < samples.i().length)
        {
            int count = Math.min(mI.length - mPointer, samples.i().length - offset);
            System.arraycopy(samples.i(), offset, mI, mPointer, count);
            System.arraycopy(samples.q(), offset, mQ, mPointer, count);
            offset += count;
            mPointer += count;

            if(mPointer == mI.length)
            {
                if(detect())
                {
                    receiveEvidence("Waveform", "Outbound M16-QAM, 4 x 4000 baud, 15 ms slots");
                    getDetails().add(ProtocolDetails.VENDOR, "Motorola");
                }

                mPointer = 0;
            }
        }
    }

    private boolean detect()
    {
        for(Template template: mTemplates)
        {
            for(int phase = 0; phase < PHASES * SLOT_SYMBOLS; phase++)
            {
                double start = (double)phase / PHASES;
                int matches = 0;

                for(int slot = 0; slot < SLOTS; slot++)
                {
                    int index = (int)Math.round((start + slot * SLOT_SYMBOLS) * mSamplesPerSymbol);

                    if(template.matches(mI, mQ, index))
                    {
                        if(++matches >= REQUIRED)
                        {
                            return true;
                        }
                    }
                    else if(slot == 0 || matches + SLOTS - slot - 1 < REQUIRED)
                    {
                        //Only follow up first-slot peaks, and stop once too many slots have missed.
                        break;
                    }
                }
            }
        }

        return false;
    }

    @Override
    public void stop()
    {
        mI = null;
        mQ = null;
        mTemplates = null;
    }

    private static class Template
    {
        private final float[][] mCos;
        private final float[][] mSin;

        Template(double rate, int length, int offset)
        {
            mCos = new float[CARRIERS.length][length];
            mSin = new float[CARRIERS.length][length];

            for(int c = 0; c < CARRIERS.length; c++)
            {
                for(int n = 0; n < length; n++)
                {
                    double time = n / rate;
                    double angle = 2 * Math.PI * (CARRIERS[c] + offset) * time +
                        Math.toRadians(SYNC[c][(int)(time * BAUD)]);
                    mCos[c][n] = (float)Math.cos(angle);
                    mSin[c][n] = (float)Math.sin(angle);
                }
            }
        }

        boolean matches(float[] i, float[] q, int start)
        {
            int length = mCos[0].length;
            double energy = 0;
            double magnitude = 0;

            for(int n = start; n < start + length; n++)
            {
                energy += i[n] * i[n] + q[n] * q[n];
            }

            for(int c = 0; c < CARRIERS.length; c++)
            {
                double real = 0;
                double imaginary = 0;

                for(int n = 0; n < length; n++)
                {
                    real += i[start + n] * mCos[c][n] + q[start + n] * mSin[c][n];
                    imaginary += q[start + n] * mCos[c][n] - i[start + n] * mSin[c][n];
                }

                magnitude += Math.sqrt(real * real + imaginary * imaginary);
            }

            //Normalize by input and reference energy. A lone strong carrier contributes little to this score.
            return magnitude * magnitude > MIN_CORRELATION_SQUARED * energy * length * CARRIERS.length;
        }
    }
}
