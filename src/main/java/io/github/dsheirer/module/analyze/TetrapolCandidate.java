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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.module.decode.tetrapol.TetrapolDecoder;
import io.github.dsheirer.module.decode.tetrapol.message.PagingMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import io.github.dsheirer.module.decode.tetrapol.message.link.CircuitDataSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.SystemInfo;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Tsdu;
import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * Identifies TETRAPOL (PAS 0001-2): GMSK at 8000 bit/s in 160-bit, 20 ms frames.  Each frame starts with an 8-bit
 * header whose bits 1 to 7 are the frame synchronization sequence 1010011 in the transmitted (not yet differentially
 * decoded) bit stream, and the rest of the frame is scrambled.  The candidate's evidence is the sequence at the frame
 * period: a run of consecutive frames whose synchronization sequences nearly all
 * match.  A single 7-bit sequence is too short to be evidence; a run of them, 160 bits apart, isn't found by chance or
 * in another protocol.
 *
 * Both signal polarities are tested, since the sequence is in the transmitted bits and a receiver may invert the
 * spectrum.  Each of eight symbol clock phases has its own bit stream, as in the data candidate.
 *
 * The TETRAPOL decoder runs alongside the detector to report the details: the channel type (control or traffic), the
 * network identity of a control channel's system information (country code, network, location area and site) and
 * the scrambling code.  The decoder's messages provide the details only: the score is the detector's.
 */
public class TetrapolCandidate extends ProtocolCandidate
{
    /**
     * Name of the candidate.  It matches the TETRAPOL fingerprint and isn't confused with TETRA.
     */
    public static final String NAME = "Tetrapol";
    /**
     * Description of the modulation for the candidate's evidence
     */
    public static final String DESCRIPTION = "GMSK 8000 baud";
    static final double BIT_RATE = 8000;
    static final int FRAME_LENGTH = 160;
    /**
     * Frame synchronization sequence: bits 1 to 7 of the frame header
     */
    static final boolean[] FRAME_SYNC = {true, false, true, false, false, true, true};
    /**
     * Consecutive frames in a run, and the most bit errors allowed in the run's synchronization sequences.  A run of 8
     * frames (160 ms) with 4 of its 56 sequence bits wrong passes nearly every run of a usable signal, while random bits
     * match once in about 10^11 tests.
     */
    static final int RUN_FRAMES = 8;
    static final int MAX_RUN_ERRORS = 4;
    private static final int PHASES = 8;
    /**
     * Channel filter cutoff in Hertz: GMSK at 8000 bit/s spans about +/-3.7 kHz (99% power)
     */
    private static final double CUTOFF = 5000;
    /**
     * Detail labels and channel types
     */
    public static final String COUNTRY_CODE = "Country Code";
    public static final String SCRAMBLING_CODE = "Scrambling Code";
    public static final String CONTROL = "Control";
    public static final String TRAFFIC = "Traffic";
    private final SyncTracker[] mPhases = new SyncTracker[PHASES];
    private double mRate;
    private double mClock;
    private long mTick;
    private long mNextEvidence;
    private float[] mTaps;
    private float[] mHistoryI;
    private float[] mHistoryQ;
    private int mHistoryPointer;
    private double[] mWindow;
    private int mPointer;
    private double mPreviousI;
    private double mPreviousQ;
    private double mOffset;
    private double mOffsetGain;
    private TetrapolDecoder mDetailDecoder;

    public TetrapolCandidate()
    {
        //A run of matching frame synchronization sequences is strong evidence, but require a few runs.
        super(NAME, CandidateGroup.PROTOCOL, 5, null);
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        //The discriminator needs the full GMSK signal and at least three samples per bit.
        if(sampleRate < 3 * BIT_RATE)
        {
            throw new IllegalArgumentException("Insufficient samples per symbol");
        }

        mRate = sampleRate;
        mTaps = lowPass(sampleRate);
        mHistoryI = new float[mTaps.length];
        mHistoryQ = new float[mTaps.length];
        mHistoryPointer = 0;
        mWindow = new double[(int)Math.round(sampleRate / BIT_RATE)];
        mPointer = 0;
        mClock = 0;
        mTick = 0;
        mNextEvidence = 0;
        mPreviousI = mPreviousQ = mOffset = 0;
        //Track residual carrier offset over about a frame.  Scrambled frames balance their ones and zeros.
        mOffsetGain = BIT_RATE / FRAME_LENGTH / sampleRate;

        for(int x = 0; x < mPhases.length; x++)
        {
            mPhases[x] = new SyncTracker();
        }

        startDetailDecoder(sampleRate);
    }

    /**
     * Starts the TETRAPOL decoder that collects the details, when it accepts the sample rate.
     */
    private void startDetailDecoder(double sampleRate)
    {
        stopDetailDecoder();

        try
        {
            TetrapolDecoder decoder = new TetrapolDecoder(new DecodeConfigTetrapol());
            decoder.setMessageListener(this::receiveDetails);
            decoder.setSampleRate(sampleRate);
            decoder.start();
            mDetailDecoder = decoder;
        }
        catch(IllegalArgumentException e)
        {
            //The decoder needs more samples per symbol than the detector: the details aren't available
            mDetailDecoder = null;
        }
    }

    private void stopDetailDecoder()
    {
        if(mDetailDecoder != null)
        {
            mDetailDecoder.stop();
            mDetailDecoder.removeMessageListener();
            mDetailDecoder = null;
        }
    }

    /**
     * Collects the details of a valid message from the TETRAPOL decoder.  Only messages with a frame check sequence
     * (HDLC FCS) identify the channel type: a voice frame's 3-bit CRC passes too often by chance.
     */
    private void receiveDetails(IMessage message)
    {
        if(!(message instanceof TetrapolMessage) || !message.isValid())
        {
            return;
        }

        ProtocolDetails details = getDetails();

        switch(message)
        {
            case SystemInfo systemInfo ->
            {
                details.addDecisive(ProtocolDetails.CHANNEL_TYPE, CONTROL);

                if(systemInfo.isNormalMode())
                {
                    details.add(COUNTRY_CODE, String.valueOf(systemInfo.getCountryCode()));
                    details.add("Network", String.valueOf(systemInfo.getNetwork()));
                    details.add("Area", String.valueOf(systemInfo.getLocationArea()));
                }

                details.add("Site", "BN:" + systemInfo.getBnId() + " RSW:" + systemInfo.getRswId() + " BS:" +
                    systemInfo.getBsId());
            }
            case PagingMessage paging -> details.add(ProtocolDetails.CHANNEL_TYPE, CONTROL);
            case VoiceChannelSignalling vch -> details.add(ProtocolDetails.CHANNEL_TYPE, TRAFFIC);
            case CircuitDataSignalling cd -> details.add(ProtocolDetails.CHANNEL_TYPE, TRAFFIC);
            case Tsdu tsdu when tsdu.getChannel() == TetrapolLogicalChannel.SCH ||
                tsdu.getChannel() == TetrapolLogicalChannel.SCH_TI -> details.add(ProtocolDetails.CHANNEL_TYPE, TRAFFIC);
            default ->
            {
                //No details
            }
        }

        int scramblingCode = mDetailDecoder != null ? mDetailDecoder.getMessageFramer().getScramblingCode() : -1;

        if(scramblingCode >= 0)
        {
            details.add(SCRAMBLING_CODE, String.valueOf(scramblingCode));
        }
    }

    @Override
    public void stop()
    {
        //Only complete runs count.
        stopDetailDecoder();
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        float[] inI = samples.i();
        float[] inQ = samples.q();

        for(int x = 0; x < inI.length; x++)
        {
            mHistoryI[mHistoryPointer] = inI[x];
            mHistoryQ[mHistoryPointer] = inQ[x];
            mHistoryPointer = (mHistoryPointer + 1) % mTaps.length;

            double i = 0;
            double q = 0;
            int pointer = mHistoryPointer;

            for(float tap: mTaps)
            {
                i += tap * mHistoryI[pointer];
                q += tap * mHistoryQ[pointer];

                if(++pointer == mTaps.length)
                {
                    pointer = 0;
                }
            }

            double angle = Math.atan2(q * mPreviousI - i * mPreviousQ, i * mPreviousI + q * mPreviousQ);
            mPreviousI = i;
            mPreviousQ = q;
            mOffset += (angle - mOffset) * mOffsetGain;
            sample(angle - mOffset);
        }

        if(mDetailDecoder != null)
        {
            mDetailDecoder.receive(samples);
        }
    }

    /**
     * Decides a bit for each clock phase from the central half of the latest symbol's discriminator output
     */
    private void sample(double value)
    {
        mWindow[mPointer] = value;
        mPointer = (mPointer + 1) % mWindow.length;
        mClock += BIT_RATE * PHASES;

        if(mClock < mRate)
        {
            return;
        }

        int margin = mWindow.length / 4;
        double sum = 0;

        for(int x = margin; x < mWindow.length - margin; x++)
        {
            sum += mWindow[(mPointer + x) % mWindow.length];
        }

        boolean bit = sum > 0;

        while(mClock >= mRate)
        {
            mClock -= mRate;

            //Adjacent timing phases find the same run.  Count a run once, and the next run after it.
            if(mPhases[(int)(mTick % PHASES)].receive(bit) && mTick >= mNextEvidence)
            {
                mNextEvidence = mTick + (long)RUN_FRAMES * FRAME_LENGTH * PHASES;
                receiveEvidence("Modulation", DESCRIPTION);
            }

            mTick++;
        }
    }

    /**
     * Windowed sinc low-pass filter that removes the noise outside the signal before the discriminator, normalized for
     * unity gain
     */
    private static float[] lowPass(double sampleRate)
    {
        //Four bits long: a linear phase filter delays every symbol equally, so its length doesn't smear the symbols.
        int length = (int)(4 * sampleRate / BIT_RATE) | 1;
        float[] taps = new float[length];
        double cutoff = Math.min(CUTOFF / sampleRate, 0.45);
        double sum = 0;
        double[] values = new double[length];

        for(int x = 0; x < length; x++)
        {
            double n = x - (length - 1) / 2.0;
            double sinc = n == 0 ? 2 * cutoff : Math.sin(2 * Math.PI * cutoff * n) / (Math.PI * n);
            double window = 0.54 - 0.46 * Math.cos(2 * Math.PI * x / (length - 1));
            values[x] = sinc * window;
            sum += values[x];
        }

        for(int x = 0; x < length; x++)
        {
            taps[x] = (float)(values[x] / sum);
        }

        return taps;
    }

    /**
     * The latest bits of one clock phase, tested after each bit for a run of frame synchronization sequences that ends
     * with the latest bit
     */
    static class SyncTracker
    {
        private final boolean[] mBits = new boolean[RUN_FRAMES * FRAME_LENGTH];
        private int mPointer;
        private int mCount;

        /**
         * Adds a bit
         * @return true when the latest bits end a run of matching frame synchronization sequences, in either polarity
         */
        boolean receive(boolean bit)
        {
            mBits[mPointer] = bit;
            mPointer = (mPointer + 1) % mBits.length;

            //Bits from the first sequence of a run to the end of the last
            if(mCount < (RUN_FRAMES - 1) * FRAME_LENGTH + FRAME_SYNC.length)
            {
                mCount++;
                return false;
            }

            //Oldest bit of the latest sequence.  The sequences of the earlier frames are each a frame before it.
            int start = mPointer + mBits.length - FRAME_SYNC.length;
            int errors = 0;
            int checked = 0;

            for(int frame = 0; frame < RUN_FRAMES; frame++)
            {
                int first = start - frame * FRAME_LENGTH;

                for(int x = 0; x < FRAME_SYNC.length; x++)
                {
                    if(mBits[(first + x) % mBits.length] != FRAME_SYNC[x])
                    {
                        errors++;
                    }
                }

                checked += FRAME_SYNC.length;

                //Stop once neither polarity can pass
                if(errors > MAX_RUN_ERRORS && checked - errors > MAX_RUN_ERRORS)
                {
                    return false;
                }
            }

            return errors <= MAX_RUN_ERRORS || checked - errors <= MAX_RUN_ERRORS;
        }
    }
}
