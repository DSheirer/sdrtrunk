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

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.module.decode.dgps.DgpsMessage;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * Identifies framed data in short bursts. Each of eight possible symbol clock phases has its own framer.
 * The phases run continuously across buffers, so acquisition does not require a long training sequence.
 */
public class DataCandidate extends ProtocolCandidate
{
    public enum Mode
    {
        AX25("AX.25", 1200, 1200, 2200, "Bell 202"),
        AIS("AIS", 9600, 0, 0, "GMSK"),
        DGPS("DGPS", 9600, 0, 0, "2FSK"),
        ACARS("ACARS", 2400, 1200, 2400, "AM MSK"),
        DSTAR("D-STAR", 4800, 0, 0, "GMSK"),
        M17("M17", 4800, 0, 0, "4FSK"),
        RAIL("Railroad EOT/HOT", 1200, 1200, 1800, "FFSK"),
        DSC("Marine DSC", 1200, 1300, 2100, "VHF FSK"),
        SAME("NOAA SAME", 3125.0 / 6, 6250.0 / 3, 1562.5, "AFSK");

        final String label;
        final double baud;
        final double mark;
        final double space;
        final String description;

        Mode(String label, double baud, double mark, double space, String modulation)
        {
            this.label = label;
            this.baud = baud;
            this.mark = mark;
            this.space = space;
            description = modulation + " " + (baud == (int)baud ? Integer.toString((int)baud) : "520.83") + " baud";
        }

        /**
         * Candidate name of the mode
         */
        public String getLabel()
        {
            return label;
        }

        static boolean matches(String name)
        {
            for(Mode mode: values())
            {
                if(mode.label.equals(name))
                {
                    return true;
                }
            }

            return APRS.equals(name);
        }
    }

    /**
     * Candidate name of an AX.25 signal that carries APRS
     */
    public static final String APRS = "APRS (AX.25)";
    private final Mode mMode;
    private final DataFramer[] mPhases = new DataFramer[8];
    private double mRate;
    private double mClock;
    private long mTick;
    private long mLastMatch;
    private double[] mWindow;
    private float[] mMatchedFilter;
    private int mPointer;
    private Tone mMark;
    private Tone mSpace;
    private double mPreviousI;
    private double mPreviousQ;
    private double mOffset;
    private double mOffsetGain;
    private boolean mAprs;
    private DgpsAssembler mDgps;
    private Listener<DgpsMessage> mDgpsListener;
    private long mTimestamp;

    /** Optional channel output. Analysis alone only collects protocol details. */
    public void setDgpsListener(Listener<DgpsMessage> listener)
    {
        mDgpsListener = listener;
    }

    public DataCandidate(Mode mode)
    {
        //A complete checked frame or a distinctive phasing sequence is strong evidence by itself.
        super(mode.label, CandidateGroup.PROTOCOL, 1, null);
        mMode = mode;
    }

    @Override
    public boolean isBaseband()
    {
        return mMode.mark == 0 || mMode == Mode.ACARS;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mRate = isBaseband() ? sampleRate : 8000;
        int length = (int)Math.round(mRate / mMode.baud);
        if(length < 3)
        {
            throw new IllegalArgumentException("Insufficient samples per symbol");
        }

        if(mMode == Mode.M17)
        {
            //Match the transmit RRC pulse before slicing the four frequency levels.
            mMatchedFilter = FilterFactory.getRootRaisedCosineFilter(mRate, mMode.baud, 0.5, 8);
            length = mMatchedFilter.length;
        }

        mWindow = new double[length];
        mPointer = 0;
        mTick = 0;
        mLastMatch = -mPhases.length * 2;
        mClock = 0;
        mPreviousI = mPreviousQ = mOffset = 0;
        mOffsetGain = 1.0 / (32 * Math.round(mRate / mMode.baud));

        if(mMode.mark != 0)
        {
            mMark = new Tone(length, mMode.mark / mRate);
            mSpace = new Tone(length, mMode.space / mRate);
        }

        //Different timing phases may recover successive reference station pages.
        mDgps = mMode == Mode.DGPS ? new DgpsAssembler() : null;
        for(int x = 0; x < mPhases.length; x++)
        {
            mPhases[x] = switch(mMode)
            {
                case AX25, AIS -> new HdlcFramer(mMode == Mode.AIS);
                case DGPS -> new HdlcFramer(mDgps);
                case ACARS -> new DataFramer.Acars();
                case DSC -> new DataFramer.Dsc();
                case DSTAR -> new DigitalFramer.DStar();
                case M17 -> new DigitalFramer.M17();
                case RAIL -> new DigitalFramer.Rail();
                case SAME -> new DataFramer.Same();
            };
        }
    }

    @Override
    public void stop()
    {
        //Only complete frames count.
    }

    @Override
    protected void processAudio(float[] audio)
    {
        if(!isBaseband())
        {
            for(float sample: audio)
            {
                sample(sample);
            }
        }
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        if(!isBaseband())
        {
            return;
        }

        mTimestamp = samples.timestamp();
        for(int x = 0; x < samples.i().length; x++)
        {
            double i = samples.i()[x];
            double q = samples.q()[x];

            if(mMode == Mode.ACARS)
            {
                sample(Math.sqrt(i * i + q * q));
            }
            else
            {
                //Discriminate at the input rate to preserve the symbol bandwidth and remove residual DC.
                double angle = Math.atan2(q * mPreviousI - i * mPreviousQ, i * mPreviousI + q * mPreviousQ);
                mPreviousI = i;
                mPreviousQ = q;
                mOffset += (angle - mOffset) * mOffsetGain;
                sample(angle - mOffset);
            }
        }
    }

    private void sample(double value)
    {
        mWindow[mPointer] = value;
        mPointer = (mPointer + 1) % mWindow.length;
        mClock += mMode.baud * mPhases.length;
        if(mClock < mRate)
        {
            return;
        }

        int symbol = mMode.mark == 0 ? directSymbol() :
            (mMark.energy(mWindow, mPointer) > mSpace.energy(mWindow, mPointer) ? 1 : 0);

        while(mClock >= mRate)
        {
            mClock -= mRate;
            DataFramer framer = mPhases[(int)(mTick % mPhases.length)];
            String evidence = framer.receive(symbol);

            //Adjacent timing hypotheses often validate the same frame. Count it only once.
            if(evidence != null && mTick - mLastMatch > mPhases.length)
            {
                mLastMatch = mTick;
                mAprs |= APRS.equals(evidence);
                receiveEvidence(mMode.description, evidence);
                if(mDgps != null)
                {
                    DgpsMessage message = mDgps.assemble(mTimestamp);
                    if(message.station() >= 0)
                    {
                        getDetails().add(ProtocolDetails.REFERENCE_STATION, Integer.toString(message.station()));
                    }
                    getDetails().add(ProtocolDetails.SOURCE_LOCATION, message.getLocationText());
                    if(mDgpsListener != null)
                    {
                        mDgpsListener.receive(message);
                    }
                }
            }

            mTick++;
        }
    }

    /**
     * The Gaussian transmit filter already spreads each symbol into its neighbors. At 25 kHz a
     * full three-sample average can erase an isolated 9600 baud symbol. Apply mild peaking at
     * this rate. At higher rates integrate only the central portion of the symbol.
     */
    private int directSymbol()
    {
        if((mMode == Mode.AIS || mMode == Mode.DGPS) && mWindow.length == 3)
        {
            double center = mWindow[(mPointer + 1) % 3];
            return 1.6 * center > 0.3 * (mWindow[mPointer] + mWindow[(mPointer + 2) % 3]) ? 1 : 0;
        }

        double sum = 0;
        if(mMode == Mode.M17)
        {
            int pointer = mPointer;
            for(float tap: mMatchedFilter)
            {
                sum += mWindow[pointer] * tap;
                if(++pointer == mWindow.length)
                {
                    pointer = 0;
                }
            }

            //M17 dibits 00,01,10,11 correspond to +800,+2400,-800,-2400 Hz respectively.
            double deviation = sum * mRate / (2 * Math.PI);
            return (deviation < 0 ? 2 : 0) | (Math.abs(deviation) > 1600 ? 1 : 0);
        }

        int margin = mWindow.length / 4;
        for(int x = margin; x < mWindow.length - margin; x++)
        {
            sum += mWindow[(mPointer + x) % mWindow.length];
        }
        return sum > 0 ? 1 : 0;
    }

    @Override
    public CandidateResult getResult()
    {
        CandidateResult result = super.getResult();
        return mAprs ? new CandidateResult(APRS, result.group(), result.score(), result.validMessages(),
            result.invalidMessages(), result.details(), result.status()) : result;
    }

    /**
     * Least squares tone energy in a one-symbol window. Centered sine and cosine are orthogonal on
     * this symmetric grid. Removing the mean rejects the AM carrier and FM tuning offset even for
     * fractional cycles, such as the half-cycle low tone in ACARS.
     */
    private static class Tone
    {
        private final double[] mCos;
        private final double[] mSin;

        Tone(int length, double cyclesPerSample)
        {
            mCos = new double[length];
            mSin = new double[length];
            double sum = 0;

            for(int x = 0; x < length; x++)
            {
                double angle = 2 * Math.PI * cyclesPerSample * (x - (length - 1) * 0.5);
                mCos[x] = Math.cos(angle);
                mSin[x] = Math.sin(angle);
                sum += mCos[x];
            }

            double cosPower = 0;
            double sinPower = 0;

            for(int x = 0; x < length; x++)
            {
                mCos[x] -= sum / length;
                cosPower += mCos[x] * mCos[x];
                sinPower += mSin[x] * mSin[x];
            }

            for(int x = 0; x < length; x++)
            {
                mCos[x] /= Math.sqrt(cosPower);
                mSin[x] /= Math.sqrt(sinPower);
            }
        }

        double energy(double[] window, int pointer)
        {
            double i = 0;
            double q = 0;

            for(int x = 0; x < window.length; x++)
            {
                i += window[pointer] * mCos[x];
                q += window[pointer] * mSin[x];
                if(++pointer == window.length)
                {
                    pointer = 0;
                }
            }

            return i * i + q * q;
        }
    }
}
