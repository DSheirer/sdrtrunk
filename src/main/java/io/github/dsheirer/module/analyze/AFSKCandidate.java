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

/**
 * Tests 30-symbol frames of 8 kHz FM audio for clocked mark/space transitions. No assumptions about
 * the preamble, byte framing or payload. Each matching frame counts once toward confidence.
 */
public class AFSKCandidate extends ProtocolCandidate
{
    private static final int SAMPLE_RATE = 8000;
    private final AFSKMode mMode;
    private final double mMidpoint;
    private final double mSymbol;
    private final double mClock;
    private final int mDecimation;
    private final int mSmoothing;
    private final float[] mAudio;
    private final double[] mFrequency;
    private final String mDescription;
    private int mPointer;

    public AFSKCandidate(AFSKMode mode)
    {
        super(mode.label, CandidateGroup.PROTOCOL, 6, null);
        mMode = mode;
        mMidpoint = (mode.mark + mode.space) / 2.0;
        //Place the backward channel near one quarter of the working sample rate, like the faster modes.
        mDecimation = mode == AFSKMode.V23_BACKWARD ? 5 : 1;
        mSymbol = (double)SAMPLE_RATE / mDecimation / mode.baud;
        mClock = 2 * Math.PI / mSymbol;
        mAudio = new float[30 * SAMPLE_RATE / mode.baud];
        mFrequency = new double[mAudio.length / mDecimation - 8];
        //Smooth longer symbols, leaving room for the four-sample phase measurement.
        mSmoothing = Math.max(1, (int)(mSymbol / 2) - 2);
        mDescription = mode.baud + " baud, " + mode.mark + "/" + mode.space + " Hz";
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mPointer = 0;
    }

    @Override
    public void stop()
    {
        mPointer = 0;
    }

    @Override
    protected void processAudio(float[] audio)
    {
        for(float sample: audio)
        {
            mAudio[mPointer++] = sample;

            if(mPointer == mAudio.length)
            {
                mPointer = 0;

                if((mDecimation == 1 || decimate()) && matches())
                {
                    receiveEvidence("AFSK", mDescription);
                }
            }
        }
    }

    /**
     * Average groups of five in place for the backward channel. Reject frames that lose most of their
     * AC power in the averaging filter, e.g. 1150/1210 Hz tones that would alias to 450/390 Hz.
     */
    private boolean decimate()
    {
        double sum = 0;
        double power = 0;
        double filteredPower = 0;

        for(int x = 0; x < mAudio.length; x += mDecimation)
        {
            double group = 0;

            for(int y = x; y < x + mDecimation; y++)
            {
                double sample = mAudio[y];
                group += sample;
                power += sample * sample;
            }

            sum += group;
            mAudio[x / mDecimation] = (float)(group / mDecimation);
            filteredPower += group * group / mDecimation;
        }

        double dc = sum * sum / mAudio.length;
        return filteredPower - dc > 0.5 * (power - dc);
    }

    private boolean matches()
    {
        //Form approximate quadrature samples with centered second and first differences. Both reject
        //the DC from receiver mistuning. Measure phase advance over four samples (one cycle at a quarter of the rate).
        double clockI = 0;
        double clockQ = 0;
        int transitions = 0;
        int singleSymbols = 0;
        double previous = -2 * mSymbol;
        int length = mFrequency.length - mSmoothing + 1;

        for(int x = 0; x < mFrequency.length; x++)
        {
            double i = 2 * mAudio[x + 2] - mAudio[x] - mAudio[x + 4];
            double q = 2 * (mAudio[x + 1] - mAudio[x + 3]);
            double nextI = 2 * mAudio[x + 6] - mAudio[x + 4] - mAudio[x + 8];
            double nextQ = 2 * (mAudio[x + 5] - mAudio[x + 7]);
            double phase = Math.atan2(i * nextQ - q * nextI, i * nextI + q * nextQ);
            mFrequency[x] = (0.25 + phase / (8 * Math.PI)) * SAMPLE_RATE / mDecimation;
        }

        for(int x = 0; x < length; x++)
        {
            double sum = 0;

            for(int y = x; y < x + mSmoothing; y++)
            {
                sum += mFrequency[y];
            }

            mFrequency[x] = sum / mSmoothing;

            //Transitions should cluster at a common phase of the symbol clock, wherever the frame started.
            if(x > 0 && (mFrequency[x] < mMidpoint) != (mFrequency[x - 1] < mMidpoint))
            {
                double crossing = x - (mFrequency[x] - mMidpoint) / (mFrequency[x] - mFrequency[x - 1]);
                //Slower rates can also align with this clock. Require some one-symbol runs.
                if(Math.abs(crossing - previous - mSymbol) < mSymbol / 3)
                {
                    singleSymbols++;
                }

                previous = crossing;
                clockI += Math.cos(mClock * crossing);
                clockQ += Math.sin(mClock * crossing);
                transitions++;
            }
        }

        if(transitions < 8 || singleSymbols < 2 || Math.hypot(clockI, clockQ) < 0.8 * transitions)
        {
            return false;
        }

        //Sample halfway between the recovered symbol boundaries. Require both tones, and reject nearby
        //pairs such as Bell 202 and V.23 Mode 2 by checking each mean separately. Individual estimates
        //can vary by 1/8 of the baud rate, but the mean must be within 4% (48 Hz at 1200 baud).
        double center = Math.atan2(clockQ, clockI) / mClock + mSymbol / 2;
        int marks = 0;
        int spaces = 0;
        int symbols = 0;
        double markSum = 0;
        double spaceSum = 0;

        for(double t = center; t < length - 0.5; t += mSymbol)
        {
            double frequency = mFrequency[(int)Math.round(t)];
            symbols++;

            if(Math.abs(frequency - mMode.mark) < mMode.baud / 8.0)
            {
                marks++;
                markSum += frequency;
            }
            else if(Math.abs(frequency - mMode.space) < mMode.baud / 8.0)
            {
                spaces++;
                spaceSum += frequency;
            }
        }

        return marks >= 5 && spaces >= 5 && marks + spaces >= 0.85 * symbols &&
            Math.abs(markSum / marks - mMode.mark) < mMode.baud / 25.0 &&
            Math.abs(spaceSum / spaces - mMode.space) < mMode.baud / 25.0;
    }
}
