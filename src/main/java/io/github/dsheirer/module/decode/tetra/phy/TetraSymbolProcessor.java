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

package io.github.dsheirer.module.decode.tetra.phy;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.dsp.symbol.DibitToByteBufferAssembler;
import io.github.dsheirer.module.decode.FeedbackDecoder;
import io.github.dsheirer.module.decode.ISymbolSampleListener;
import io.github.dsheirer.module.decode.SymbolModulation;
import io.github.dsheirer.sample.Listener;
import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * TETRA pi/4-DQPSK symbol processor: soft sync detection, symbol timing recovery, carrier offset estimation and soft
 * symbol decisions from matched filtered complex baseband samples.
 *
 * Each symbol is differentially demodulated in the complex domain: d(t) = x(t) * conj(x(t - samplesPerSymbol)), where
 * x(t) is interpolated from the sample stream, so that no phase unwrapping is required.
 *
 * 1. Acquisition: every sample position is tested for the synchronization training sequence with the soft sync
 * detector, which is insensitive to the carrier offset.  A detection is confirmed only when the burst listener
 * successfully decodes the burst (block code check), at which point the processor is synchronized.
 * 2. Tracking: bursts recur at the 255 symbol timeslot period.  The training sequences (synchronization or normal 1/2)
 * correct the timing and the carrier offset of each burst, and the fourth power of all of the burst's symbols refines
 * the carrier offset.
 * 3. Synchronization is lost after a run of bursts without any successful decode.
 */
public class TetraSymbolProcessor
{
    public static final int SYMBOL_RATE = 18000;
    public static final int SLOT_SYMBOLS = 255;
    //Symbol index (0-based) of the first symbol of the synchronization training sequence, for both TMO and DMO
    private static final int SYNC_TRAINING_SYMBOL = 107;
    //Minimum soft sync scores to detect sync during acquisition and to apply a timing correction while tracking
    private static final float ACQUISITION_THRESHOLD = 0.72f;
    private static final float TRACKING_THRESHOLD = 0.75f;
    //Timing search range (samples) and step while tracking, and the fine search step during acquisition
    private static final double TRACKING_SEARCH_RANGE = 1.5;
    private static final double TIMING_SEARCH_STEP = 0.125;
    //Consecutive bursts without a successful decode before synchronization is abandoned.  In DMO the master transmits
    //only in some slots and a transmission ends without notice, so empty slots are counted as failures too.
    private static final int MAX_FAILED_BURSTS_TMO = 36;
    private static final int MAX_FAILED_BURSTS_DMO = 72;
    private static final float OFFSET_TRAINING_GAIN = 0.25f;
    //Timing loop gain: base station symbol timing is stable, so the per-burst measurement is heavily smoothed
    private static final double TIMING_GAIN = 0.15;
    //Weight of the previous phase reference relative to the current symbol in the decision feedback detector
    private static final double DECISION_FEEDBACK = 0.3;
    private static final float OFFSET_SYMBOL_GAIN = 0.5f;
    //Report the carrier offset to the tuner after this many successfully decoded bursts (~1 second)
    private static final int PLL_REPORT_BURSTS = 70;

    private final FeedbackDecoder mFeedbackDecoder;
    //Modulation analysis display only: deviation and complex sample traces across each symbol period of the most
    //recent burst
    private static final SymbolModulation SYMBOL_MODULATION = new SymbolModulation(SYMBOL_RATE, 3.0 * SYMBOL_RATE / 8.0,
            true);
    private float[][] mTraceDeviation;
    private float[][] mTraceI;
    private float[][] mTraceQ;
    private float[][] mTraceMagnitude;
    private double mSymbolBurstStart;
    //Samples removed from the start of the sample buffer since construction, and the absolute sample position of the
    //last symbol broadcast, so that the display can advance its carrier phase across missing bursts
    private double mSamplesRemoved = 0;
    private double mLastSymbolPosition = Double.NaN;
    private final ITetraBurstListener mBurstListener;
    private static final int MAX_RECORDED_GAP_SLOTS = 72;
    private final DibitToByteBufferAssembler mDibitAssembler = new DibitToByteBufferAssembler(300);
    private final TetraSoftSyncDetector mSyncDetector = new TetraSoftSyncDetector(TetraTrainingSequence.SYNCHRONIZATION);
    private final TetraSoftSyncDetector mNormalDetector1 = new TetraSoftSyncDetector(TetraTrainingSequence.NORMAL_1);
    private final TetraSoftSyncDetector mNormalDetector2 = new TetraSoftSyncDetector(TetraTrainingSequence.NORMAL_2);
    private final float[] mCorrelationI = new float[19];
    private final float[] mCorrelationQ = new float[19];
    private TetraMode mMode = TetraMode.TMO;
    private Listener<ByteBuffer> mBufferListener;
    private double mSamplesPerSymbol = 50000.0 / SYMBOL_RATE;
    private double mSampleRate = 50000.0;
    private float[] mI = new float[0];
    private float[] mQ = new float[0];
    private int mCount;
    //Unit differential symbol at each sample position, used for acquisition
    private float[] mDifferentialI = new float[0];
    private float[] mDifferentialQ = new float[0];
    private int mDifferentialCount;
    //Acquisition scan position (sample index of the first training symbol) or tracking burst start (symbol 0) position
    private double mScanPosition;
    private double mBurstStart;
    private boolean mSynchronized;
    //Carrier offset in radians per symbol
    private float mOffset;
    private int mFailedBursts;
    private int mSlotsSinceLastBurst;
    //Timeslot periods since the last burst in the recorded bit stream
    private int mSlotsSinceLastRecorded;
    private int mGoodBursts;
    private long mTimestamp;

    public TetraSymbolProcessor(FeedbackDecoder feedbackDecoder, ITetraBurstListener burstListener)
    {
        mFeedbackDecoder = feedbackDecoder;
        mBurstListener = burstListener;
        setSampleRate(mSampleRate);
    }

    /**
     * Sets the burst structure to process
     */
    public void setMode(TetraMode mode)
    {
        mMode = mode;
        reset();
    }

    /**
     * Sets the sample rate of the matched filtered sample stream
     */
    public void setSampleRate(double sampleRate)
    {
        mSampleRate = sampleRate;
        mSamplesPerSymbol = sampleRate / SYMBOL_RATE;
        int capacity = (int)Math.ceil(mSamplesPerSymbol * SLOT_SYMBOLS * 4);
        mI = new float[capacity];
        mQ = new float[capacity];
        mDifferentialI = new float[capacity];
        mDifferentialQ = new float[capacity];
        reset();
    }

    /**
     * Discards buffered samples and synchronization
     */
    public void reset()
    {
        mCount = 0;
        mDifferentialCount = 0;
        mScanPosition = Math.ceil(SYNC_TRAINING_SYMBOL * mSamplesPerSymbol) + 4;
        mSynchronized = false;
        mOffset = 0;
        mFailedBursts = 0;
        mSlotsSinceLastBurst = 0;
        mSlotsSinceLastRecorded = 0;
    }

    public boolean isSynchronized()
    {
        return mSynchronized;
    }

    /**
     * Carrier offset in Hertz, as measured from the most recent bursts
     */
    public double getCarrierOffset()
    {
        return mOffset * SYMBOL_RATE / (2.0 * Math.PI);
    }

    public void setBufferListener(Listener<ByteBuffer> listener)
    {
        mDibitAssembler.setBufferListener(listener);
    }

    public boolean hasBufferListener()
    {
        return mDibitAssembler.hasBufferListeners();
    }

    /**
     * Timestamp of the most recently received samples
     */
    public void setTimestamp(long timestamp)
    {
        mTimestamp = timestamp;
    }

    /**
     * Processes matched filtered complex samples
     */
    public void process(float[] i, float[] q)
    {
        int offset = 0;

        while(offset < i.length)
        {
            if(mCount == mI.length)
            {
                compact();
            }

            int length = Math.min(i.length - offset, mI.length - mCount);
            System.arraycopy(i, offset, mI, mCount, length);
            System.arraycopy(q, offset, mQ, mCount, length);
            mCount += length;
            offset += length;
            processBuffer();
        }
    }

    /**
     * Discards samples that are no longer needed from the front of the buffer
     */
    private void compact()
    {
        double earliest = mSynchronized ? mBurstStart : mScanPosition - SYNC_TRAINING_SYMBOL * mSamplesPerSymbol;
        int remove = (int)Math.floor(earliest - mSamplesPerSymbol) - 8;

        if(remove <= 0)
        {
            //Shouldn't happen since the buffer holds 4 slots - discard everything
            reset();
            return;
        }

        remove = Math.min(remove, mCount);
        System.arraycopy(mI, remove, mI, 0, mCount - remove);
        System.arraycopy(mQ, remove, mQ, 0, mCount - remove);
        mCount -= remove;

        if(mDifferentialCount > remove)
        {
            System.arraycopy(mDifferentialI, remove, mDifferentialI, 0, mDifferentialCount - remove);
            System.arraycopy(mDifferentialQ, remove, mDifferentialQ, 0, mDifferentialCount - remove);
            mDifferentialCount -= remove;
        }
        else
        {
            mDifferentialCount = 0;
        }

        mScanPosition = Math.max(mScanPosition - remove, Math.ceil(SYNC_TRAINING_SYMBOL * mSamplesPerSymbol) + 4);
        mBurstStart -= remove;
        mSamplesRemoved += remove;
    }

    private void processBuffer()
    {
        boolean progress = true;

        while(progress)
        {
            progress = mSynchronized ? track() : acquire();
        }
    }

    /**
     * Number of samples following a burst start position that are required to demodulate the burst
     */
    private double burstSampleLength()
    {
        return SLOT_SYMBOLS * mSamplesPerSymbol + TRACKING_SEARCH_RANGE + 4;
    }

    /**
     * Updates the per-sample unit differential symbols used for acquisition
     */
    private void updateDifferential(int end)
    {
        int start = Math.max(mDifferentialCount, (int)Math.ceil(mSamplesPerSymbol) + 2);

        for(int x = start; x < end; x++)
        {
            double delayed = x - mSamplesPerSymbol;
            float previousI = interpolate(mI, delayed);
            float previousQ = interpolate(mQ, delayed);
            float dI = mI[x] * previousI + mQ[x] * previousQ;
            float dQ = mQ[x] * previousI - mI[x] * previousQ;
            float magnitude = (float)Math.sqrt(dI * dI + dQ * dQ);
            mDifferentialI[x] = magnitude > 0 ? dI / magnitude : 0;
            mDifferentialQ[x] = magnitude > 0 ? dQ / magnitude : 0;
        }

        mDifferentialCount = Math.max(mDifferentialCount, end);
    }

    /**
     * Correlates the synchronization training sequence whose first symbol is at the (whole) sample position, using the
     * cached per-sample differential symbols with linear interpolation.
     */
    private float scan(double position)
    {
        int length = mSyncDetector.getSequence().length();

        for(int k = 0; k < length; k++)
        {
            double sample = position + k * mSamplesPerSymbol;
            int index = (int)sample;
            float mu = (float)(sample - index);
            mCorrelationI[k] = mDifferentialI[index] + (mDifferentialI[index + 1] - mDifferentialI[index]) * mu;
            mCorrelationQ[k] = mDifferentialQ[index] + (mDifferentialQ[index + 1] - mDifferentialQ[index]) * mu;
        }

        return mSyncDetector.correlate(mCorrelationI, mCorrelationQ);
    }

    /**
     * Searches for the synchronization training sequence
     * @return true if the processor made progress and should be invoked again
     */
    private boolean acquire()
    {
        //Samples required following the first training symbol to process a complete burst
        double following = burstSampleLength() - SYNC_TRAINING_SYMBOL * mSamplesPerSymbol + mSamplesPerSymbol;

        if(mScanPosition + following >= mCount)
        {
            return false;
        }

        updateDifferential(mCount);

        while(mScanPosition + following < mCount)
        {
            if(scan(mScanPosition) >= ACQUISITION_THRESHOLD)
            {
                //Find the best scoring timing within the following symbol period
                double best = mScanPosition;
                float bestScore = 0;

                for(double candidate = mScanPosition - 0.5; candidate <= mScanPosition + mSamplesPerSymbol;
                    candidate += TIMING_SEARCH_STEP)
                {
                    float score = correlate(mSyncDetector, candidate);

                    if(score > bestScore)
                    {
                        bestScore = score;
                        best = candidate;
                    }
                }

                correlate(mSyncDetector, best);
                float offset = mSyncDetector.getOffset();
                double burstStart = best - SYNC_TRAINING_SYMBOL * mSamplesPerSymbol;
                mOffset = offset;
                mSlotsSinceLastBurst = 0;
                //The gap since the last recorded burst isn't known after acquisition
                mSlotsSinceLastRecorded = 0;

                if(burstStart >= mSamplesPerSymbol + 2 &&
                    demodulate(burstStart, TetraTrainingSequence.SYNCHRONIZATION, bestScore))
                {
                    mSynchronized = true;
                    mFailedBursts = 0;
                    mBurstStart = burstStart + SLOT_SYMBOLS * mSamplesPerSymbol;
                    return true;
                }

                mOffset = 0;
                mScanPosition = Math.ceil(best + mSamplesPerSymbol);
            }
            else
            {
                mScanPosition += 1.0;
            }
        }

        return false;
    }

    /**
     * Processes the next burst while synchronized
     * @return true if a burst was processed
     */
    private boolean track()
    {
        if(mBurstStart + burstSampleLength() >= mCount)
        {
            return false;
        }

        double bestAdjustment = 0;
        float bestScore = 0;
        TetraSoftSyncDetector bestDetector = mNormalDetector1;

        for(TetraSoftSyncDetector detector: new TetraSoftSyncDetector[]{mSyncDetector, mNormalDetector1, mNormalDetector2})
        {
            int symbol = detector == mSyncDetector ? SYNC_TRAINING_SYMBOL : mMode.getNormalTrainingSymbol();
            double position = mBurstStart + symbol * mSamplesPerSymbol;

            for(double adjustment = -TRACKING_SEARCH_RANGE; adjustment <= TRACKING_SEARCH_RANGE;
                adjustment += TIMING_SEARCH_STEP)
            {
                float score = correlate(detector, position + adjustment);

                //Require the offset measurement to be consistent with the current estimate
                if(score > bestScore && Math.abs(wrap(detector.getOffset() - mOffset)) < Math.PI / 4)
                {
                    bestScore = score;
                    bestAdjustment = adjustment;
                    bestDetector = detector;
                }
            }
        }

        mSlotsSinceLastBurst++;
        mSlotsSinceLastRecorded++;
        boolean valid = false;
        //Base stations transmit in every slot, so decode every slot and rely on the block codes.  In DMO, only decode
        //slots that contain a training sequence.
        if(bestScore >= TRACKING_THRESHOLD || mMode == TetraMode.TMO)
        {
            if(bestScore >= TRACKING_THRESHOLD)
            {
                mBurstStart += TIMING_GAIN * bestAdjustment;
                int symbol = bestDetector == mSyncDetector ? SYNC_TRAINING_SYMBOL : mMode.getNormalTrainingSymbol();
                correlate(bestDetector, mBurstStart + symbol * mSamplesPerSymbol);
                mOffset += OFFSET_TRAINING_GAIN * wrap(bestDetector.getOffset() - mOffset);
            }

            valid = demodulate(mBurstStart, bestDetector.getSequence(), bestScore);
        }

        if(valid)
        {
            mFailedBursts = 0;

            if(++mGoodBursts >= PLL_REPORT_BURSTS)
            {
                mGoodBursts = 0;

                if(mFeedbackDecoder != null)
                {
                    //The PLL error is the correction to apply, ie the negative of the measured carrier offset
                    mFeedbackDecoder.processPLLError((float)(-mOffset / mSamplesPerSymbol));
                }
            }
        }
        else if(++mFailedBursts > (mMode == TetraMode.TMO ? MAX_FAILED_BURSTS_TMO : MAX_FAILED_BURSTS_DMO))
        {
            mSynchronized = false;
            mScanPosition = Math.ceil(mBurstStart + SYNC_TRAINING_SYMBOL * mSamplesPerSymbol);
            mOffset = 0;
            mBurstListener.syncLost(mFailedBursts * mMode.getBurstBitLength());
            mFailedBursts = 0;
            return true;
        }

        mBurstStart += SLOT_SYMBOLS * mSamplesPerSymbol;
        return true;
    }

    /**
     * Correlates the detector's training sequence with the first symbol at the sample position
     */
    private float correlate(TetraSoftSyncDetector detector, double position)
    {
        int length = detector.getSequence().length();

        for(int k = 0; k < length; k++)
        {
            double sample = position + k * mSamplesPerSymbol;
            double delayed = sample - mSamplesPerSymbol;
            float currentI = interpolate(mI, sample);
            float currentQ = interpolate(mQ, sample);
            float previousI = interpolate(mI, delayed);
            float previousQ = interpolate(mQ, delayed);
            float dI = currentI * previousI + currentQ * previousQ;
            float dQ = currentQ * previousI - currentI * previousQ;
            float magnitude = (float)Math.sqrt(dI * dI + dQ * dQ);
            mCorrelationI[k] = magnitude > 0 ? dI / magnitude : 0;
            mCorrelationQ[k] = magnitude > 0 ? dQ / magnitude : 0;
        }

        return detector.correlate(mCorrelationI, mCorrelationQ);
    }

    /**
     * Demodulates the burst that starts at the sample position and delivers it to the burst listener
     * @return true if the listener successfully decoded the burst
     */
    private boolean demodulate(double burstStart, TetraTrainingSequence type, float score)
    {
        int symbols = mMode.getBurstBitLength() / 2;
        float[] dI = new float[symbols];
        float[] dQ = new float[symbols];
        float previousI, previousQ, currentI, currentQ;
        double magnitudeSum = 0;
        float cos = (float)Math.cos(mOffset);
        float sin = (float)Math.sin(mOffset);
        double fourthI = 0;
        double fourthQ = 0;

        for(int k = 0; k < symbols; k++)
        {
            double sample = burstStart + k * mSamplesPerSymbol;
            currentI = interpolate(mI, sample);
            currentQ = interpolate(mQ, sample);
            previousI = interpolate(mI, sample - mSamplesPerSymbol);
            previousQ = interpolate(mQ, sample - mSamplesPerSymbol);
            float i = currentI * previousI + currentQ * previousQ;
            float q = currentQ * previousI - currentI * previousQ;
            //Remove the carrier offset
            dI[k] = i * cos + q * sin;
            dQ[k] = q * cos - i * sin;
            double magnitude = Math.sqrt(i * i + q * q);
            magnitudeSum += magnitude;

            if(magnitude > 0)
            {
                double unitI = dI[k] / magnitude;
                double unitQ = dQ[k] / magnitude;
                double squareI = unitI * unitI - unitQ * unitQ;
                double squareQ = 2 * unitI * unitQ;
                fourthI += squareI * squareI - squareQ * squareQ;
                fourthQ += 2 * squareI * squareQ;
            }
        }

        //The fourth power of every ideal symbol is -1, so the residual angle is 4x the residual carrier offset
        float residual = 0;

        if(Math.sqrt(fourthI * fourthI + fourthQ * fourthQ) > symbols * 0.15)
        {
            residual = (float)(Math.atan2(-fourthQ, -fourthI) / 4.0);
        }

        double mean = magnitudeSum / symbols;
        float[] softBits = softDecisions(burstStart, symbols, mOffset + residual, mean > 0 ? 1.0 / mean : 0);

        TetraBurst burst = new TetraBurst(type, softBits, score, Math.max(1, mSlotsSinceLastBurst), mTimestamp);
        boolean valid = mBurstListener.receive(burst);

        if(valid)
        {
            mSlotsSinceLastBurst = 0;
            mOffset = wrap(mOffset + OFFSET_SYMBOL_GAIN * residual);
        }

        //The recorded bit stream contains every burst received while synchronized, to retain the timeslot timing
        if(valid || mSynchronized)
        {
            recordGap();
            broadcast(softBits);
        }

        return valid;
    }

    /**
     * Produces the soft bit decisions using decision feedback differential detection: rather than differentially
     * demodulating each symbol against only the (noisy) previous symbol, the phase reference is a combination of the
     * previous symbol and the earlier reference advanced by the decided phase transition and the carrier offset.  This
     * recovers part of the sensitivity difference between differential and coherent detection.
     * @param burstStart sample position of the first symbol
     * @param symbols count
     * @param offset carrier offset in radians per symbol
     * @param scale to normalize the soft values to approximately unit magnitude
     * @return two soft bits per symbol, where positive represents a one, weighted by the symbol amplitudes
     */
    /**
     * Fills the modulation analysis traces for the symbol across the symbol period that ends at the symbol instant:
     * the complex samples, and the deviation as the phase change over a symbol period (the same integrate and dump
     * measurement as the P25 differential demodulators), including the carrier offset.
     * @param symbol index in the burst
     * @param sample position of the symbol instant
     */
    private void trace(int symbol, double sample)
    {
        double hertz = SYMBOL_RATE / (2.0 * Math.PI);

        for(int x = 0; x <= ISymbolSampleListener.TRACE_POINTS; x++)
        {
            double point = sample - mSamplesPerSymbol + mSamplesPerSymbol * x / ISymbolSampleListener.TRACE_POINTS;
            float i = interpolateTrace(mI, point);
            float q = interpolateTrace(mQ, point);
            float previousI = interpolateTrace(mI, point - mSamplesPerSymbol);
            float previousQ = interpolateTrace(mQ, point - mSamplesPerSymbol);
            mTraceI[symbol][x] = i;
            mTraceQ[symbol][x] = q;
            mTraceMagnitude[symbol][x] = (float)Math.sqrt(i * i + q * q);
            mTraceDeviation[symbol][x] = (float)(Math.atan2(q * previousI - i * previousQ, i * previousI + q * previousQ) *
                    hertz);
        }
    }

    /**
     * Interpolates the samples at the position for the modulation analysis traces.
     * @return interpolated value, or NaN when the position is outside of the buffer.
     */
    private float interpolateTrace(float[] samples, double position)
    {
        if(position < 1 || position >= mCount - 2)
        {
            return Float.NaN;
        }

        return interpolate(samples, position);
    }

    private float[] softDecisions(double burstStart, int symbols, double offset, double scale)
    {
        float[] softBits = new float[symbols * 2];
        boolean samples = mFeedbackDecoder != null && mFeedbackDecoder.hasSymbolSampleListener();
        int traceLength = ISymbolSampleListener.TRACE_POINTS + 1;
        mTraceDeviation = samples ? new float[symbols][traceLength] : null;
        mTraceI = samples ? new float[symbols][traceLength] : null;
        mTraceQ = samples ? new float[symbols][traceLength] : null;
        mTraceMagnitude = samples ? new float[symbols][traceLength] : null;
        mSymbolBurstStart = burstStart;
        double cos = Math.cos(offset);
        double sin = Math.sin(offset);
        double referenceI = interpolate(mI, burstStart - mSamplesPerSymbol);
        double referenceQ = interpolate(mQ, burstStart - mSamplesPerSymbol);

        for(int k = 0; k < symbols; k++)
        {
            double sample = burstStart + k * mSamplesPerSymbol;
            double currentI = interpolate(mI, sample);
            double currentQ = interpolate(mQ, sample);

            if(samples)
            {
                trace(k, sample);
            }

            //Advance the reference by one symbol period of the carrier offset
            double rotatedI = referenceI * cos - referenceQ * sin;
            double rotatedQ = referenceQ * cos + referenceI * sin;
            double i = currentI * rotatedI + currentQ * rotatedQ;
            double q = currentQ * rotatedI - currentI * rotatedQ;
            //First bit is one for negative phase changes, second bit is one for changes greater than PI/2
            softBits[2 * k] = (float)(-q * scale);
            softBits[2 * k + 1] = (float)(-i * scale);
            double decision = TetraTrainingSequence.phase(q < 0, i < 0);
            double decisionCos = Math.cos(decision);
            double decisionSin = Math.sin(decision);
            referenceI = (currentI + DECISION_FEEDBACK * (rotatedI * decisionCos - rotatedQ * decisionSin)) /
                (1.0 + DECISION_FEEDBACK);
            referenceQ = (currentQ + DECISION_FEEDBACK * (rotatedQ * decisionCos + rotatedI * decisionSin)) /
                (1.0 + DECISION_FEEDBACK);
        }

        return softBits;
    }

    /**
     * DMO transmitters don't use every timeslot, so the recorded bit stream has filler symbols for the timeslots
     * without a burst since the last recorded burst (up to one multiframe), so that playback can recover the timeslot
     * of each burst from its position in the stream.  The filler (all +1 symbols) doesn't match a training sequence.
     */
    private void recordGap()
    {
        int slots = Math.min(mSlotsSinceLastRecorded - 1, MAX_RECORDED_GAP_SLOTS);

        for(int x = 0; x < slots * SLOT_SYMBOLS; x++)
        {
            mDibitAssembler.receive(Dibit.D00_PLUS_1);
        }

        mSlotsSinceLastRecorded = 0;
    }

    /**
     * Broadcasts the soft symbols (radians) for display and the dibit stream for recording
     */
    private void broadcast(float[] softBits)
    {
        if(mFeedbackDecoder != null && mTraceI != null)
        {
            //Continuous downlink bursts follow each other, but bursts can be missing: tell the constellation display
            //how many symbol periods are missing since the last symbol broadcast
            double position = mSymbolBurstStart + mSamplesRemoved;

            if(Double.isNaN(mLastSymbolPosition))
            {
                mFeedbackDecoder.broadcastSymbolGap(Float.NaN);
            }
            else
            {
                long missing = Math.round((position - mLastSymbolPosition) / mSamplesPerSymbol) - 1;

                if(missing != 0)
                {
                    mFeedbackDecoder.broadcastSymbolGap(missing > 0 ? missing : Float.NaN);
                }
            }

            mLastSymbolPosition = position + (mTraceI.length - 1) * mSamplesPerSymbol;
        }

        for(int k = 0; k < softBits.length; k += 2)
        {
            float q = -softBits[k];
            float i = -softBits[k + 1];

            if(mFeedbackDecoder != null)
            {
                int symbol = k / 2;
                float phase = (float)Math.atan2(q, i);
                mFeedbackDecoder.broadcast(phase);

                if(mTraceI != null && symbol < mTraceI.length)
                {
                    mFeedbackDecoder.broadcastSymbolSample(SYMBOL_MODULATION, phase, mTraceDeviation[symbol],
                            mTraceMagnitude[symbol], mTraceI[symbol], mTraceQ[symbol]);
                }
            }

            mDibitAssembler.receive(q >= 0 ? (i >= 0 ? Dibit.D00_PLUS_1 : Dibit.D01_PLUS_3) :
                (i >= 0 ? Dibit.D10_MINUS_1 : Dibit.D11_MINUS_3));
        }
    }

    private static float wrap(float angle)
    {
        return (float)(angle - 2.0 * Math.PI * Math.round(angle / (2.0 * Math.PI)));
    }

    /**
     * Four point (cubic Lagrange) interpolation
     * @param samples to interpolate
     * @param position fractional sample index, with at least one sample before and two samples after
     */
    private static float interpolate(float[] samples, double position)
    {
        int index = (int)position;
        float mu = (float)(position - index);
        float previous = samples[index - 1];
        float current = samples[index];
        float next = samples[index + 1];
        float last = samples[index + 2];
        float a = mu + 1;
        float b = mu - 1;
        float c = mu - 2;
        return -previous * mu * b * c / 6 + current * a * b * c / 2 - next * a * mu * c / 2 + last * a * mu * b / 6;
    }

    /**
     * Releases buffers
     */
    public void dispose()
    {
        Arrays.fill(mI, 0);
        Arrays.fill(mQ, 0);
        mCount = 0;
    }
}
