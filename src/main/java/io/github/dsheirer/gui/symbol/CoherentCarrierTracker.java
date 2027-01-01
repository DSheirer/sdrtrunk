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
package io.github.dsheirer.gui.symbol;

/**
 * Carrier derotation for the I/Q trajectory display.  The decoder provides the complex sample at each of its
 * recovered symbol instants and the symbol it decided.  A spinner (numerically controlled oscillator) that advances
 * once per symbol derotates the samples by the carrier phase:
 *
 * - Carrier rate: a coarse rate from the caller (the display's frequency error measurement), plus the phase change
 * between consecutive samples, less the decided phase change and the rate, through a low pass filter.  The measured
 * residual is modulo PI/2 per symbol, so that decision errors don't disturb it.
 * - Deviation: FM transmitters (C4FM) rarely produce exactly the nominal phase change for each symbol, and the
 * difference accumulates with the data, so the spinner also advances by the measured deviation error times the decided
 * phase change.
 * - Phase lock: a second order phase lock loop, about 1% of the symbol rate (48 Hz at 4800 symbols per second), holds
 * the eight positions still.  It follows carrier phase noise slower than that, and shows faster phase noise.
 *
 * The decoders' own carrier offset estimates aren't used: the differential demodulators remove a coarse offset and
 * the symbol processor's balance removes the rest while following the data, so neither is a steady carrier rate.
 *
 * This is for display only.
 */
public class CoherentCarrierTracker
{
    //Low pass filter gain for the measured carrier rate and deviation
    static final double RATE_GAIN = 1.0 / 1024.0;
    static final double DEVIATION_GAIN = 1.0 / 1024.0;
    static final double MIN_DEVIATION = 0.75;
    static final double MAX_DEVIATION = 1.5;
    //Phase lock loop noise bandwidth as a fraction of the symbol rate, with 0.707 damping
    static final double LOOP_BANDWIDTH = 0.01;
    private static final double LOOP_DAMPING = Math.sqrt(0.5);
    private static final double LOOP_THETA = LOOP_BANDWIDTH / (LOOP_DAMPING + 0.25 / LOOP_DAMPING);
    private static final double LOOP_DENOMINATOR = 1.0 + 2.0 * LOOP_DAMPING * LOOP_THETA + LOOP_THETA * LOOP_THETA;
    static final double LOOP_PHASE_GAIN = 4.0 * LOOP_DAMPING * LOOP_THETA / LOOP_DENOMINATOR;
    static final double LOOP_RATE_GAIN = 4.0 * LOOP_THETA * LOOP_THETA / LOOP_DENOMINATOR;
    private static final double QUARTER_PI = Math.PI / 4.0;
    private static final double HALF_PI = Math.PI / 2.0;
    private static final double TWO_PI = Math.PI * 2.0;
    //Mean square of the four ideal phase changes
    private static final double MEAN_SQUARE_DECISION = 5.0 * Math.PI * Math.PI / 16.0;

    private double mPhase;
    private double mDerotationPhase;
    private double mRate;
    private double mLoopRate;
    private double mDeviation = 1.0;
    private double mPreviousAngle;
    private boolean mHasPrevious = false;
    private double mRateHint;

    /**
     * Resets the tracker, for example when the decoder changes.
     */
    public void reset()
    {
        mPhase = 0.0;
        mDerotationPhase = 0.0;
        mRate = 0.0;
        mLoopRate = 0.0;
        mDeviation = 1.0;
        mHasPrevious = false;
    }

    /**
     * Notification that the next sample doesn't immediately follow the previous sample.
     * @param symbols periods missing between the previous sample and the next, beyond the usual one, or NaN when not
     * known.  When known, the spinner advances by the carrier rate for the missing symbols.
     */
    public void gap(double symbols)
    {
        if(Double.isFinite(symbols) && symbols > 0)
        {
            mPhase = wrap(mPhase + getRate() * symbols);
        }

        mHasPrevious = false;
    }

    /**
     * Processes the next symbol.
     * @param symbol decided by the decoder, the phase change from the previous symbol in radians.
     * @param i inphase sample at the symbol instant
     * @param q quadrature sample at the symbol instant
     * @param rateHint coarse carrier rate in radians per symbol, or 0 when not known.
     * @param derotated receives the derotated inphase and quadrature sample.
     * @return true when the sample is derotated, false when the sample is missing.
     */
    public boolean process(float symbol, float i, float q, double rateHint, float[] derotated)
    {
        mRateHint = Double.isFinite(rateHint) ? rateHint : 0.0;

        if(!Float.isFinite(i) || !Float.isFinite(q))
        {
            mHasPrevious = false;
            return false;
        }

        double angle = Math.atan2(q, i);
        double step = 0.0;

        if(mHasPrevious && Float.isFinite(symbol))
        {
            double decision = decide(symbol);
            //The residual is modulo PI/2: a decision error (a multiple of PI/2) leaves no residual, and a carrier rate
            //that is off by a multiple of PI/2 per symbol displays the same, so the rate acquires from any offset
            double residual = wrapQuarter(angle - mPreviousAngle - mDeviation * decision - getRate());
            mRate += RATE_GAIN * residual;
            mDeviation = Math.clamp(mDeviation + DEVIATION_GAIN * residual * decision / MEAN_SQUARE_DECISION,
                    MIN_DEVIATION, MAX_DEVIATION);

            step = (mDeviation - 1.0) * decision;
        }

        mPhase = wrap(mPhase + getRate() + step);
        mDerotationPhase = mPhase;
        double cos = Math.cos(mPhase);
        double sin = Math.sin(mPhase);
        derotated[0] = (float)(i * cos + q * sin);
        derotated[1] = (float)(q * cos - i * sin);

        //Phase lock: phase error from the nearest of the eight positions
        double derotatedAngle = Math.atan2(derotated[1], derotated[0]);
        double error = derotatedAngle - QUARTER_PI * Math.round(derotatedAngle / QUARTER_PI);
        mLoopRate += LOOP_RATE_GAIN * error;
        mPhase = wrap(mPhase + LOOP_PHASE_GAIN * error);

        mPreviousAngle = angle;
        mHasPrevious = true;
        return true;
    }

    /**
     * Carrier rate in radians per symbol: the rate hint, the measured rate and the phase lock loop's rate correction.
     */
    public double getRate()
    {
        return mRateHint + mRate + mLoopRate;
    }

    /**
     * Carrier phase that derotated the last sample, in radians.
     */
    public double getDerotationPhase()
    {
        return mDerotationPhase;
    }

    /**
     * Measured deviation, relative to nominal.
     */
    public double getDeviation()
    {
        return mDeviation;
    }

    /**
     * Nearest of the four ideal phase changes, +/- PI/4 and +/- 3PI/4.
     */
    static double decide(double symbol)
    {
        double magnitude = Math.abs(symbol) < HALF_PI ? QUARTER_PI : 3.0 * QUARTER_PI;
        return symbol < 0 ? -magnitude : magnitude;
    }

    /**
     * Wraps the angle to +/- PI/4.
     */
    static double wrapQuarter(double angle)
    {
        return angle - HALF_PI * Math.round(angle / HALF_PI);
    }

    /**
     * Wraps the angle to +/- PI.
     */
    static double wrap(double angle)
    {
        return angle - TWO_PI * Math.round(angle / TWO_PI);
    }
}
