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
package io.github.dsheirer.dsp.afsk;

import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.List;

/**
 * Soft decision AFSK 1200 baud decoder for 1200 Hz (mark) and 1800 Hz (space) tone signalling (FFSK, MPT-1327) in
 * FM demodulated audio.
 *
 * FFSK at 1200 baud is MSK on a 1500 Hz audio carrier: mark is -300 Hz and space is +300 Hz from the carrier, and the
 * phase changes by -/+ 90 degrees over each symbol.  The 8 kHz audio is mixed to baseband at 1500 Hz and low pass
 * filtered, and the soft value of each sample is the sine of the phase change over the previous symbol period
 * (differential detection): -1 .. 1, positive for mark.  With 6.67 samples per symbol, the symbol period delay, the
 * symbol decisions and the sync correlation use fractional sample positions, by linear interpolation.
 *
 Symbol timing is tracked with a Gardner timing error detector, and is re-anchored at each strong correlation peak
 * against a sync pattern, so that timing error doesn't accumulate between syncs into a bit slip.  The decision
 * threshold is measured from the known bits of each strong sync.  The differential soft values drive the timing and
 * the sync detection.
 *
 * Bit decisions use coherent detection, which removes the intersymbol interference of the differential detection
 * (its soft values form two bands per polarity) and tolerates more noise.  MSK is two interleaved BPSK streams with
 * half-sine pulses two symbols long: at the symbol boundaries the baseband phase is a multiple of 90 degrees from the
 * carrier phase, on the real and the imaginary axis at alternate boundaries.  At each boundary:
 * - Matched filter: the mixed samples, with a null at the -3000 Hz mixing image, weighted by a half-sine two symbols
 *   long centered on the boundary.
 * - Carrier phase: a slow second order loop on the 4th power of the matched filter output, which removes the
 *   modulation (multiples of 90 degrees).  It is unambiguous only to 90 degrees, which the axis parity absorbs.
 * - Axis parity: whether the real axis falls on even or odd boundaries, from the average energy difference of the
 *   axes at alternate boundaries.
 * - The matched filter output projected onto the boundary's axis, which discards the noise on the other axis.
 * Each bit is the phase change between consecutive boundaries: mark rotates -90 degrees, so from the real to the
 * imaginary axis the projected values differ in sign, and from the imaginary to the real axis they agree.  The soft
 * value is the smaller of the two projected magnitudes, normalized by the average, with the sign of the decision.
 * Coherent bits are one symbol later than the differential decisions, since the matched filter for a boundary spans
 * the following symbol.
 *
 * Fast carrier phase lock: at each strong sync, the carrier phase is measured from the known sync bits and replaces
 * the loop's phase when the sync is a new acquisition or the two differ by more than 0.3 radians, so that the loop's
 * slow settling, or a phase slip, costs at most the bits up to the next sync.
 *
 * Output: a hard bit and a soft value for each symbol.
 *
 * Carrier offset: a carrier offset is a DC offset in the FM demodulated audio, which the differential detection
 * ignores.  At each strong sync that follows the previous one by the configured sync period (continuous lock), the
 * mean of the audio over that period is reported to the optional carrier offset listener.  The tones average out over
 * the period, apart from a residual of under 1% of the tone amplitude.
 */
public class AFSK1200SoftDecoder implements Listener<float[]>
{
    public static final double SAMPLE_RATE = 8000.0;
    public static final double SAMPLES_PER_SYMBOL = SAMPLE_RATE / 1200.0;
    private static final double HALF_SYMBOL = SAMPLES_PER_SYMBOL / 2.0;
    /* One symbol period delay: whole samples and the fraction of one more sample */
    private static final int SYMBOL_DELAY_WHOLE = (int)Math.floor(SAMPLES_PER_SYMBOL);
    private static final float SYMBOL_DELAY_FRACTION = (float)(SAMPLES_PER_SYMBOL - SYMBOL_DELAY_WHOLE);
    private static final double CARRIER = 1500.0;
    private static final int CARRIER_TABLE_LENGTH = 16; //1500 Hz is periodic in 16 samples at 8 kHz
    private static final int FILTER_LENGTH = 13;
    private static final int HISTORY_LENGTH = 512;
    private static final int HISTORY_MASK = HISTORY_LENGTH - 1;
    private static final int AUDIO_HISTORY_LENGTH = 2048;
    private static final int AUDIO_HISTORY_MASK = AUDIO_HISTORY_LENGTH - 1;
    private static final float TIMING_GAIN = 0.2f;
    private static final float AMPLITUDE_GAIN = 0.02f;
    private static final float THRESHOLD_GAIN = 0.3f;
    private static final float MAX_THRESHOLD = 0.5f;
    /* Minimum normalized correlation (weighted sign agreement) of a sync to re-anchor the timing */
    private static final float SYNC_THRESHOLD = 0.9f;
    /* Group delay of the low pass filter, in samples */
    private static final int FILTER_DELAY = (FILTER_LENGTH - 1) / 2;
    /* Image null filter coefficient, exp(-j * 0.75 * PI): the -3000 Hz image advances -0.75 * PI per sample */
    private static final float IMAGE_COS = (float)Math.cos(-0.75 * Math.PI);
    private static final float IMAGE_SIN = (float)Math.sin(-0.75 * Math.PI);
    /* Group delay of the image null filter, in samples */
    private static final double IMAGE_NULL_DELAY = 0.5;
    /* Half-sine matched filter phase advance per sample: PI over the two symbol pulse length */
    private static final double MATCHED_STEP = Math.PI / (2.0 * SAMPLES_PER_SYMBOL);
    private static final float STEP_COS = (float)Math.cos(MATCHED_STEP);
    private static final float STEP_SIN = (float)Math.sin(MATCHED_STEP);
    /* Carrier phase loop gains, per boundary.  The 4th power phase error includes the off-axis component of the
       matched filter output where the phase turns (up to 32 degrees), so the loop must be slow. */
    private static final double CARRIER_PHASE_GAIN = 0.01;
    private static final double CARRIER_RATE_GAIN = 0.00003;
    private static final double CARRIER_RATE_MAXIMUM = 0.3;
    private static final float PARITY_GAIN = 0.05f;
    /* Off-axis component of the matched filter output where the phase turns: 2 / PI of the on-axis component */
    private static final float TURN_LEAK = (float)(2.0 / Math.PI);
    /* Axis parity value that the fast carrier phase lock sets: about the settled magnitude */
    private static final float RELOCK_PARITY = 0.6f;
    /* Symbols without a strong sync after which the next strong sync is a new acquisition */
    private static final double RELOCK_GAP = 600 * SAMPLES_PER_SYMBOL;
    /* Difference between the measured and the tracked carrier phase, in radians, that also relocks the phase */
    private static final double RELOCK_THRESHOLD = 0.3;

    /**
     * Receives decoded bits with their soft values.
     */
    public interface ISoftBitListener
    {
        /**
         * @param bit hard decision, true for mark (1200 Hz), inverted for inverted output
         * @param soft signed soft value, positive for a true bit.  Its magnitude is the reliability.
         */
        void process(boolean bit, float soft);
    }

    private final float[] mCarrierI = new float[CARRIER_TABLE_LENGTH];
    private final float[] mCarrierQ = new float[CARRIER_TABLE_LENGTH];
    private final float[] mFilterTaps = new float[FILTER_LENGTH];
    private final float[] mFilterI = new float[FILTER_LENGTH];
    private final float[] mFilterQ = new float[FILTER_LENGTH];
    private final float[] mBasebandI = new float[HISTORY_LENGTH];
    private final float[] mBasebandQ = new float[HISTORY_LENGTH];
    private final float[] mSoft = new float[HISTORY_LENGTH];
    private final float[] mMixedI = new float[HISTORY_LENGTH];
    private final float[] mMixedQ = new float[HISTORY_LENGTH];
    private double mCarrierPhase;
    private double mCarrierPhaseRate;
    private float mParity;
    private float mCoherentAmplitude;
    private float mPreviousAxisValue;
    private boolean mPreviousAxisReal;
    private boolean mEvenBoundary;
    private boolean mCoherentStarted;
    private float mMatchedI;
    private float mMatchedQ;
    private final List<SyncPattern> mSyncPatterns = new ArrayList<>();
    private final boolean mInverted;
    private ISoftBitListener mListener;
    private ICarrierOffsetListener mCarrierOffsetListener;
    private final float[] mAudio = new float[AUDIO_HISTORY_LENGTH];
    private double mAudioSum;
    private int mOffsetWindow;
    private double mSyncPeriod;
    private double mLastAnchorPeak = Double.NaN;
    private long mSampleCount;
    private double mNextDecision;
    private float mThreshold;
    private float mAmplitude;
    private float mPreviousDecision;
    private float mCorrelation1;
    private float mCorrelation2;
    private float mNormalized1;
    private SyncPattern mPattern1;
    private long mLastAnchor;

    /**
     * Constructs an instance
     * @param inverted to invert the output bits (and soft values)
     */
    public AFSK1200SoftDecoder(boolean inverted)
    {
        mInverted = inverted;

        for(int x = 0; x < CARRIER_TABLE_LENGTH; x++)
        {
            double angle = 2.0 * Math.PI * CARRIER * x / SAMPLE_RATE;
            mCarrierI[x] = (float)Math.cos(angle);
            mCarrierQ[x] = (float)-Math.sin(angle);
        }

        //Hann window low pass: passes the -/+ 300 Hz MSK signal and rejects the 3000 Hz mixing image
        float sum = 0;

        for(int x = 0; x < FILTER_LENGTH; x++)
        {
            mFilterTaps[x] = (float)(0.5 - 0.5 * Math.cos(2.0 * Math.PI * (x + 1) / (FILTER_LENGTH + 1)));
            sum += mFilterTaps[x];
        }

        for(int x = 0; x < FILTER_LENGTH; x++)
        {
            mFilterTaps[x] /= sum;
        }

        reset();
    }

    /**
     * Adds a sync pattern, in output bit polarity, for timing re-anchoring and threshold measurement.
     */
    public void addSyncPattern(boolean[] pattern)
    {
        mSyncPatterns.add(new SyncPattern(pattern, mInverted));
    }

    /**
     * Receives the carrier offset measured at a sync.
     */
    public interface ICarrierOffsetListener
    {
        /**
         * @param audioMean mean of the demodulated audio over the sync period: the carrier offset in the units of the
         * audio (radians per sample at the FM demodulator's sample rate)
         */
        void carrierOffset(float audioMean);
    }

    /**
     * Sets the listener for carrier offset measurements, made at strong syncs that are one sync period apart.
     * @param listener to receive measurements
     * @param syncPeriodSymbols symbols from one sync to the next while the signal is continuous, which is also the
     * measurement period.  At most 300 symbols.
     */
    public void setCarrierOffsetListener(ICarrierOffsetListener listener, int syncPeriodSymbols)
    {
        mCarrierOffsetListener = listener;
        mSyncPeriod = syncPeriodSymbols * SAMPLES_PER_SYMBOL;
        mOffsetWindow = Math.min((int)Math.round(mSyncPeriod), AUDIO_HISTORY_LENGTH - 1);
    }

    /**
     * Tracked carrier phase of the coherent detection, in radians, for tests.
     */
    double getCarrierPhase()
    {
        return mCarrierPhase;
    }

    /**
     * Sets the listener for decoded bits.
     */
    public void setListener(ISoftBitListener listener)
    {
        mListener = listener;
    }

    /**
     * Resets timing, threshold and history.
     */
    public void reset()
    {
        mSampleCount = 0;
        mNextDecision = SAMPLES_PER_SYMBOL;
        mThreshold = 0.0f;
        mAmplitude = 0.3f;
        mPreviousDecision = 0.0f;
        mCorrelation1 = 0.0f;
        mCorrelation2 = 0.0f;
        mNormalized1 = 0.0f;
        mPattern1 = null;
        mLastAnchor = -100;
        java.util.Arrays.fill(mFilterI, 0.0f);
        java.util.Arrays.fill(mFilterQ, 0.0f);
        java.util.Arrays.fill(mBasebandI, 0.0f);
        java.util.Arrays.fill(mBasebandQ, 0.0f);
        java.util.Arrays.fill(mSoft, 0.0f);
        java.util.Arrays.fill(mAudio, 0.0f);
        mAudioSum = 0;
        mLastAnchorPeak = Double.NaN;
        java.util.Arrays.fill(mMixedI, 0.0f);
        java.util.Arrays.fill(mMixedQ, 0.0f);
        mCarrierPhase = 0;
        mCarrierPhaseRate = 0;
        mParity = 0;
        mCoherentAmplitude = 0.1f;
        mPreviousAxisValue = 0;
        mPreviousAxisReal = true;
        mEvenBoundary = false;
        mCoherentStarted = false;
    }

    /**
     * Receives 8 kHz FM demodulated audio.
     */
    @Override
    public void receive(float[] samples)
    {
        for(float sample : samples)
        {
            process(sample);
        }
    }

    private void process(float sample)
    {
        //Running sum of the audio over the carrier offset measurement window
        if(mOffsetWindow > 0)
        {
            int audioIndex = (int)(mSampleCount & AUDIO_HISTORY_MASK);
            mAudio[audioIndex] = sample;
            mAudioSum += sample - mAudio[(int)((mSampleCount - mOffsetWindow) & AUDIO_HISTORY_MASK)];

            //Recompute periodically to remove accumulated rounding error
            if((mSampleCount & 0xFFFF) == 0)
            {
                double sum = 0;

                for(int x = 0; x < mOffsetWindow; x++)
                {
                    sum += mAudio[(int)((mSampleCount - x) & AUDIO_HISTORY_MASK)];
                }

                mAudioSum = sum;
            }
        }

        //Mix to baseband at the 1500 Hz carrier and low pass filter
        int carrier = (int)(mSampleCount & (CARRIER_TABLE_LENGTH - 1));
        int filterIndex = (int)(mSampleCount % FILTER_LENGTH);
        mFilterI[filterIndex] = sample * mCarrierI[carrier];
        mFilterQ[filterIndex] = sample * mCarrierQ[carrier];
        float i = 0, q = 0;

        for(int tap = 0; tap < FILTER_LENGTH; tap++)
        {
            int index = filterIndex - tap;

            if(index < 0)
            {
                index += FILTER_LENGTH;
            }

            i += mFilterTaps[tap] * mFilterI[index];
            q += mFilterTaps[tap] * mFilterQ[index];
        }

        int now = (int)(mSampleCount & HISTORY_MASK);
        //Mixed samples for the coherent matched filter, with a null at the -3000 Hz mixing image:
        //x[n] - exp(-j * 0.75 * PI) * x[n - 1]
        int previous = filterIndex == 0 ? FILTER_LENGTH - 1 : filterIndex - 1;
        float xi = mFilterI[previous];
        float xq = mFilterQ[previous];
        mMixedI[now] = mFilterI[filterIndex] - (IMAGE_COS * xi - IMAGE_SIN * xq);
        mMixedQ[now] = mFilterQ[filterIndex] - (IMAGE_COS * xq + IMAGE_SIN * xi);
        mBasebandI[now] = i;
        mBasebandQ[now] = q;

        //Baseband one symbol period earlier, at a fractional position (a constant delay)
        int a = (int)((mSampleCount - SYMBOL_DELAY_WHOLE - 1) & HISTORY_MASK);
        int b = (int)((mSampleCount - SYMBOL_DELAY_WHOLE) & HISTORY_MASK);
        float pi = mBasebandI[b] + SYMBOL_DELAY_FRACTION * (mBasebandI[a] - mBasebandI[b]);
        float pq = mBasebandQ[b] + SYMBOL_DELAY_FRACTION * (mBasebandQ[a] - mBasebandQ[b]);

        //Differential detection: y[n] * conj(y[n - symbol]).  Mark (-300 Hz) rotates -90 degrees per symbol.
        float re = i * pi + q * pq;
        float im = q * pi - i * pq;
        float magnitude = (float)Math.sqrt(re * re + im * im);
        float value = magnitude > 1e-12f ? -im / magnitude : 0.0f;

        mSoft[now] = value;

        //Symbol decision at a fractional sample position, within the last sample interval
        mNextDecision -= 1.0;

        if(mNextDecision <= 0.0)
        {
            double position = mSampleCount + mNextDecision;
            float current = interpolate(position) - mThreshold;
            float middle = interpolate(position - HALF_SYMBOL) - mThreshold;

            //Gardner timing error, normalized by the average soft amplitude: negative when sampling late
            float error = middle * (mPreviousDecision - current) / Math.max(mAmplitude * mAmplitude, 1e-3f);
            error = Math.clamp(error, -1.0f, 1.0f);
            mNextDecision += SAMPLES_PER_SYMBOL + TIMING_GAIN * error;
            mAmplitude += AMPLITUDE_GAIN * (Math.abs(current) - mAmplitude);
            mPreviousDecision = current;

            coherent(position);
        }

        detectSync();
        mSampleCount++;
    }

    /**
     * Boundary position in the mixed samples at the start of the symbol whose differential decision is at the
     * position: the differential decision is at the end of its symbol in the low pass filtered samples.
     * @param position of a differential decision, in samples
     * @return position of the boundary at the start of the decided symbol, in samples
     */
    private static double boundaryCenter(double position)
    {
        return position - SAMPLES_PER_SYMBOL - FILTER_DELAY + IMAGE_NULL_DELAY;
    }

    /**
     * Half-sine matched filter, two symbols long, centered on a boundary, over the mixed samples.  The weights
     * cos(STEP * (n - center)) are generated by rotation.  Sets mMatchedI and mMatchedQ.
     * @param center of the boundary, in samples: its filter must end at or before the current sample
     */
    private void matchedFilter(double center)
    {
        int first = (int)Math.ceil(center - SAMPLES_PER_SYMBOL);
        int last = (int)Math.floor(center + SAMPLES_PER_SYMBOL);
        double angle = MATCHED_STEP * (first - center);
        float weightCos = (float)Math.cos(angle);
        float weightSin = (float)Math.sin(angle);
        float mi = 0, mq = 0;

        for(int n = first; n <= last; n++)
        {
            int index = n & HISTORY_MASK;
            mi += weightCos * mMixedI[index];
            mq += weightCos * mMixedQ[index];
            float nextCos = weightCos * STEP_COS - weightSin * STEP_SIN;
            weightSin = weightSin * STEP_COS + weightCos * STEP_SIN;
            weightCos = nextCos;
        }

        mMatchedI = mi;
        mMatchedQ = mq;
    }

    /**
     * Coherent detection at the symbol boundary that precedes the decision position by one symbol: the start of the
     * symbol that the differential decision measured.  Sends the bit between the previous boundary and this one.
     * @param position of the differential decision, in samples
     */
    private void coherent(double position)
    {
        matchedFilter(boundaryCenter(position));
        float mi = mMatchedI;
        float mq = mMatchedQ;

        //Remove the carrier phase
        float cos = (float)Math.cos(mCarrierPhase);
        float sin = (float)Math.sin(mCarrierPhase);
        float di = mi * cos + mq * sin;
        float dq = mq * cos - mi * sin;

        //Carrier phase error from the 4th power, which removes the multiples of 90 degrees
        float d2i = di * di - dq * dq;
        float d2q = 2 * di * dq;
        double error = Math.atan2(2 * d2i * d2q, d2i * d2i - d2q * d2q) / 4.0;
        mCarrierPhaseRate = Math.clamp(mCarrierPhaseRate + CARRIER_RATE_GAIN * error, -CARRIER_RATE_MAXIMUM,
            CARRIER_RATE_MAXIMUM);
        mCarrierPhase += CARRIER_PHASE_GAIN * error + mCarrierPhaseRate;

        if(mCarrierPhase > Math.PI)
        {
            mCarrierPhase -= 2 * Math.PI;
        }
        else if(mCarrierPhase < -Math.PI)
        {
            mCarrierPhase += 2 * Math.PI;
        }

        //Axis parity: positive when the real axis falls on the even boundaries
        mEvenBoundary = !mEvenBoundary;
        float sign = mEvenBoundary ? 1.0f : -1.0f;
        float energy = Math.max(di * di + dq * dq, 1e-20f);
        mParity += PARITY_GAIN * (sign * (di * di - dq * dq) / energy - mParity);
        boolean real = mParity * sign >= 0;

        //Projection onto the boundary's axis
        float value = real ? di : dq;
        mCoherentAmplitude += AMPLITUDE_GAIN * (Math.abs(value) - mCoherentAmplitude);

        if(mCoherentStarted && mListener != null)
        {
            //Mark rotates -90 degrees: from the real to the imaginary axis the values differ in sign, and from the
            //imaginary to the real axis they agree
            float agreement = Math.signum(value * mPreviousAxisValue) *
                Math.min(Math.abs(value), Math.abs(mPreviousAxisValue)) / Math.max(mCoherentAmplitude, 1e-9f);
            float soft = mPreviousAxisReal ? -agreement : agreement;

            if(mInverted)
            {
                soft = -soft;
            }

            mListener.process(soft > 0, soft);
        }

        mCoherentStarted = true;
        mPreviousAxisValue = value;
        mPreviousAxisReal = real;
    }

    /**
     * Correlates the sync patterns against the soft history, ending at the current sample, and re-anchors the timing
     * and the threshold at a strong correlation peak (detected one sample after the peak).
     */
    private void detectSync()
    {
        float best = Float.NEGATIVE_INFINITY;
        float bestNormalized = 0;
        SyncPattern bestPattern = null;

        for(SyncPattern pattern : mSyncPatterns)
        {
            float correlation = 0;
            float magnitude = 0;

            for(int k = 0; k < pattern.mValues.length; k++)
            {
                //Soft value at the constant fractional delay of the bit: interpolated toward the older sample
                float b = mSoft[(int)((mSampleCount - pattern.mDelayWhole[k]) & HISTORY_MASK)];
                float a = mSoft[(int)((mSampleCount - pattern.mDelayWhole[k] - 1) & HISTORY_MASK)];
                float value = b + pattern.mDelayFraction[k] * (a - b) - mThreshold;
                correlation += pattern.mValues[k] * value;
                magnitude += Math.abs(value);
            }

            if(correlation > best)
            {
                best = correlation;
                bestNormalized = magnitude > 0 ? correlation / magnitude : 0;
                bestPattern = pattern;
            }
        }

        if(bestPattern == null)
        {
            return;
        }

        //Peak at the previous sample
        if(mPattern1 != null && mNormalized1 >= SYNC_THRESHOLD && mCorrelation1 >= mCorrelation2 &&
            mCorrelation1 > best && mSampleCount - 1 - mLastAnchor > 2 * SAMPLES_PER_SYMBOL)
        {
            float denominator = mCorrelation2 - 2 * mCorrelation1 + best;
            double offset = denominator < 0 ? Math.clamp(0.5 * (mCorrelation2 - best) / denominator, -0.5, 0.5) : 0.0;
            double peak = mSampleCount - 1 + offset;
            anchor(peak, mPattern1);

            relockCarrier(peak, mPattern1, mSampleCount - 1 - mLastAnchor > RELOCK_GAP);

            mLastAnchor = mSampleCount - 1;

            //Carrier offset: measured when this sync follows the previous sync by one sync period, so that the window
            //holds a continuous signal
            if(mCarrierOffsetListener != null && !Double.isNaN(mLastAnchorPeak) &&
                Math.abs(peak - mLastAnchorPeak - mSyncPeriod) <= SAMPLES_PER_SYMBOL &&
                mSampleCount >= mOffsetWindow)
            {
                mCarrierOffsetListener.carrierOffset((float)(mAudioSum / mOffsetWindow));
            }

            mLastAnchorPeak = peak;
        }

        mCorrelation2 = mCorrelation1;
        mCorrelation1 = best;
        mNormalized1 = bestNormalized;
        mPattern1 = bestPattern;
    }

    /**
     * Re-anchors the symbol timing to the sync peak position (the decision position of the final sync bit) and
     * updates the decision threshold from the soft values of the sync's mark and space bits.
     */
    /**
     * Fast carrier phase lock at a strong sync, from the known bits of the sync.  The matched filter is applied at
     * each boundary between the sync bits, at the timing anchored on the sync (the boundaries that coherent detection
     * measured before the anchor may be up to half a symbol off when the timing was not yet locked), and correlated
     * with the outputs that the sync bits produce: their phase relative to the carrier phase, with the off-axis
     * component where the phase turns.  This measures the carrier phase without the delay of the slow carrier phase
     * loop.  The axis parity and the previous boundary of the coherent detection are then set from the known axis of
     * each boundary, which alternates from the real axis at the start of the first sync bit.
     *
     * Applied when the sync is a new acquisition, or when the measurement differs from the tracked phase by more than
     * the threshold (the loop is still settling or has slipped); otherwise the loop, which averages more boundaries,
     * remains in control.
     * @param peak position of the sync correlation peak: the decision position of the last sync bit
     * @param syncPattern that was detected
     * @param newAcquisition true when no strong sync preceded this one within the relock gap
     */
    private void relockCarrier(double peak, SyncPattern syncPattern, boolean newAcquisition)
    {
        int length = syncPattern.mValues.length;

        //The earliest boundary's matched filter must still be in the history
        if(length < 3 || mSampleCount < (length + 3) * SAMPLES_PER_SYMBOL ||
            (length + 3) * SAMPLES_PER_SYMBOL + FILTER_LENGTH >= HISTORY_LENGTH)
        {
            return;
        }

        double sumI = 0, sumQ = 0;

        //Boundaries at the start of sync bits 1 .. length - 1, which have known bits on both sides
        for(int k = 1; k < length; k++)
        {
            matchedFilter(boundaryCenter(peak - SAMPLES_PER_SYMBOL * (length - 1 - k)));
            float modelI = syncPattern.mModelI[k - 1];
            float modelQ = syncPattern.mModelQ[k - 1];
            //Multiply by the conjugate of the model
            sumI += mMatchedI * modelI + mMatchedQ * modelQ;
            sumQ += mMatchedQ * modelI - mMatchedI * modelQ;
        }

        if(sumI == 0 && sumQ == 0)
        {
            return;
        }

        double measured = Math.atan2(sumQ, sumI);

        //Compare with the tracked phase modulo 90 degrees: the tracked phase may differ by multiples of 90 degrees,
        //which the axis parity absorbs
        double difference = measured - mCarrierPhase;
        difference -= (Math.PI / 2.0) * Math.round(difference / (Math.PI / 2.0));

        if(!newAcquisition && Math.abs(difference) <= RELOCK_THRESHOLD)
        {
            return;
        }

        mCarrierPhase = measured;

        if(newAcquisition)
        {
            mCarrierPhaseRate = 0;
        }

        //Sync bit index of the next decision, whose boundary is the next one that coherent detection measures.  The
        //boundary at the start of bit k is on the real axis for even k.
        double next = mSampleCount + mNextDecision;
        int nextBit = length - 1 + (int)Math.round((next - peak) / SAMPLES_PER_SYMBOL);
        boolean nextReal = (nextBit & 1) == 0;

        //The next boundary toggles the boundary counter first
        mParity = (nextReal == !mEvenBoundary) ? RELOCK_PARITY : -RELOCK_PARITY;

        //Previous boundary of the coherent detection, at the start of the bit before the next one, re-measured at the
        //anchored timing and the new phase
        double previousCenter = boundaryCenter(peak + SAMPLES_PER_SYMBOL * (nextBit - 1 - (length - 1)));

        if(previousCenter + SAMPLES_PER_SYMBOL <= mSampleCount)
        {
            matchedFilter(previousCenter);
            float cos = (float)Math.cos(mCarrierPhase);
            float sin = (float)Math.sin(mCarrierPhase);
            boolean previousReal = !nextReal;
            mPreviousAxisValue = previousReal ? mMatchedI * cos + mMatchedQ * sin : mMatchedQ * cos - mMatchedI * sin;
            mPreviousAxisReal = previousReal;
            mCoherentStarted = true;
        }
    }

    private void anchor(double peak, SyncPattern syncPattern)
    {
        //The decision positions are spaced one symbol apart: shift the schedule onto the peak, by less than half a
        //symbol, without adding or dropping a symbol
        double next = mSampleCount + mNextDecision;
        double shift = (peak - next) % SAMPLES_PER_SYMBOL;

        if(shift > HALF_SYMBOL)
        {
            shift -= SAMPLES_PER_SYMBOL;
        }
        else if(shift < -HALF_SYMBOL)
        {
            shift += SAMPLES_PER_SYMBOL;
        }

        mNextDecision += shift;

        //Decision threshold: midpoint of the average mark and space values of the sync bits
        float markSum = 0, spaceSum = 0;
        int markCount = 0, spaceCount = 0;

        float[] pattern = syncPattern.mValues;

        for(int k = 0; k < pattern.length; k++)
        {
            float value = interpolate(peak - SAMPLES_PER_SYMBOL * (pattern.length - 1 - k));

            if(pattern[k] > 0)
            {
                markSum += value;
                markCount++;
            }
            else
            {
                spaceSum += value;
                spaceCount++;
            }
        }

        if(markCount > 0 && spaceCount > 0)
        {
            float midpoint = (markSum / markCount + spaceSum / spaceCount) / 2.0f;
            mThreshold += THRESHOLD_GAIN * (midpoint - mThreshold);
            mThreshold = Math.clamp(mThreshold, -MAX_THRESHOLD, MAX_THRESHOLD);
        }
    }

    /**
     * Soft value at a fractional sample position, by linear interpolation between history samples.
     */
    private float interpolate(double position)
    {
        long whole = (long)Math.floor(position);
        float fraction = (float)(position - whole);
        float a = mSoft[(int)(whole & HISTORY_MASK)];
        float b = mSoft[(int)((whole + 1) & HISTORY_MASK)];
        return a + fraction * (b - a);
    }

    /**
     * Sync pattern in demodulator polarity, with the constant fractional delay of each bit's decision position from
     * the final bit.
     */
    private static class SyncPattern
    {
        private final float[] mValues;
        private final int[] mDelayWhole;
        private final float[] mDelayFraction;
        /* Matched filter output at each boundary between the sync bits (the start of bits 1 .. length - 1), relative
           to the carrier phase at the start of bit 0 */
        private final float[] mModelI;
        private final float[] mModelQ;

        SyncPattern(boolean[] pattern, boolean inverted)
        {
            int length = pattern.length;
            mValues = new float[length];
            mDelayWhole = new int[length];
            mDelayFraction = new float[length];

            for(int k = 0; k < length; k++)
            {
                //Demodulator polarity: positive for mark
                mValues[k] = (pattern[k] ^ inverted) ? 1.0f : -1.0f;
                double delay = SAMPLES_PER_SYMBOL * (length - 1 - k);
                mDelayWhole[k] = (int)Math.floor(delay);
                mDelayFraction[k] = (float)(delay - mDelayWhole[k]);
            }

            //Phase at the start of each bit: mark changes the phase by -90 degrees over the bit, space by +90
            int boundaries = Math.max(length - 1, 0);
            mModelI = new float[boundaries];
            mModelQ = new float[boundaries];
            int quadrant = 0;

            for(int k = 1; k <= boundaries; k++)
            {
                int previousStep = mValues[k - 1] > 0 ? -1 : 1;
                int step = mValues[k] > 0 ? -1 : 1;
                quadrant = Math.floorMod(quadrant + previousStep, 4);
                //Unit vector at the boundary phase, quadrant * 90 degrees
                float i = quadrant == 0 ? 1 : quadrant == 2 ? -1 : 0;
                float q = quadrant == 1 ? 1 : quadrant == 3 ? -1 : 0;
                //Where the phase turns, the phase falls away from the boundary phase on both sides of it, by the
                //previous bit's step direction: off-axis component -j * sign(previous step) * TURN_LEAK
                float leak = step != previousStep ? -previousStep * TURN_LEAK : 0.0f;
                //(i + jq) * (1 + j * leak)
                mModelI[k - 1] = i - q * leak;
                mModelQ[k - 1] = q + i * leak;
            }
        }
    }
}
