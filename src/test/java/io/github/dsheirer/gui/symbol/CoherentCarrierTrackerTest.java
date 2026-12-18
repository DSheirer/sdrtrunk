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

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Carrier derotation for the coherent constellation display.
 */
public class CoherentCarrierTrackerTest
{
    private static final double[] STEPS = {Math.PI / 4, 3 * Math.PI / 4, -Math.PI / 4, -3 * Math.PI / 4};
    private static final int SETTLE = 5000;

    /**
     * Signal with PI/4 DQPSK phase changes (scaled by a deviation ratio, as for an FM transmitter) and a carrier offset.
     */
    static class Signal
    {
        private final Random mRandom;
        private final double mCarrierOffset;
        private final double mDeviation;
        private double mPhase = 1.234;
        private double mStep;

        Signal(double carrierOffset, double deviation, long seed)
        {
            mCarrierOffset = carrierOffset;
            mDeviation = deviation;
            mRandom = new Random(seed);
        }

        /**
         * Advances to the next symbol
         * @return angle of the sample at the symbol instant
         */
        double next()
        {
            mStep = STEPS[mRandom.nextInt(4)];
            mPhase += mStep * mDeviation + mCarrierOffset;
            return mPhase;
        }

        /**
         * Skips symbols, as for missing bursts
         */
        void skip(int symbols)
        {
            for(int x = 0; x < symbols; x++)
            {
                next();
            }
        }

        /**
         * Nominal phase change of the last symbol, as decided by a decoder
         */
        double step()
        {
            return mStep;
        }
    }

    /**
     * Distance of the derotated angle from the nearest of the eight positions, in radians.
     */
    private static double error(float[] derotated)
    {
        double angle = Math.atan2(derotated[1], derotated[0]);
        return angle - Math.PI / 4 * Math.round(angle / (Math.PI / 4));
    }

    @Test
    public void carrierRateIsDerotated()
    {
        //0.3 radians per symbol is ~230 Hz at 4800 symbols per second
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(0.3, 1.0, 1);
        float[] derotated = new float[2];

        for(int k = 0; k < 2 * SETTLE; k++)
        {
            double angle = signal.next();
            assertTrue(tracker.process((float)signal.step(), (float)(2.0 * Math.cos(angle)),
                    (float)(2.0 * Math.sin(angle)), 0.0, derotated));
            assertEquals(2.0, Math.hypot(derotated[0], derotated[1]), 1e-4, "Derotation keeps the magnitude");

            if(k >= SETTLE)
            {
                assertEquals(0.0, error(derotated), 1e-2, "Symbol " + k);
            }
        }

        assertEquals(0.0, CoherentCarrierTracker.wrapQuarter(tracker.getRate() - 0.3), 1e-4);
    }

    @Test
    public void largeCarrierOffsetIsAcquired()
    {
        //1.3 radians per symbol is ~1 kHz at 4800 symbols per second: the rate is acquired modulo PI/2
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(1.3, 1.0, 8);
        float[] derotated = new float[2];

        for(int k = 0; k < 2 * SETTLE; k++)
        {
            double angle = signal.next();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);

            if(k >= SETTLE)
            {
                assertEquals(0.0, error(derotated), 1e-2, "Symbol " + k);
            }
        }

        assertEquals(0.0, CoherentCarrierTracker.wrapQuarter(tracker.getRate() - 1.3), 1e-4);
    }

    /**
     * A coarse rate hint (the display's frequency error measurement) resolves the PI/2 ambiguity, so that the rate is
     * the true carrier rate for derotating the trajectory between symbol instants.
     */
    @Test
    public void rateHintResolvesTheAmbiguity()
    {
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(1.3, 1.0, 8);
        float[] derotated = new float[2];

        for(int k = 0; k < 2 * SETTLE; k++)
        {
            double angle = signal.next();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 1.25, derotated);

            if(k >= SETTLE)
            {
                assertEquals(0.0, error(derotated), 1e-2, "Symbol " + k);
            }
        }

        assertEquals(1.3, tracker.getRate(), 1e-4);
    }

    @Test
    public void deviationIsMeasured()
    {
        //An FM transmitter with 8% high deviation: the phase error accumulates with the data unless it's measured
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(0.05, 1.08, 2);
        float[] derotated = new float[2];

        for(int k = 0; k < 4 * SETTLE; k++)
        {
            double angle = signal.next();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);

            if(k >= 3 * SETTLE)
            {
                assertEquals(0.0, error(derotated), 1e-2, "Symbol " + k);
            }
        }

        assertEquals(1.08, tracker.getDeviation(), 1e-3);
        assertEquals(0.0, CoherentCarrierTracker.wrapQuarter(tracker.getRate() - 0.05), 1e-4);
    }

    @Test
    public void phaseNoiseFasterThanTheLoopShows()
    {
        //Random phase noise on each symbol: the phase lock is far slower than the symbol rate, so it doesn't pull the
        //points toward the positions
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(0.3, 1.0, 3);
        Random noise = new Random(4);
        float[] derotated = new float[2];
        double sum = 0.0;
        int count = 0;

        for(int k = 0; k < 4 * SETTLE; k++)
        {
            double angle = signal.next() + 0.1 * noise.nextGaussian();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);

            if(k >= SETTLE)
            {
                double error = error(derotated);
                sum += error * error;
                count++;
            }
        }

        double rms = Math.sqrt(sum / count);
        assertEquals(0.1, rms, 0.015, "RMS phase error " + rms);
    }

    @Test
    public void decisionErrorsDontDisturbTheMeasurements()
    {
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(0.05, 1.0, 5);
        float[] derotated = new float[2];

        for(int k = 0; k < 4 * SETTLE; k++)
        {
            double angle = signal.next();
            //One wrong decision in twenty
            double decided = k % 20 == 0 ? -signal.step() : signal.step();
            tracker.process((float)decided, (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);
        }

        assertEquals(0.0, CoherentCarrierTracker.wrapQuarter(tracker.getRate() - 0.05), 1e-3);
        assertEquals(1.0, tracker.getDeviation(), 1e-2);
    }

    @Test
    public void gapAdvancesTheSpinner()
    {
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        Signal signal = new Signal(0.2, 1.0, 6);
        float[] derotated = new float[2];
        assertFalse(tracker.process(0.8f, Float.NaN, Float.NaN, 0.0, derotated), "Missing sample");

        for(int k = 0; k < 2 * SETTLE; k++)
        {
            double angle = signal.next();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);
        }

        //A missing burst: the spinner advances by the carrier rate for the missing symbols
        signal.skip(255);
        tracker.gap(255);

        for(int k = 0; k < 10; k++)
        {
            double angle = signal.next();
            tracker.process((float)signal.step(), (float)Math.cos(angle), (float)Math.sin(angle), 0.0, derotated);
            assertEquals(0.0, error(derotated), 1e-2, "Symbol " + k + " after the gap");
        }
    }
}
