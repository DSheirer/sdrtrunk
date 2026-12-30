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

import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Omni-decoder: identifies the signal in a channel by testing it against every supported protocol and measuring its
 * characteristics.
 *
 * The analyzer first finds the signal in the channel's spectrum (SignalCenterer) and shifts it to the center of the
 * channel.  The samples received while it searches are kept, and replayed once it has centered the signal, so that no
 * signal is lost.  It then sends the centered samples to every candidate decoder (CandidateFactory), and to an FM
 * demodulator whose 8 kHz audio feeds the audio based candidates, e.g. MPT-1327 and the squelch and signaling
 * decoders.  Signal heuristics (SignalHeuristics) measure the signal alongside the decoders.
 *
 * When no signal is found within the search time, the analyzer starts at the channel center and keeps searching.  When
 * a signal appears later, e.g. a conventional repeater keys up, it centers the signal and restarts the candidates once.
 *
 * The analyzer has no user interface, tuner or recording dependencies, so a live tuner channel or a recording can feed
 * it.  It processes samples on the caller's thread, and publishes immutable snapshots of the analysis to the snapshot
 * listener from that thread.
 */
public class SignalAnalyzer implements Listener<ComplexSamples>
{
    /**
     * Least time spent finding the signal, so the spectrum shows an intermittent signal
     */
    public static final long MIN_ACQUIRE_MILLIS = 1000;
    /**
     * Most time spent finding the signal before the analysis starts at the channel center
     */
    public static final long MAX_ACQUIRE_MILLIS = 3000;
    /**
     * Interval between snapshots, in time of signal processed
     */
    public static final long SNAPSHOT_INTERVAL_MILLIS = 250;
    /**
     * Interval between searches for a signal after the analysis started without one
     */
    private static final long LATE_SEARCH_INTERVAL_MILLIS = 1000;
    /**
     * Share of the most valid messages below which a protocol's score is scaled down
     */
    private static final double RELATIVE_SHARE = 0.1;
    /**
     * Heuristic scores for a decisive modulation, and the score scale of a variant with the other modulation
     */
    private static final double MODULATION_LIKELY = 0.6;
    private static final double MODULATION_UNLIKELY = 0.3;
    private static final double OTHER_MODULATION_SCALE = 0.8;
    /**
     * Score of a digital protocol at which it rules out the FM audio candidates
     */
    private static final double DIGITAL_RULE_OUT_SCORE = 0.5;
    private static final double CONFIRMATION_SCORE = 0.95;

    private static final Set<String> P25 = Set.of("P25 Phase 1 C4FM", "P25 Phase 1 LSM", MixedP25.PHASE_TWO);

    public enum SnapshotMode
    {
        PERIODIC, FINAL_ONLY
    }

    private final SnapshotMode mSnapshotMode;
    private CandidateResult mPreviousBest;
    private final boolean mStaged;
    private String mPreviousProtocol;
    private final double mSampleRate;
    private final SignalCenterer mCenterer;
    private final List<ProtocolCandidate> mCandidates = new ArrayList<>();
    private final List<ComplexSamples> mAcquisitionBuffer = new ArrayList<>();
    private Listener<AnalysisSnapshot> mSnapshotListener;
    private volatile AnalysisSnapshot mSnapshot;
    private AnalysisState mState = AnalysisState.ACQUIRING;
    private SignalCenterer.Measurement mMeasurement = SignalCenterer.Measurement.NONE;
    private SignalHeuristics mHeuristics;
    private FMDemodulatorModule mFMDemodulator;
    private boolean mSignalCentered;
    private double mCenterOffset;
    private double mPhasorI = 1.0;
    private double mPhasorQ = 0.0;
    private double mRotationI = 1.0;
    private double mRotationQ = 0.0;
    private long mSampleCount;
    private long mNextSnapshotSample;
    private long mNextSearchSample;
    private String mMessage;
    private long mFrequency;
    private volatile WidebandSurvey.Result mWideband;

    /**
     * Constructs an instance
     * @param sampleRate of the channel samples
     * @param usableBandwidth in Hertz of the channel, centered, where the channel filter passes the signal
     */
    public SignalAnalyzer(double sampleRate, double usableBandwidth)
    {
        this(sampleRate, usableBandwidth, 0.0);
    }

    /**
     * Constructs an instance
     * @param sampleRate of the channel samples
     * @param usableBandwidth in Hertz of the channel, centered, where the channel filter passes the signal
     * @param searchLimit most distance in Hertz from the channel center to search for the signal, or 0 to search the
     * usable bandwidth
     */
    public SignalAnalyzer(double sampleRate, double usableBandwidth, double searchLimit)
    {
        this(sampleRate, usableBandwidth, searchLimit, false, SnapshotMode.PERIODIC);
    }

    /** Enables experimental staged identification for recorded surveys. */
    public SignalAnalyzer(double sampleRate, double usableBandwidth, boolean staged)
    {
        this(sampleRate, usableBandwidth, staged, SnapshotMode.PERIODIC);
    }

    /** Recorded chunks can skip periodic UI results without changing the decoder decision cadence. */
    public SignalAnalyzer(double sampleRate, double usableBandwidth, boolean staged, SnapshotMode mode)
    {
        this(sampleRate, usableBandwidth, 0.0, staged, mode);
    }

    /**
     * Constructs an instance for a recorded chunk
     * @param searchLimit most distance in Hertz from the channel center to search for the signal, or 0 to search the
     * usable bandwidth
     */
    public SignalAnalyzer(double sampleRate, double usableBandwidth, double searchLimit, boolean staged,
                          SnapshotMode mode)
    {
        mSnapshotMode = mode;
        mStaged = staged;
        mSampleRate = sampleRate;
        mCenterer = new SignalCenterer(sampleRate, usableBandwidth, searchLimit);
        mSnapshot = createSnapshot();
    }

    /** A recent observation on this channel can suggest a decoder, never its score or identifiers. */
    public void setPreviousProtocol(String protocol)
    {
        mPreviousProtocol = protocol;
    }

    /**
     * Sets the frequency being analyzed, for the frequency error heuristic
     * @param frequency in Hertz of the channel center, or 0 when it isn't known
     */
    public void setFrequency(long frequency)
    {
        mFrequency = frequency;
    }

    /**
     * Sets the survey of the wider spectrum around the frequency.  Safe to call from any thread.
     */
    public void setWideband(WidebandSurvey.Result wideband)
    {
        mWideband = wideband;
    }

    /**
     * Sample rate of the channel samples
     */
    public double getSampleRate()
    {
        return mSampleRate;
    }

    /**
     * Sets the listener to receive snapshots of the analysis, on the processing thread.
     */
    public void setSnapshotListener(Listener<AnalysisSnapshot> listener)
    {
        mSnapshotListener = listener;
    }

    /**
     * Latest snapshot of the analysis.  Safe to call from any thread.
     */
    public AnalysisSnapshot getSnapshot()
    {
        return mSnapshot;
    }

    /**
     * Current state
     */
    public AnalysisState getState()
    {
        return mState;
    }

    /**
     * Time of signal processed in milliseconds, measured by the sample count
     */
    public long getElapsedMillis()
    {
        return (long)(mSampleCount * 1000.0 / mSampleRate);
    }

    @Override
    public void receive(ComplexSamples samples)
    {
        if(mState == AnalysisState.COMPLETE || mState == AnalysisState.ERROR || samples == null)
        {
            return;
        }

        mSampleCount += samples.i().length;

        try
        {
            if(mState == AnalysisState.ACQUIRING)
            {
                acquire(samples);
            }
            else
            {
                if(!mSignalCentered)
                {
                    searchLate(samples);
                }

                if(mState == AnalysisState.ANALYZING)
                {
                    process(samples);
                }
            }
        }
        catch(Throwable t)
        {
            fail(t);
            return;
        }

        if(mSampleCount >= mNextSnapshotSample)
        {
            mNextSnapshotSample = mSampleCount + (long)(mSampleRate * SNAPSHOT_INTERVAL_MILLIS / 1000.0);
            if(mSnapshotMode == SnapshotMode.PERIODIC)
            {
                publish();
            }
            else if(mHeuristics != null)
            {
                mHeuristics.updateActivity();
            }

            //A single confirmed decoder and the HVD sync detector need no further pruning.
            if(mStaged && mSignalCentered && mCandidates.size() > 2)
            {
                CandidateResult best = mSnapshotMode == SnapshotMode.PERIODIC ? mSnapshot.getBestProtocol() :
                    MixedP25.best(rankedResults());

                if(confirmed(mPreviousBest, best))
                {
                    retainConfirmed(best.name());
                }

                mPreviousBest = best;
            }
        }
    }

    /** Keep collecting metadata, including both phases of P25. A credible rival prevents pruning. */
    private void retainConfirmed(String protocol)
    {
        Set<String> keep = P25.contains(protocol) ? P25 : Set.of(protocol);

        for(ProtocolCandidate candidate: mCandidates)
        {
            if(candidate.getGroup() == CandidateGroup.PROTOCOL && !keep.contains(candidate.getName()) &&
                candidate.getScore() >= DIGITAL_RULE_OUT_SCORE)
            {
                return;
            }
        }

        for(int index = mCandidates.size() - 1; index >= 0; index--)
        {
            if(!keep.contains(mCandidates.get(index).getName()) && !(mCandidates.get(index) instanceof HvdSmrCandidate))
            {
                mCandidates.remove(index).stop();
            }
        }
    }

    /** Require new messages and a stable protocol-specific identifier across consecutive observations. */
    static boolean confirmed(CandidateResult previous, CandidateResult current)
    {
        if(previous == null || current == null || !previous.name().equals(current.name()) ||
            !(previous.score() >= CONFIRMATION_SCORE && current.score() >= CONFIRMATION_SCORE) ||
            previous.status() != null || current.status() != null || current.validMessages() <= previous.validMessages())
        {
            return false;
        }

        return switch(current.name())
        {
            case CandidateFactory.DMR -> stable(previous, current, CandidateFactory.DMR_COLOR_CODE);
            case "NXDN48", "NXDN96", "NXDN Type-D" -> stable(previous, current, "RAN");
            case "TETRA", "TETRA DMO" -> stable(previous, current, CandidateFactory.TETRA_MCC) &&
                stable(previous, current, CandidateFactory.TETRA_MNC);
            default -> P25.contains(current.name()) && stable(previous, current, "NAC") &&
                MixedP25.compatible(previous.detailValues(), current.detailValues());
        };
    }

    private static boolean stable(CandidateResult previous, CandidateResult current, String key)
    {
        String value = current.detailValues().get(key);
        return value != null && !value.isBlank() && value.equals(previous.detailValues().get(key));
    }

    /**
     * Finds the signal, keeping the samples, then starts the analysis
     */
    private void acquire(ComplexSamples samples)
    {
        mCenterer.receive(samples);
        mAcquisitionBuffer.add(new ComplexSamples(samples.i().clone(), samples.q().clone(), samples.timestamp()));
        long elapsed = getElapsedMillis();

        if(elapsed >= MIN_ACQUIRE_MILLIS)
        {
            SignalCenterer.Measurement measurement = mCenterer.measure();

            if(measurement.signalFound() || elapsed >= MAX_ACQUIRE_MILLIS)
            {
                startAnalysis(measurement);
            }
        }
    }

    /**
     * Keeps searching for a signal after the analysis started without one, and centers it and restarts the analysis
     * when it appears.
     */
    private void searchLate(ComplexSamples samples)
    {
        mCenterer.receive(samples);

        if(mSampleCount >= mNextSearchSample)
        {
            mNextSearchSample = mSampleCount + (long)(mSampleRate * LATE_SEARCH_INTERVAL_MILLIS / 1000.0);
            SignalCenterer.Measurement measurement = mCenterer.measure();

            if(measurement.signalFound())
            {
                stopCandidates();
                startAnalysis(measurement);
            }
        }
    }

    /**
     * Centers the signal and starts the candidates and heuristics, then replays the samples kept while searching.
     */
    private void startAnalysis(SignalCenterer.Measurement measurement)
    {
        mPreviousBest = null;
        mMeasurement = measurement;
        mSignalCentered = measurement.signalFound();
        mCenterOffset = mSignalCentered ? measurement.centerOffset() : 0.0;
        mMessage = mSignalCentered ? null : "No signal found yet: analyzing at the channel center";
        double radians = -2.0 * Math.PI * mCenterOffset / mSampleRate;
        mRotationI = Math.cos(radians);
        mRotationQ = Math.sin(radians);
        mPhasorI = 1.0;
        mPhasorQ = 0.0;

        mHeuristics = new SignalHeuristics(mSampleRate, measurement);
        mFMDemodulator = new FMDemodulatorModule(FMDemodulatorModule.DEFAULT_CHANNEL_BANDWIDTH);
        mFMDemodulator.setBufferListener(this::receiveAudio);
        mFMDemodulator.getSourceEventListener().receive(SourceEvent.sampleRateChange(mSampleRate));

        mCandidates.clear();
        mState = AnalysisState.ANALYZING;
        List<ProtocolCandidate> candidates = CandidateFactory.create();

        if(mStaged && mSignalCentered && !mAcquisitionBuffer.isEmpty())
        {
            stage(candidates);
        }
        else
        {
            mCandidates.addAll(candidates);
            mCandidates.forEach(candidate -> candidate.start(mSampleRate));
            mAcquisitionBuffer.forEach(this::process);
        }

        mAcquisitionBuffer.clear();
        mNextSearchSample = mSampleCount;

        if(!mSignalCentered)
        {
            //Keep the spectrum to look for a signal that appears later
            mNextSearchSample = mSampleCount + (long)(mSampleRate * LATE_SEARCH_INTERVAL_MILLIS / 1000.0);
        }
    }

    /**
     * Center the acquisition once. Only baseband decoders run in the first stage, so retain audio
     * for deferred decoders. Keep factory order for scoring ties on fallback.
     */
    private void stage(List<ProtocolCandidate> candidates)
    {
        mAcquisitionBuffer.replaceAll(this::shift);
        //Voice measurements gate audio using the previous IQ block, as in process().
        List<float[]> audioBlocks = new ArrayList<>();
        mFMDemodulator.setBufferListener(audio ->
        {
            mHeuristics.receiveAudio(audio);
            audioBlocks.add(audio.clone());
        });

        for(ComplexSamples samples: mAcquisitionBuffer)
        {
            mFMDemodulator.receive(samples);
            mHeuristics.receive(samples);
        }

        mFMDemodulator.setBufferListener(this::receiveAudio);
        Set<String> first = prioritize(firstStage(mHeuristics.getBaudRate(), mHeuristics.getResults()),
            mPreviousProtocol);

        //HVD framing can compete with P25 or DMR late in a recording. Keep its sync detector
        //throughout, but do not let a framing match alone suppress full protocol decoders.
        for(ProtocolCandidate candidate: candidates)
        {
            if(first.contains(candidate.getName()) || candidate instanceof HvdSmrCandidate)
            {
                mCandidates.add(candidate);
                candidate.start(mSampleRate);
                mAcquisitionBuffer.forEach(candidate::receive);
            }
        }

        //Require strong absolute evidence before excluding competitors from relative scoring.
        if(mCandidates.stream().noneMatch(candidate -> !(candidate instanceof HvdSmrCandidate) &&
            candidate.getScore() >= CONFIRMATION_SCORE &&
            candidate.getResult().validMessages() >= 5))
        {
            mCandidates.clear();
            mCandidates.addAll(candidates);

            for(ProtocolCandidate candidate: candidates)
            {
                if(!first.contains(candidate.getName()) && !(candidate instanceof HvdSmrCandidate))
                {
                    candidate.start(mSampleRate);
                    mAcquisitionBuffer.forEach(candidate::receive);
                    audioBlocks.forEach(candidate::receiveAudio);
                }
            }
        }
    }

    /** Add a prior candidate only when the current modulation did not select a specific group. */
    static Set<String> prioritize(Set<String> first, String previous)
    {
        if(previous == null || !first.equals(Set.of(CandidateFactory.DMR)))
        {
            return first;
        }

        if(P25.contains(previous))
        {
            return Set.of(CandidateFactory.DMR, "P25 Phase 1 C4FM", "P25 Phase 1 LSM", MixedP25.PHASE_TWO);
        }

        return switch(previous)
        {
            case "NXDN48", "NXDN96", "NXDN Type-D", "TETRA", "TETRA DMO" -> Set.of(CandidateFactory.DMR, previous);
            default -> first;
        };
    }

    static Set<String> firstStage(double baud, List<HeuristicResult> results)
    {
        double fsk = 0;
        double psk = 0;
        double bauded = 0;

        for(HeuristicResult result: results)
        {
            switch(result.heuristic())
            {
                case FSK -> fsk = result.score();
                case PSK -> psk = result.score();
                case BAUDED -> bauded = result.score();
            }
        }

        if(bauded >= 0.8)
        {
            if(fsk >= MODULATION_LIKELY && psk <= MODULATION_UNLIKELY)
            {
                if(baud == 2400)
                {
                    return Set.of("NXDN48", "NXDN Type-D", "dPMR");
                }
                if(baud == 4800)
                {
                    return Set.of(CandidateFactory.DMR, "NXDN96", "YSF", "M17", "P25 Phase 1 C4FM", "P25 Phase 1 LSM",
                        "P25 Phase 2");
                }
            }
            else if(psk >= MODULATION_LIKELY && fsk <= MODULATION_UNLIKELY)
            {
                if(baud == 4800 || baud == 6000)
                {
                    return P25;
                }
                if(baud == 18000)
                {
                    return Set.of("TETRA", "TETRA DMO");
                }
            }
        }

        //A weak or missing baud line can still accompany sustained DMR sync. Try the decoder
        //on the buffered prefix before starting the rest. The same confirmation gate applies.
        return Set.of(CandidateFactory.DMR);
    }

    /**
     * Shifts the samples by the center offset and sends them to the candidates, demodulator and heuristics.
     */
    private void process(ComplexSamples samples)
    {
        ComplexSamples centered = shift(samples);

        for(ProtocolCandidate candidate: mCandidates)
        {
            candidate.receive(centered);
        }

        mFMDemodulator.receive(centered);
        mHeuristics.receive(centered);
    }

    /**
     * Distributes the FM demodulated audio to the audio candidates and heuristics
     */
    private void receiveAudio(float[] audio)
    {
        for(ProtocolCandidate candidate: mCandidates)
        {
            candidate.receiveAudio(audio);
        }

        mHeuristics.receiveAudio(audio);
    }

    /**
     * Mixes the samples down by the center offset, into new arrays since the decoders may keep a reference.
     */
    private ComplexSamples shift(ComplexSamples samples)
    {
        float[] i = samples.i();
        float[] q = samples.q();

        if(mCenterOffset == 0.0)
        {
            return samples;
        }

        float[] shiftedI = new float[i.length];
        float[] shiftedQ = new float[q.length];

        for(int x = 0; x < i.length; x++)
        {
            shiftedI[x] = (float)(i[x] * mPhasorI - q[x] * mPhasorQ);
            shiftedQ[x] = (float)(i[x] * mPhasorQ + q[x] * mPhasorI);
            double nextI = mPhasorI * mRotationI - mPhasorQ * mRotationQ;
            double nextQ = mPhasorI * mRotationQ + mPhasorQ * mRotationI;
            mPhasorI = nextI;
            mPhasorQ = nextQ;
        }

        //Keep the phasor's magnitude at one
        double magnitude = Math.sqrt(mPhasorI * mPhasorI + mPhasorQ * mPhasorQ);
        mPhasorI /= magnitude;
        mPhasorQ /= magnitude;
        return new ComplexSamples(shiftedI, shiftedQ, samples.timestamp());
    }

    /**
     * Ends the analysis: stops the decoders and publishes the final snapshot.  Further samples are ignored.
     */
    public void complete()
    {
        if(mState == AnalysisState.COMPLETE || mState == AnalysisState.ERROR)
        {
            return;
        }

        if(mState == AnalysisState.ACQUIRING)
        {
            //A short recording can end before the search times out. A signal filling the channel
            //can still be identified at the tuned frequency, just as on timeout during live analysis.
            if(getElapsedMillis() >= MIN_ACQUIRE_MILLIS)
            {
                try
                {
                    startAnalysis(mCenterer.measure());
                }
                catch(Throwable t)
                {
                    fail(t);
                    return;
                }
            }
            else
            {
                mMessage = "Stopped before a signal was found";
            }
        }

        stopCandidates();
        mState = AnalysisState.COMPLETE;
        publish();
    }

    private void fail(Throwable t)
    {
        mState = AnalysisState.ERROR;
        mMessage = "Analysis error: " + t.getMessage();
        stopCandidates();
        publish();
    }

    private void stopCandidates()
    {
        for(ProtocolCandidate candidate: mCandidates)
        {
            candidate.stop();
        }
    }

    /**
     * Builds and publishes a snapshot
     */
    private void publish()
    {
        mSnapshot = createSnapshot();

        if(mSnapshotListener != null)
        {
            mSnapshotListener.receive(mSnapshot);
        }
    }

    /**
     * Results of the candidates, with their scores adjusted against each other:
     * <ul>
     * <li>A protocol with fewer than 10% of the valid messages of the protocol with the most is scaled down in
     * proportion, since a signal carries one protocol and the occasional false decodes of the others don't make
     * them likely.  Variants that decode the same signal, e.g. P25 C4FM and LSM, keep similar counts and scores.</li>
     * <li>A digital protocol that demodulates the signal itself, once it's likely, rules out the candidates that
     * decode FM audio: squelch tones, in-band signaling and the FM audio protocols can't ride on a digital signal,
     * and their decoders find false tones and messages in its audio.  They're scaled by the chance that the digital
     * protocol is wrong.</li>
     * </ul>
     */
    private List<CandidateResult> scoreAgainstEachOther()
    {
        //Modem evidence counts time windows, not decoded messages. Compare like counts and give
        //a confirmed protocol (e.g. MPT-1327 on 1200 baud FFSK) priority over its waveform.
        int mostValid = 0;
        int mostWindows = 0;
        boolean phaseOne = false;
        boolean phaseTwo = false;

        for(ProtocolCandidate candidate: mCandidates)
        {
            if(candidate.getGroup() == CandidateGroup.PROTOCOL)
            {
                int count = candidate.getResult().validMessages();
                if(candidate.getScore() >= 0.8)
                {
                    phaseOne |= MixedP25.isPhaseOne(candidate.getName());
                    phaseTwo |= MixedP25.PHASE_TWO.equals(candidate.getName());
                }

                if(candidate instanceof AFSKCandidate)
                {
                    mostWindows = Math.max(mostWindows, count);
                }
                else
                {
                    mostValid = Math.max(mostValid, count);
                }
            }
        }

        List<CandidateResult> results = new ArrayList<>();
        CandidateResult bestBaseband = null;
        double protocolScore = 0;

        for(ProtocolCandidate candidate: mCandidates)
        {
            CandidateResult result = candidate.getResult();

            int maximum = candidate instanceof AFSKCandidate ? mostWindows : mostValid;

            if(candidate.getGroup() == CandidateGroup.PROTOCOL && maximum > 0)
            {
                double share = (double)result.validMessages() / maximum;

                //The two phases share a frequency but can occupy very different fractions of the observation.
                if(share < RELATIVE_SHARE && !(phaseOne && phaseTwo && result.score() >= 0.8 &&
                    MixedP25.isSinglePhase(result.name())))
                {
                    result = withScore(result, result.score() * share / RELATIVE_SHARE, result.details());
                }
            }

            if(candidate.getGroup() == CandidateGroup.PROTOCOL && !(candidate instanceof AFSKCandidate))
            {
                protocolScore = Math.max(protocolScore, result.score());
            }

            if(candidate.isBaseband() && (bestBaseband == null || result.score() > bestBaseband.score()))
            {
                bestBaseband = result;
            }

            results.add(result);
        }

        preferModulation(results);

        if(protocolScore >= DIGITAL_RULE_OUT_SCORE)
        {
            for(int x = 0; x < results.size(); x++)
            {
                if(mCandidates.get(x) instanceof AFSKCandidate && results.get(x).score() > 0)
                {
                    CandidateResult result = results.get(x);
                    results.set(x, withScore(result, result.score() * (1.0 - protocolScore), result.details()));
                }
                else if(bestBaseband != null && bestBaseband.score() >= DIGITAL_RULE_OUT_SCORE &&
                    !mCandidates.get(x).isBaseband() && results.get(x).score() > 0)
                {
                    CandidateResult result = results.get(x);
                    results.set(x, withScore(result, result.score() * (1.0 - bestBaseband.score()),
                        "Ruled out by " + bestBaseband.name()));
                }
            }
        }

        return results;
    }

    /**
     * Lowers the scores of modulation variants (see ProtocolCandidate.setVariant()) whose modulation the heuristics
     * rule out when another variant of the protocol also decodes the signal, so the variant with the signal's
     * modulation ranks first.  The heuristics must be decisive: one of FSK and PSK likely and the other unlikely.
     */
    private void preferModulation(List<CandidateResult> results)
    {
        if(mHeuristics == null)
        {
            return;
        }

        double fsk = 0.0;
        double psk = 0.0;

        for(HeuristicResult heuristic: mHeuristics.getResults())
        {
            if(heuristic.heuristic() == HeuristicResult.Heuristic.FSK)
            {
                fsk = heuristic.score();
            }
            else if(heuristic.heuristic() == HeuristicResult.Heuristic.PSK)
            {
                psk = heuristic.score();
            }
        }

        HeuristicResult.Heuristic modulation;

        if(fsk >= MODULATION_LIKELY && psk <= MODULATION_UNLIKELY)
        {
            modulation = HeuristicResult.Heuristic.FSK;
        }
        else if(psk >= MODULATION_LIKELY && fsk <= MODULATION_UNLIKELY)
        {
            modulation = HeuristicResult.Heuristic.PSK;
        }
        else
        {
            return;
        }

        for(int x = 0; x < results.size(); x++)
        {
            ProtocolCandidate candidate = mCandidates.get(x);

            if(candidate.getFamily() == null || candidate.getModulation() == modulation ||
                results.get(x).score() < DIGITAL_RULE_OUT_SCORE)
            {
                continue;
            }

            for(int y = 0; y < results.size(); y++)
            {
                ProtocolCandidate other = mCandidates.get(y);

                if(y != x && candidate.getFamily().equals(other.getFamily()) && other.getModulation() == modulation &&
                    results.get(y).score() >= DIGITAL_RULE_OUT_SCORE)
                {
                    CandidateResult result = results.get(x);
                    results.set(x, withScore(result, result.score() * OTHER_MODULATION_SCALE, "Also decodes, but " +
                        "the signal is " + modulation.name() + ": " + other.getName()));
                    break;
                }
            }
        }
    }

    /**
     * Copy of the result with the score and details
     */
    private static CandidateResult withScore(CandidateResult result, double score, String details)
    {
        return new CandidateResult(result.name(), result.group(), score, result.validMessages(),
            result.invalidMessages(), details, result.status(), result.detailValues(), result.opcodes());
    }

    /**
     * Channel frequency of the signal: the measured carrier, or the centered signal before the carrier is measured,
     * snapped to the channel raster.  A signal that fills the channel, e.g. TETRA, isn't measured, so it's the analyzed
     * frequency.  0 when the analyzed frequency isn't known.
     */
    private long getChannelFrequency()
    {
        if(mFrequency <= 0)
        {
            return 0;
        }

        double carrierOffset = mHeuristics != null ? mHeuristics.getCarrierOffset() : Double.NaN;
        return SignalHeuristics.getChannelFrequency(mFrequency, Double.isNaN(carrierOffset) ? mCenterOffset :
            carrierOffset);
    }

    private List<CandidateResult> rankedResults()
    {
        List<CandidateResult> results = scoreAgainstEachOther();

        //Highest score first, keeping the factory order for equal scores
        results.sort(Comparator.comparingDouble(CandidateResult::score).reversed());

        return results;
    }

    private AnalysisSnapshot createSnapshot()
    {
        List<CandidateResult> results = rankedResults();
        CandidateResult protocol = MixedP25.best(results);
        List<HeuristicResult> heuristics = mHeuristics != null ? mHeuristics.getResults(
            new SignalHeuristics.Context(mCenterOffset, mFrequency, mWideband, protocol)) : Collections.emptyList();
        SignalCenterer.Measurement measurement = mState == AnalysisState.ACQUIRING ? mCenterer.measure() :
            mMeasurement;
        String message = mMessage;
        if(mState != AnalysisState.ERROR && protocol != null && protocol.score() >= 0.8)
        {
            message = null;
        }
        return new AnalysisSnapshot(mState, getElapsedMillis(), mCenterOffset,
            measurement.signalFound() ? measurement.bandwidth() : 0.0,
            measurement.signalFound() ? measurement.snr() : Double.NaN, List.copyOf(results),
            List.copyOf(heuristics), message, getChannelFrequency());
    }
}
