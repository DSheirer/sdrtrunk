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

package io.github.dsheirer.source.tuner.gain;

import io.github.dsheirer.source.tuner.channel.TunerChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the gain optimizer's sweep and step choice against a model of a tuner: the channel signal and the front end
 * noise are amplified by the step's gain and the ADC adds fixed noise, so the (S+N)/N ratio rises and then flattens.
 * Above an intermodulation threshold the noise rises faster than the gain, and above a clip step the peak overloads.
 */
public class GainOptimizerTest
{
    private static final TunerChannel CHANNEL_A = new TunerChannel(851_000_000, 12500);
    private static final TunerChannel CHANNEL_B = new TunerChannel(852_000_000, 12500);

    /**
     * Tuner model.
     * @param dbPerStep gain of each step
     * @param signalDb of each channel at the input, relative to the front end noise in the channel
     * @param adcNoiseDb ADC noise relative to the front end noise at 0 dB gain
     * @param intermodStep first step where intermodulation raises the noise
     * @param clipStep first step where the peak overloads
     */
    private record Model(double dbPerStep, Map<TunerChannel,Double> signalDb, double adcNoiseDb, int intermodStep,
                         int clipStep)
    {
        double ratio(TunerChannel channel, int step)
        {
            double gain = Math.pow(10.0, step * dbPerStep / 10.0);
            double signal = Math.pow(10.0, signalDb.get(channel) / 10.0) * gain;
            double noise = gain + Math.pow(10.0, adcNoiseDb / 10.0);

            if(step >= intermodStep)
            {
                //Intermod products raise the noise an extra 2 dB for each dB of gain above the threshold
                noise *= Math.pow(10.0, 2.0 * (step - intermodStep + 1) * dbPerStep / 10.0);
            }

            return 10.0 * Math.log10((signal + noise) / noise);
        }

        /**
         * Lowest step within the tolerance of the best ratio, without overload, computed over every step.
         */
        int expected(Set<TunerChannel> channels, int stepCount)
        {
            double[] worst = new double[stepCount];
            double best = Double.NEGATIVE_INFINITY;

            for(int step = 0; step < Math.min(stepCount, clipStep); step++)
            {
                worst[step] = Double.POSITIVE_INFINITY;

                for(TunerChannel channel: channels)
                {
                    worst[step] = Math.min(worst[step], ratio(channel, step));
                }

                best = Math.max(best, worst[step]);
            }

            for(int step = 0; step < Math.min(stepCount, clipStep); step++)
            {
                if(worst[step] >= best - GainOptimizer.TOLERANCE_DB)
                {
                    return step;
                }
            }

            return -1;
        }
    }

    /**
     * Meter that measures the model, with channels that stop being active at a given step.
     */
    private static class ModelMeter implements GainOptimizer.StepMeter
    {
        private final Model mModel;
        private final Map<TunerChannel,Integer> mDepartureSteps = new HashMap<>();
        private final List<Integer> mMeasuredSteps = new ArrayList<>();
        private int mMeasurementCount;
        private final double mNoiseDb;
        private final java.util.Random mRandom;

        ModelMeter(Model model)
        {
            this(model, 0.0, 0);
        }

        ModelMeter(Model model, double noiseDb, long seed)
        {
            mModel = model;
            mNoiseDb = noiseDb;
            mRandom = new java.util.Random(seed);
        }

        @Override
        public GainOptimizer.StepMeasurement measure(int step, java.util.Collection<TunerChannel> channels)
        {
            mMeasuredSteps.add(step);
            mMeasurementCount++;
            Map<TunerChannel,Double> ratios = new HashMap<>();

            for(TunerChannel channel: channels)
            {
                Integer departure = mDepartureSteps.get(channel);

                if(departure == null || mMeasurementCount <= departure)
                {
                    ratios.put(channel, mModel.ratio(channel, step));
                }
            }

            boolean overloaded = step >= mModel.clipStep();

            //Measurement scatter, with a standard error of mNoiseDb
            if(mNoiseDb > 0)
            {
                ratios.replaceAll((channel, ratio) -> ratio + mRandom.nextGaussian() * mNoiseDb);
            }

            return new GainOptimizer.StepMeasurement(step, ratios, overloaded ? 1.0 : 0.5, overloaded,
                mNoiseDb > 0 ? mNoiseDb : 0.05);
        }
    }

    /**
     * Asserts that the choice is at the start of the plateau: its worst-channel ratio is within 1 dB of the model's best
     * ratio without overload, and it's no higher than the lowest step within 0.5 dB of the best.
     */
    private static void assertKnee(Model model, Set<TunerChannel> channels, int stepCount, int chosen)
    {
        int expected = model.expected(channels, stepCount);
        double best = Double.NEGATIVE_INFINITY;

        for(int step = 0; step < Math.min(stepCount, model.clipStep()); step++)
        {
            best = Math.max(best, worst(model, channels, step));
        }

        assertTrue(chosen >= 0 && chosen < model.clipStep(), "chosen " + chosen);
        assertTrue(worst(model, channels, chosen) >= best - 1.0, "chosen " + chosen + " ratio " +
            worst(model, channels, chosen) + " vs best " + best);
        assertTrue(chosen <= expected, "chosen " + chosen + " above " + expected);
    }

    private static double worst(Model model, Set<TunerChannel> channels, int step)
    {
        return channels.stream().mapToDouble(channel -> model.ratio(channel, step)).min().orElse(Double.NaN);
    }

    private static int sweep(int stepCount, ModelMeter meter, Set<TunerChannel> survivors) throws Exception
    {
        return GainOptimizer.sweep(stepCount, new ArrayList<>(survivors), meter, new ArrayList<>(), survivors);
    }

    /**
     * Test: an RTL-like 29 step ladder of about 1.75 dB steps, with a weak signal, chooses the start of the flat
     * region, including steps that only the refinement measures.
     */
    @Test
    void choosesKnee() throws Exception
    {
        Model model = new Model(1.75, Map.of(CHANNEL_A, 10.0), 30.0, 100, 100);
        ModelMeter meter = new ModelMeter(model);
        Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
        int chosen = sweep(29, meter, survivors);
        assertKnee(model, Set.of(CHANNEL_A), 29, chosen);
        assertTrue(chosen > 0 && chosen < 28, "knee is inside the ladder: " + chosen);
        assertTrue(meter.mMeasuredSteps.size() < 29, "coarse sweep measures fewer steps than the ladder");
    }

    /**
     * Test: intermodulation makes the ratio fall at high gain, so the sweep stops early and chooses below it.
     */
    @Test
    void stopsWhenRatioFalls() throws Exception
    {
        Model model = new Model(1.75, Map.of(CHANNEL_A, 10.0), 30.0, 22, 100);
        ModelMeter meter = new ModelMeter(model);
        Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
        int chosen = sweep(29, meter, survivors);
        assertKnee(model, Set.of(CHANNEL_A), 29, chosen);
        assertTrue(meter.mMeasuredSteps.stream().noneMatch(step -> step == 28), "sweep stopped before the top step");
    }

    /**
     * Test: steps that overload are never chosen, even when their ratio is the best.
     */
    @Test
    void avoidsOverload() throws Exception
    {
        //ADC noise dominates throughout, so the ratio keeps rising until the clip step
        Model model = new Model(1.75, Map.of(CHANNEL_A, 10.0), 60.0, 100, 15);
        ModelMeter meter = new ModelMeter(model);
        Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
        int chosen = sweep(29, meter, survivors);
        assertTrue(chosen < 15, "chosen below clipping: " + chosen);
        assertKnee(model, Set.of(CHANNEL_A), 29, chosen);
        assertTrue(meter.mMeasuredSteps.stream().noneMatch(step -> step > 15), "sweep stopped at the overload");
    }

    /**
     * Test: when every step overloads, no step is chosen.
     */
    @Test
    void allOverloaded() throws Exception
    {
        Model model = new Model(1.75, Map.of(CHANNEL_A, 10.0), 30.0, 100, 0);
        Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
        assertEquals(-1, sweep(29, new ModelMeter(model), survivors));
    }

    /**
     * Test: with two channels, the weaker channel decides the step.
     */
    @Test
    void worstChannelDecides() throws Exception
    {
        Model model = new Model(1.75, Map.of(CHANNEL_A, 25.0, CHANNEL_B, 3.0), 30.0, 100, 100);
        Set<TunerChannel> survivors = new LinkedHashSet<>(List.of(CHANNEL_A, CHANNEL_B));
        int chosen = sweep(29, new ModelMeter(model), survivors);
        assertKnee(model, Set.of(CHANNEL_A, CHANNEL_B), 29, chosen);
        assertEquals(model.expected(Set.of(CHANNEL_A, CHANNEL_B), 29), chosen);
    }

    /**
     * Test: a channel that stops during the sweep is dropped from all steps, and the remaining channel decides.
     */
    @Test
    void departedChannelIgnored() throws Exception
    {
        //Channel B has a weak signal so it would decide the step, but it stops after the third measurement
        Model model = new Model(1.75, Map.of(CHANNEL_A, 25.0, CHANNEL_B, 0.0), 30.0, 100, 100);
        ModelMeter meter = new ModelMeter(model);
        meter.mDepartureSteps.put(CHANNEL_B, 3);
        Set<TunerChannel> survivors = new LinkedHashSet<>(List.of(CHANNEL_A, CHANNEL_B));
        int chosen = sweep(29, meter, survivors);
        assertEquals(Set.of(CHANNEL_A), survivors, "only channel A survives");
        assertEquals(model.expected(Set.of(CHANNEL_A), 29), chosen);
    }

    /**
     * Test: a bladeRF-like ladder of 77 1 dB steps whose measurements scatter by 1.3 dB, as measured live at 162.55 MHz
     * where the channel's noise neighborhood holds other stations.  Over many runs the choice stays near the start of
     * the plateau: a median loss of at most 1 dB from the plateau ratio, 2.5 dB at the 90th percentile.
     */
    @Test
    void noisyMeasurements() throws Exception
    {
        //Signal 33 dB above the front end noise, which overtakes the ADC noise at about 36 dB of gain
        Model model = new Model(1.0, Map.of(CHANNEL_A, 33.0), 36.0, 1000, 1000);
        int noiseless = model.expected(Set.of(CHANNEL_A), 77);
        double plateau = model.ratio(CHANNEL_A, 76);
        List<Double> losses = new ArrayList<>();
        List<Integer> excess = new ArrayList<>();

        for(long seed = 1; seed <= 500; seed++)
        {
            Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
            int chosen = sweep(77, new ModelMeter(model, 1.3, seed), survivors);
            assertTrue(chosen >= 0, "seed " + seed);
            losses.add(plateau - model.ratio(CHANNEL_A, chosen));
            excess.add(chosen - noiseless);
        }

        losses.sort(null);
        excess.sort(null);
        System.out.printf("Noisy: noiseless %d plateau %.1f; loss dB median %.2f p90 %.2f p99 %.2f max %.2f; " +
            "excess steps median %d p90 %d max %d min %d%n", noiseless, plateau, losses.get(250), losses.get(450),
            losses.get(495), losses.getLast(), excess.get(250), excess.get(450), excess.getLast(), excess.getFirst());
        assertTrue(losses.get(250) <= 1.0, "median loss " + losses.get(250));
        assertTrue(losses.get(450) <= 2.5, "90th percentile loss " + losses.get(450));
        assertTrue(losses.getLast() <= 4.5, "worst loss " + losses.getLast());
    }

    /**
     * Test: an RSP-like ladder of 10 LNA states measures every step, without refinement.
     */
    @Test
    void shortLadder() throws Exception
    {
        Model model = new Model(6.0, Map.of(CHANNEL_A, 10.0), 40.0, 100, 100);
        ModelMeter meter = new ModelMeter(model);
        Set<TunerChannel> survivors = new LinkedHashSet<>(Set.of(CHANNEL_A));
        int chosen = sweep(10, meter, survivors);
        assertKnee(model, Set.of(CHANNEL_A), 10, chosen);
        assertEquals(meter.mMeasuredSteps.size(), new LinkedHashSet<>(meter.mMeasuredSteps).size(),
            "no step measured twice");
    }

    /**
     * Test: the spectrum search keeps the lowest ratio of each frequency over its estimates, drops a frequency that
     * wasn't a narrowband signal in every estimate, and picks the strongest that stays on the air.
     */
    @Test
    void strongestContinuousSignal()
    {
        //851.0 is a strong signal that keys up only part of the time, 852.0 a weaker continuous control channel
        Map<Long,Double> lowest = new HashMap<>(Map.of(851_000_000L, 30.0, 852_000_000L, 15.0, 853_000_000L, 8.0));
        lowest = GainOptimizer.merge(lowest, Map.of(851_000_000L, 1.0, 852_000_000L, 14.0, 853_000_000L, 9.0));
        lowest = GainOptimizer.merge(lowest, Map.of(851_000_000L, 25.0, 852_000_000L, 16.0));

        assertEquals(2, lowest.size(), "853.0 missing from the last estimate");
        assertEquals(1.0, lowest.get(851_000_000L), 1E-9);
        GainOptimizer.SignalCandidate candidate = GainOptimizer.strongest(lowest);
        assertEquals(852_000_000L, candidate.frequency());
        assertEquals(14.0, candidate.ratio(), 1E-9);
        assertNull(GainOptimizer.strongest(Map.of()));
    }

    /**
     * Test: a candidate is narrowband only when the spectrum beside it is at least the narrowband drop lower.
     */
    @Test
    void narrowband()
    {
        double signal = 1E-6;
        assertTrue(GainOptimizer.isNarrowband(signal, signal / 10.0), "10 dB lower beside the signal");
        assertFalse(GainOptimizer.isNarrowband(signal, signal / 2.0), "3 dB lower: wideband");
        assertFalse(GainOptimizer.isNarrowband(signal, signal), "flat: wideband");
        assertTrue(GainOptimizer.isNarrowband(signal, 0.0), "nothing beside the signal");
    }
}
