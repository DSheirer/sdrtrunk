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

import io.github.dsheirer.source.tuner.TunerNoiseFloorEstimator;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the manual gain that gives the tuner's channels their best signal to noise ratio, with headroom.
 *
 * Raising the gain raises the channel's signal level at every step, so the signal level alone can't say when to stop.
 * The optimizer measures each channel's signal plus noise to noise ratio, (S+N)/N, instead:
 * <ul>
 *     <li>At low gain the ADC's own noise sets the noise floor, so each step raises the signal more than the noise and
 *     the ratio improves.</li>
 *     <li>Once the front end's noise sets the floor, signal and noise rise together and the ratio stays flat.  More
 *     gain only uses up headroom.</li>
 *     <li>Too much gain overloads the tuner: clipping and intermodulation raise the noise floor and the ratio falls.</li>
 * </ul>
 * The optimizer chooses the lowest gain whose ratio is within {@link #TOLERANCE_DB}, or the measurement uncertainty
 * when that is larger, of the plateau ratio (the median of the three highest ratios), which is the
 * start of the flat region.  Steps where the peak sample level reaches {@link #PEAK_LIMIT} of full scale, or where the
 * tuner reports a hardware overload, are never chosen.
 *
 * The sweep measures every few steps from the least gain upward, stops early once two steps in a row have fallen well
 * below the plateau or the tuner overloads, and then measures the steps just below the coarse choice.  Each step's ratio is the
 * worst ratio of the tuner's channels, so the gain suits every channel.  Only the channels that are active when the
 * optimizer starts, and stay active throughout, take part: a traffic channel that ends during the sweep would
 * otherwise measure as noise.
 *
 * The channels need a continuous signal, such as a trunked system's control channel.  A signal that comes and goes
 * during the sweep gives ratios that depend on when each step was measured, so the run fails when the plateau ratio is
 * below {@link #MINIMUM_RATIO_DB}.  It can't detect a strong signal that keys up only part of the time.
 *
 * When the tuner has no active channels, the optimizer searches the tuner's spectrum, at the current gain, for the
 * strongest narrowband ({@link #SIGNAL_BANDWIDTH} Hz) signal and measures that instead.  Each candidate's ratio is its
 * lowest over a few noise floor estimates, so a signal that stays on the air, such as a control channel, wins over a
 * stronger one that keys up only part of the time.  A candidate counts as narrowband only when the spectrum
 * {@link #NARROWBAND_OFFSET} Hz to each side of it is at least {@link #NARROWBAND_DROP_DB} lower, which rules out
 * wideband signals such as broadcast FM or cellular carriers.
 */
public class GainOptimizer
{
    private static final Logger LOGGER = LoggerFactory.getLogger(GainOptimizer.class);
    //Chosen step is the lowest gain within this much of the plateau ratio, or within the measurement uncertainty when
    //that is larger
    public static final double TOLERANCE_DB = 0.5;
    //Sweep stops once two coarse steps in a row measure this far below the plateau ratio
    public static final double STOP_DROP_DB = 3.0;
    //Number of highest ratios whose median is the plateau ratio, so that one high outlier doesn't set the target
    private static final int PLATEAU_COUNT = 3;
    //Most confirmation measurements of the chosen step when measurements are noisy
    private static final int CONFIRMATIONS = 4;
    //Peak sample component level, as a fraction of full scale, that counts as overload (about -0.9 dBFS)
    public static final double PEAK_LIMIT = 0.9;
    //Best worst-channel ratio needed for a result.  Weaker or intermittent signals don't give a usable ratio curve.
    public static final double MINIMUM_RATIO_DB = 6.0;
    //Approximate number of steps that the coarse sweep measures
    public static final int COARSE_STEPS = 12;
    //Time for the new gain to reach the delivered buffers, before measuring
    private static final long SETTLE_MS = 300;
    //Noise floor estimates (one per second) averaged for each step
    private static final int ESTIMATES_PER_STEP = 2;
    private static final long STEP_TIMEOUT_MS = 8000;
    private static final long POLL_MS = 100;
    //Bandwidth of the narrowband signal that the optimizer measures when the tuner has no active channels
    public static final int SIGNAL_BANDWIDTH = 12500;
    //Offset to each side of a candidate signal where the spectrum must be lower for the signal to be narrowband
    public static final long NARROWBAND_OFFSET = 50000;
    //Least drop of the spectrum at the narrowband offset to each side of a candidate signal
    public static final double NARROWBAND_DROP_DB = 6.0;
    //Noise floor estimates (one per second) that the spectrum search uses
    private static final int SEARCH_ESTIMATES = 3;
    private static final long SEARCH_TIMEOUT_MS = 10000;

    /**
     * Outcome of an optimization run.
     */
    public enum Status
    {
        OPTIMIZED,
        CANCELLED,
        FAILED
    }

    /**
     * Measurement of one gain step.
     * @param step of the gain ladder
     * @param ratios (S+N)/N in dB for each channel that was still active, NaN when there was no valid estimate
     * @param peak sample component level, fraction of full scale, NaN when not measured
     * @param overloaded true if the peak reached the limit or the tuner reported overload
     * @param uncertainty standard error of the step's ratios in dB, from the spread of the step's estimates (RMS over
     * the channels), or NaN when not known
     */
    public record StepMeasurement(int step, Map<TunerChannel,Double> ratios, double peak, boolean overloaded,
                                  double uncertainty) {}

    /**
     * Result of an optimization run.
     * @param status of the run
     * @param originalStep step before the run
     * @param step chosen step, or the original step when the run didn't optimize
     * @param ratio (S+N)/N in dB of the worst channel at the chosen step, or NaN
     * @param message describing the outcome
     * @param measurements of each step that was measured, in measurement order
     */
    public record Result(Status status, int originalStep, int step, double ratio, String message,
                         List<StepMeasurement> measurements) {}

    /**
     * Measures a gain step.  Abstracts the tuner for the sweep logic, so that tests can supply measurements.
     */
    @FunctionalInterface
    interface StepMeter
    {
        /**
         * Applies the step and measures it.
         * @param step to measure
         * @param channels to measure
         * @return measurement, whose ratios omit channels that are no longer active
         * @throws Exception if the step can't be applied or measured
         */
        StepMeasurement measure(int step, Collection<TunerChannel> channels) throws Exception;
    }

    /**
     * Thrown when the run is cancelled.
     */
    private static class CancelledException extends Exception
    {
    }

    private final GainLadder mGainLadder;
    private final TunerNoiseFloorEstimator mEstimator;
    private final Supplier<SortedSet<TunerChannel>> mChannelSupplier;
    private final Consumer<String> mProgressListener;
    private volatile boolean mCancelled;
    //True when measuring a signal found in the spectrum, rather than the tuner's channels
    private boolean mSpectrumSignal;

    /**
     * Constructs an instance
     * @param gainLadder of the tuner
     * @param estimator for the tuner's noise floor and channel levels
     * @param channelSupplier for the tuner's active channels
     * @param progressListener to receive progress messages, from the thread that runs the optimizer
     */
    public GainOptimizer(GainLadder gainLadder, TunerNoiseFloorEstimator estimator,
                         Supplier<SortedSet<TunerChannel>> channelSupplier, Consumer<String> progressListener)
    {
        mGainLadder = gainLadder;
        mEstimator = estimator;
        mChannelSupplier = channelSupplier;
        mProgressListener = progressListener != null ? progressListener : message -> {};
    }

    /**
     * Requests that a run in progress stop.  The run restores the original gain settings.
     */
    public void cancel()
    {
        mCancelled = true;
    }

    /**
     * Runs the optimization on the calling thread, which it blocks for up to about a minute.  On success, the tuner is
     * left at the chosen step.  When cancelled or failed, the tuner's original gain settings are restored.
     */
    public Result run()
    {
        List<TunerChannel> channels = new ArrayList<>();

        for(TunerChannel channel: mChannelSupplier.get())
        {
            //Copy, since the channel source can change the channel's frequency
            channels.add(new TunerChannel(channel.getFrequency(), channel.getBandwidth()));
        }

        if(channels.isEmpty())
        {
            mProgressListener.accept("No active channels - searching the spectrum for the strongest narrowband " +
                "signal ...");
            SignalCandidate candidate;

            try
            {
                candidate = findStrongestSignal();
            }
            catch(CancelledException ce)
            {
                return new Result(Status.CANCELLED, mGainLadder.getStep(), mGainLadder.getStep(), Double.NaN,
                    "Cancelled.", List.of());
            }

            if(candidate == null || candidate.ratio() < MINIMUM_RATIO_DB)
            {
                String found = candidate == null ? "no narrowband signal was found" : String.format(
                    "the strongest narrowband signal, at %.4f MHz, is only %.1f dB above the noise",
                    candidate.frequency() / 1E6, candidate.ratio());
                return new Result(Status.FAILED, mGainLadder.getStep(), mGainLadder.getStep(), Double.NaN,
                    "No channels are active on this tuner and " + found + ".  Start a channel, such as a control " +
                    "channel, or tune to a band with a continuous signal, and try again.", List.of());
            }

            channels.add(new TunerChannel(candidate.frequency(), SIGNAL_BANDWIDTH));
            mSpectrumSignal = true;
            mProgressListener.accept(String.format("Strongest narrowband signal: %.4f MHz, %.1f dB above the noise",
                candidate.frequency() / 1E6, candidate.ratio()));
        }

        mProgressListener.accept("Measuring " + describe(channels) + " ...");
        int originalStep;

        try
        {
            mGainLadder.prepare();
            originalStep = mGainLadder.getStep();
        }
        catch(Exception e)
        {
            LOGGER.error("Couldn't switch the tuner to manual gain for optimization", e);
            return new Result(Status.FAILED, mGainLadder.getStep(), mGainLadder.getStep(), Double.NaN,
                "Couldn't switch the tuner to manual gain - " + e.getLocalizedMessage(), List.of());
        }

        Result result;

        try
        {
            List<StepMeasurement> measurements = new ArrayList<>();
            Set<TunerChannel> survivors = new LinkedHashSet<>(channels);
            int step = sweep(mGainLadder.getStepCount(), channels, this::measure, measurements, survivors);

            double best = getPlateauRatio(measurements, survivors);

            if(step < 0)
            {
                String message;

                if(survivors.isEmpty())
                {
                    message = "The channels that were active at the start all stopped during the optimization.";
                }
                else if(measurements.stream().noneMatch(m -> Double.isFinite(getWorstRatio(m, survivors))))
                {
                    message = "Couldn't measure " + describe(survivors) + ".  The tuner may have changed frequency " +
                        "or the channels may be outside the tuner's usable bandwidth.";
                }
                else
                {
                    message = "No gain step could be measured without overload.";
                }

                message += "  The original gain was restored.";
                result = new Result(Status.FAILED, originalStep, originalStep, Double.NaN, message, measurements);
            }
            else if(best < MINIMUM_RATIO_DB)
            {
                result = new Result(Status.FAILED, originalStep, originalStep, Double.NaN, String.format(
                    "The (S+N)/N on %s only reached %.1f dB.  The optimizer needs a continuous signal of at " +
                    "least %.0f dB, such as a control channel.  The original gain was restored.",
                    describe(survivors), best, MINIMUM_RATIO_DB), measurements);
            }
            else
            {
                mGainLadder.setStep(step);
                double ratio = getWorstRatio(find(measurements, step), survivors);
                result = new Result(Status.OPTIMIZED, originalStep, step, ratio, String.format(
                    "Gain set to %s.  Worst (S+N)/N %.1f dB on %s.", mGainLadder.getStepLabel(step), ratio,
                    describe(survivors)), measurements);
            }
        }
        catch(CancelledException ce)
        {
            result = new Result(Status.CANCELLED, originalStep, originalStep, Double.NaN,
                "Cancelled.  The original gain was restored.", List.of());
        }
        catch(Exception e)
        {
            LOGGER.error("Error optimizing tuner gain", e);
            result = new Result(Status.FAILED, originalStep, originalStep, Double.NaN,
                "Error during optimization - " + e.getLocalizedMessage(), List.of());
        }

        if(result.status() != Status.OPTIMIZED)
        {
            try
            {
                mGainLadder.restore();
            }
            catch(Exception e)
            {
                LOGGER.error("Couldn't restore the tuner's gain settings after optimization", e);
            }
        }

        return result;
    }

    /**
     * Sweeps the gain ladder and chooses a step.
     * @param stepCount of the ladder
     * @param channels to measure
     * @param meter that applies and measures each step
     * @param measurements list that receives each measurement, in order
     * @param survivors set of the channels, which is reduced to the channels that stayed active throughout
     * @return chosen step, or -1 if no step qualified
     */
    static int sweep(int stepCount, List<TunerChannel> channels, StepMeter meter, List<StepMeasurement> measurements,
                     Set<TunerChannel> survivors) throws Exception
    {
        int stride = Math.max(1, (int)Math.ceil((double)(stepCount - 1) / COARSE_STEPS));
        List<Integer> coarse = new ArrayList<>();

        for(int step = 0; step < stepCount; step += stride)
        {
            coarse.add(step);
        }

        if(coarse.getLast() != stepCount - 1)
        {
            coarse.add(stepCount - 1);
        }

        int drops = 0;

        for(int step: coarse)
        {
            StepMeasurement measurement = measure(meter, step, survivors, measurements);

            if(measurement.overloaded())
            {
                break;
            }

            double plateau = getPlateauRatio(measurements, survivors);
            double ratio = getWorstRatio(measurement, survivors);
            drops = (Double.isFinite(plateau) && Double.isFinite(ratio) && ratio < plateau - STOP_DROP_DB) ?
                drops + 1 : 0;

            //Two in a row, so that one low outlier doesn't end the sweep
            if(drops >= 2)
            {
                break;
            }
        }

        int chosen = choose(measurements, survivors);

        //Refine between the coarse step below the choice and the choice
        if(chosen > 0 && stride > 1)
        {
            for(int step = Math.max(0, chosen - stride + 1); step < chosen; step++)
            {
                if(find(measurements, step) == null)
                {
                    measure(meter, step, survivors, measurements);
                }
            }

            chosen = choose(measurements, survivors);
        }

        //Noisy measurements: a step below the knee can pass on one high reading, so confirm the choice with another
        //measurement, averaged with the first, until a choice holds
        if(getTolerance(measurements) > TOLERANCE_DB)
        {
            Set<Integer> confirmed = new java.util.HashSet<>();

            for(int attempt = 0; attempt < CONFIRMATIONS && chosen >= 0 && !confirmed.contains(chosen); attempt++)
            {
                StepMeasurement first = find(measurements, chosen);
                StepMeasurement second = meter.measure(chosen, Collections.unmodifiableSet(survivors));
                survivors.retainAll(second.ratios().keySet());
                measurements.set(measurements.indexOf(first), average(first, second));
                confirmed.add(chosen);
                chosen = choose(measurements, survivors);
            }
        }

        return chosen;
    }

    /**
     * Averages two measurements of the same step.  A channel missing from either is omitted, and the step is
     * overloaded if either was.  The uncertainty stays at the single measurement level, so that it doesn't shrink the
     * tolerance.
     */
    static StepMeasurement average(StepMeasurement first, StepMeasurement second)
    {
        Map<TunerChannel,Double> ratios = new HashMap<>();

        for(Map.Entry<TunerChannel,Double> entry: first.ratios().entrySet())
        {
            Double other = second.ratios().get(entry.getKey());

            if(other != null)
            {
                ratios.put(entry.getKey(), (entry.getValue() + other) / 2.0);
            }
        }

        double peak = Double.isFinite(first.peak()) ? (Double.isFinite(second.peak()) ?
            Math.max(first.peak(), second.peak()) : first.peak()) : second.peak();
        double uncertainty = Double.isFinite(first.uncertainty()) ? (Double.isFinite(second.uncertainty()) ?
            (first.uncertainty() + second.uncertainty()) / 2.0 : first.uncertainty()) : second.uncertainty();
        return new StepMeasurement(first.step(), ratios, peak, first.overloaded() || second.overloaded(),
            uncertainty);
    }

    /**
     * Measures a step, removes the channels that are no longer active from the survivors and adds the measurement.
     */
    private static StepMeasurement measure(StepMeter meter, int step, Set<TunerChannel> survivors,
                                           List<StepMeasurement> measurements) throws Exception
    {
        StepMeasurement measurement = meter.measure(step, Collections.unmodifiableSet(survivors));
        survivors.retainAll(measurement.ratios().keySet());
        measurements.add(measurement);
        return measurement;
    }

    /**
     * Chooses the lowest step without overload whose worst channel ratio is within the tolerance of the plateau ratio.
     * The tolerance is the larger of {@link #TOLERANCE_DB} and the pooled measurement uncertainty.
     * @return step or -1 if no step qualifies
     */
    static int choose(List<StepMeasurement> measurements, Set<TunerChannel> survivors)
    {
        double plateau = getPlateauRatio(measurements, survivors);

        if(!Double.isFinite(plateau))
        {
            return -1;
        }

        double threshold = plateau - getTolerance(measurements);
        int chosen = -1;

        for(StepMeasurement measurement: measurements)
        {
            double ratio = getWorstRatio(measurement, survivors);

            if(!measurement.overloaded() && Double.isFinite(ratio) && ratio >= threshold &&
                (chosen < 0 || measurement.step() < chosen))
            {
                chosen = measurement.step();
            }
        }

        return chosen;
    }

    /**
     * Plateau ratio of the measurements without overload, or NaN.  For clean measurements, whose uncertainty is within
     * {@link #TOLERANCE_DB}, it's the best worst-channel ratio.  Otherwise it's the median of the highest ratios:
     * real measurements scatter by a dB or more when the channel's noise neighborhood holds other signals, so the
     * single highest ratio is often an outlier.
     */
    static double getPlateauRatio(List<StepMeasurement> measurements, Set<TunerChannel> survivors)
    {
        List<Double> ratios = new ArrayList<>();

        for(StepMeasurement measurement: measurements)
        {
            double ratio = getWorstRatio(measurement, survivors);

            if(!measurement.overloaded() && Double.isFinite(ratio))
            {
                ratios.add(ratio);
            }
        }

        if(ratios.isEmpty())
        {
            return Double.NaN;
        }

        ratios.sort(Collections.reverseOrder());

        //Clean measurements: the best ratio, which keeps the peak of a curve that has no flat region
        if(getTolerance(measurements) <= TOLERANCE_DB)
        {
            return ratios.getFirst();
        }

        List<Double> top = ratios.subList(0, Math.min(PLATEAU_COUNT, ratios.size()));
        int middle = top.size() / 2;
        return top.size() % 2 == 1 ? top.get(middle) : (top.get(middle - 1) + top.get(middle)) / 2.0;
    }

    /**
     * Tolerance for the choice: the larger of the minimum tolerance and the measurements' pooled (RMS) uncertainty.
     */
    static double getTolerance(List<StepMeasurement> measurements)
    {
        double sum = 0.0;
        int count = 0;

        for(StepMeasurement measurement: measurements)
        {
            if(!measurement.overloaded() && Double.isFinite(measurement.uncertainty()))
            {
                sum += measurement.uncertainty() * measurement.uncertainty();
                count++;
            }
        }

        return count > 0 ? Math.max(TOLERANCE_DB, Math.sqrt(sum / count)) : TOLERANCE_DB;
    }

    /**
     * Lowest ratio of the surviving channels in the measurement, or NaN if any surviving channel has no valid ratio or
     * there are no survivors.
     */
    static double getWorstRatio(StepMeasurement measurement, Set<TunerChannel> survivors)
    {
        if(measurement == null || survivors.isEmpty())
        {
            return Double.NaN;
        }

        double worst = Double.POSITIVE_INFINITY;

        for(TunerChannel channel: survivors)
        {
            Double ratio = measurement.ratios().get(channel);

            if(ratio == null || !Double.isFinite(ratio))
            {
                return Double.NaN;
            }

            worst = Math.min(worst, ratio);
        }

        return worst;
    }

    private static StepMeasurement find(List<StepMeasurement> measurements, int step)
    {
        for(StepMeasurement measurement: measurements)
        {
            if(measurement.step() == step)
            {
                return measurement;
            }
        }

        return null;
    }

    /**
     * A narrowband signal found in the tuner's spectrum.
     * @param frequency of the signal
     * @param ratio (S+N)/N in dB, the lowest over the search's estimates
     */
    record SignalCandidate(long frequency, double ratio) {}

    /**
     * Searches the tuner's spectrum, at the current gain, for the strongest narrowband signal that stays on the air
     * over a few noise floor estimates.
     * @return strongest signal, or null when no estimate arrived or no bin held a narrowband signal in every estimate
     */
    private SignalCandidate findStrongestSignal() throws CancelledException
    {
        mEstimator.restart();
        long estimateCount = mEstimator.getEstimateCount();
        Map<Long,Double> lowest = new HashMap<>();
        int estimates = 0;
        long deadline = System.currentTimeMillis() + SEARCH_TIMEOUT_MS;

        while(estimates < SEARCH_ESTIMATES && System.currentTimeMillis() < deadline)
        {
            long count = mEstimator.getEstimateCount();
            long[] frequencies = mEstimator.getUsableBinFrequencies();

            if(frequencies != null && count != estimateCount)
            {
                estimateCount = count;
                Map<Long,Double> ratios = new HashMap<>();

                for(long frequency: frequencies)
                {
                    double ratio = getNarrowbandRatio(frequency);

                    if(Double.isFinite(ratio))
                    {
                        ratios.put(frequency, ratio);
                    }
                }

                lowest = estimates == 0 ? ratios : merge(lowest, ratios);
                estimates++;
            }

            sleep(POLL_MS);
        }

        return estimates > 0 ? strongest(lowest) : null;
    }

    /**
     * (S+N)/N in dB of a narrowband signal centered on the frequency, or NaN when there's no estimate or the spectrum
     * to either side isn't at least {@link #NARROWBAND_DROP_DB} lower, i.e. the signal isn't narrowband.
     */
    private double getNarrowbandRatio(long frequency)
    {
        TunerNoiseFloorEstimator.ChannelDensity density = mEstimator.getChannelDensity(frequency, SIGNAL_BANDWIDTH);

        if(density == null || !(density.noiseDensity() > 0) || !(density.channelDensity() > 0))
        {
            return Double.NaN;
        }

        for(long offset: new long[]{-NARROWBAND_OFFSET, NARROWBAND_OFFSET})
        {
            //Outside the usable bandwidth doesn't count against the signal
            TunerNoiseFloorEstimator.ChannelDensity side = mEstimator.getChannelDensity(frequency + offset,
                SIGNAL_BANDWIDTH);

            if(side != null && !isNarrowband(density.channelDensity(), side.channelDensity()))
            {
                return Double.NaN;
            }
        }

        return density.getSignalPlusNoiseToNoise();
    }

    /**
     * Indicates if the density beside a candidate signal is at least {@link #NARROWBAND_DROP_DB} below the signal's.
     */
    static boolean isNarrowband(double signalDensity, double sideDensity)
    {
        return !(sideDensity > 0) || 10.0 * Math.log10(signalDensity / sideDensity) >= NARROWBAND_DROP_DB;
    }

    /**
     * Lowest ratio of each frequency that is in both maps.  A frequency missing from either wasn't a narrowband signal
     * in every estimate.
     */
    static Map<Long,Double> merge(Map<Long,Double> lowest, Map<Long,Double> ratios)
    {
        Map<Long,Double> merged = new HashMap<>();

        for(Map.Entry<Long,Double> entry: lowest.entrySet())
        {
            Double ratio = ratios.get(entry.getKey());

            if(ratio != null)
            {
                merged.put(entry.getKey(), Math.min(entry.getValue(), ratio));
            }
        }

        return merged;
    }

    /**
     * Frequency with the highest ratio, or null when there are none.
     */
    static SignalCandidate strongest(Map<Long,Double> ratios)
    {
        SignalCandidate best = null;

        for(Map.Entry<Long,Double> entry: ratios.entrySet())
        {
            if(best == null || entry.getValue() > best.ratio())
            {
                best = new SignalCandidate(entry.getKey(), entry.getValue());
            }
        }

        return best;
    }

    /**
     * Applies the step to the tuner and averages the channel ratios and the peak over a few noise floor estimates.
     */
    private StepMeasurement measure(int step, Collection<TunerChannel> channels) throws Exception
    {
        checkCancelled();
        mGainLadder.setStep(step);
        sleep(SETTLE_MS);
        long overloadCount = mGainLadder.getOverloadCount();
        mEstimator.restart();
        long estimateCount = mEstimator.getEstimateCount();
        Map<TunerChannel,List<Double>> estimateDbs = new HashMap<>();
        Set<TunerChannel> departed = new LinkedHashSet<>();
        double peak = Double.NaN;
        int estimates = 0;
        long deadline = System.currentTimeMillis() + STEP_TIMEOUT_MS;

        while(estimates < ESTIMATES_PER_STEP && System.currentTimeMillis() < deadline)
        {
            //Requests keep the estimator, and its peak tracking, turned on
            mEstimator.getPeak();
            long count = mEstimator.getEstimateCount();

            if(count != estimateCount)
            {
                estimateCount = count;
                //A signal found in the spectrum isn't a tuner channel, and stays measured throughout
                SortedSet<TunerChannel> active = mSpectrumSignal ? new TreeSet<>(channels) :
                    new TreeSet<>(mChannelSupplier.get());
                Map<TunerChannel,Double> estimateRatios = new HashMap<>();
                boolean valid = true;

                for(TunerChannel channel: channels)
                {
                    if(!active.contains(channel))
                    {
                        departed.add(channel);
                        continue;
                    }

                    TunerNoiseFloorEstimator.ChannelDensity density =
                        mEstimator.getChannelDensity(channel.getFrequency(), channel.getBandwidth());

                    if(density == null || !(density.noiseDensity() > 0))
                    {
                        //No estimate for the tuner's current frequency, e.g. after a retune: wait for the next one
                        valid = false;
                        break;
                    }

                    estimateRatios.put(channel, density.channelDensity() / density.noiseDensity());
                }

                double estimatePeak = mEstimator.getPeak();

                if(valid && Double.isFinite(estimatePeak))
                {
                    for(Map.Entry<TunerChannel,Double> entry: estimateRatios.entrySet())
                    {
                        estimateDbs.computeIfAbsent(entry.getKey(), c -> new ArrayList<>())
                            .add(10.0 * Math.log10(entry.getValue()));
                    }

                    peak = Double.isNaN(peak) ? estimatePeak : Math.max(peak, estimatePeak);
                    estimates++;
                }
            }

            sleep(POLL_MS);
        }

        Map<TunerChannel,Double> ratios = new HashMap<>();
        double varianceSum = 0.0;
        int varianceCount = 0;

        for(TunerChannel channel: channels)
        {
            if(departed.contains(channel))
            {
                continue;
            }

            List<Double> values = estimateDbs.get(channel);

            if(estimates == ESTIMATES_PER_STEP && values != null && values.size() == estimates)
            {
                double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN);
                ratios.put(channel, mean);

                //Standard error of the mean, from the sample variance of the estimates
                if(values.size() > 1)
                {
                    double squares = 0.0;

                    for(double value: values)
                    {
                        squares += (value - mean) * (value - mean);
                    }

                    varianceSum += squares / (values.size() - 1) / values.size();
                    varianceCount++;
                }
            }
            else
            {
                ratios.put(channel, Double.NaN);
            }
        }

        double uncertainty = varianceCount > 0 ? Math.sqrt(varianceSum / varianceCount) : Double.NaN;
        boolean overloaded = (Double.isFinite(peak) && peak >= PEAK_LIMIT) ||
            mGainLadder.getOverloadCount() != overloadCount;
        StepMeasurement measurement = new StepMeasurement(step, ratios, peak, overloaded, uncertainty);
        mProgressListener.accept(describe(measurement));
        return measurement;
    }

    /**
     * Frequency list of the channels, e.g. "152.9675 MHz" or "2 channels (851.0125, 852.5000 MHz)".
     */
    static String describe(Collection<TunerChannel> channels)
    {
        StringBuilder sb = new StringBuilder();

        for(TunerChannel channel: new TreeSet<>(channels))
        {
            sb.append(sb.isEmpty() ? "" : ", ").append(String.format("%.4f", channel.getFrequency() / 1E6));
        }

        return channels.size() == 1 ? sb + " MHz" : channels.size() + " channels (" + sb + " MHz)";
    }

    /**
     * Progress message for a measurement.
     */
    private String describe(StepMeasurement measurement)
    {
        double worst = getWorstRatio(measurement, new LinkedHashSet<>(measurement.ratios().keySet()));
        StringBuilder sb = new StringBuilder();
        sb.append("Step ").append(measurement.step() + 1).append(" of ").append(mGainLadder.getStepCount())
            .append(" (").append(mGainLadder.getStepLabel(measurement.step())).append("): ");
        sb.append(Double.isFinite(worst) ? String.format("(S+N)/N %.1f dB", worst) : "(S+N)/N --");

        if(Double.isFinite(measurement.peak()))
        {
            sb.append(String.format(", peak %.1f dBFS", 20.0 * Math.log10(Math.max(measurement.peak(), 1E-6))));
        }

        if(measurement.overloaded())
        {
            sb.append(", overload");
        }

        return sb.toString();
    }

    private void checkCancelled() throws CancelledException
    {
        if(mCancelled)
        {
            throw new CancelledException();
        }
    }

    private void sleep(long milliseconds) throws CancelledException
    {
        try
        {
            Thread.sleep(milliseconds);
        }
        catch(InterruptedException ie)
        {
            Thread.currentThread().interrupt();
            throw new CancelledException();
        }

        checkCancelled();
    }
}
