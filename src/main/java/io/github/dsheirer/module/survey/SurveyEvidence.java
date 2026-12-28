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

package io.github.dsheirer.module.survey;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evidence for a protocol that the analyses of a signal found so far, when none of them was enough to identify the
 * signal.
 *
 * A protocol's score is one less the doubt that its valid messages leave, and each message takes away the same share of
 * the doubt.  So the doubts of analyses of different samples multiply: the combined score is the score of one analysis
 * that decoded all the messages.  As in one analysis, it's reduced when few of the messages were valid.
 *
 * Evidence counts for less as it ages, and starts over when the signal's frequency or identity, e.g. its NAC, changes.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SurveyEvidence
{
    /**
     * Least score of an analysis that counts: less is a stray message
     */
    static final double MINIMUM_SCORE = 0.1;
    /**
     * Evidence that makes it worth trying to identify the signal more often
     */
    static final double PROMISING_SCORE = 0.2;
    /**
     * Age at which evidence counts half
     */
    static final long HALF_LIFE_MILLIS = 15 * 60_000;
    /**
     * Farthest that two analyses measure the frequency of the same signal apart
     */
    private static final long FREQUENCY_TOLERANCE_HZ = 2_500;
    /**
     * Valid share of the messages at or above which the score isn't reduced, as in the signal analyzer
     */
    private static final double FULL_VALID_SHARE = 0.5;
    private static final double MINIMUM_DOUBT = 1E-6;
    /**
     * Details that tell one system or user from another on the same frequency
     */
    private static final List<String> IDENTITY = List.of("NAC", "WACN", "System", "Network", "Site", "DCC", "RAN",
        "CAN", "Area");

    private String mProtocol;
    private double mDoubt = 1.0;
    private double mValidMessages;
    private double mInvalidMessages;
    private int mAnalyses;
    private long mFrequency;
    private long mStart;
    private long mEnd;
    private Map<String,String> mDetails = new LinkedHashMap<>();

    public SurveyEvidence()
    {
    }

    /**
     * Copy constructor
     */
    public SurveyEvidence(SurveyEvidence other)
    {
        mProtocol = other.mProtocol;
        mDoubt = other.mDoubt;
        mValidMessages = other.mValidMessages;
        mInvalidMessages = other.mInvalidMessages;
        mAnalyses = other.mAnalyses;
        mFrequency = other.mFrequency;
        mStart = other.mStart;
        mEnd = other.mEnd;
        mDetails = new LinkedHashMap<>(other.mDetails);
    }

    /**
     * Evidence of one analysis
     */
    private SurveyEvidence(CandidateResult result, long frequency, long start, long end)
    {
        mProtocol = result.name();
        mValidMessages = result.validMessages();
        mInvalidMessages = result.invalidMessages();
        mDoubt = Math.max(MINIMUM_DOUBT, 1.0 - Math.min(1.0, result.score() / getValidity()));
        mAnalyses = 1;
        mFrequency = frequency;
        mStart = start;
        mEnd = end;
        mDetails = new LinkedHashMap<>(result.detailValues());
    }

    /**
     * Adds the evidence of an analysis to the entry's evidence, and gives the analysis with the scores and details of
     * its protocols combined with the evidence from before.  The analysis of an entry that is identified already is
     * returned as it is, and so is one of samples that were analyzed before.
     * @param entry of the signal
     * @param snapshot of the analysis
     * @param start time of the first sample analyzed, in milliseconds since the epoch
     * @param durationMillis of the samples analyzed
     */
    static AnalysisSnapshot accumulate(SurveyEntry entry, AnalysisSnapshot snapshot, long start, long durationMillis)
    {
        if(entry.getProtocol() != null && !SurveyFingerprint.isDescription(entry.getProtocol()) &&
           entry.getConfidence() >= SurveyFingerprint.IDENTIFIED_SCORE)
        {
            return snapshot;
        }

        long frequency = snapshot.channelFrequency() > 0 ? snapshot.channelFrequency() : entry.getFrequency();
        List<CandidateResult> candidates = new ArrayList<>();
        boolean changed = false;

        for(CandidateResult result: snapshot.candidates())
        {
            if(result.group() == CandidateGroup.PROTOCOL && result.validMessages() > 0 &&
               result.score() >= MINIMUM_SCORE && hasStrongChecks(result.name()))
            {
                SurveyEvidence evidence = new SurveyEvidence(result, frequency, start, start + durationMillis);
                SurveyEvidence previous = entry.getEvidence().stream()
                    .filter(e -> evidence.mProtocol.equals(e.mProtocol)).findFirst().orElse(null);

                if(previous != null && previous.overlaps(evidence))
                {
                    candidates.add(result);
                    continue;
                }

                if(previous != null)
                {
                    entry.getEvidence().remove(previous);

                    if(previous.isCompatible(evidence))
                    {
                        evidence.add(previous);
                        candidates.add(new CandidateResult(result.name(), result.group(),
                            Math.max(result.score(), evidence.getScore()), result.validMessages(),
                            result.invalidMessages(), result.details(), result.status(), evidence.mDetails,
                            result.opcodes()));
                        changed = true;
                        entry.getEvidence().add(evidence);
                        continue;
                    }
                }

                entry.getEvidence().add(evidence);
            }

            candidates.add(result);
        }

        if(!changed)
        {
            return snapshot;
        }

        candidates.sort(Comparator.comparingDouble(CandidateResult::score).reversed());
        return new AnalysisSnapshot(snapshot.state(), snapshot.elapsedMillis(), snapshot.centerOffset(),
            snapshot.occupiedBandwidth(), snapshot.snr(), candidates, snapshot.heuristics(), snapshot.message(),
            snapshot.channelFrequency());
    }

    /**
     * Indicates if the protocol's error checks are strong enough for messages to add up.  The protocols with data on FM
     * audio have weak checks, which voice passes now and then: a few such messages over several analyses of an analog
     * voice channel aren't evidence.
     */
    private static boolean hasStrongChecks(String protocol)
    {
        return !SurveyModel.FM_DATA_PROTOCOLS.contains(protocol) && !SurveyFingerprint.isFmData(protocol);
    }

    /**
     * Strongest evidence of the entry, or null
     */
    static SurveyEvidence getBest(SurveyEntry entry)
    {
        return entry.getEvidence().stream().max(Comparator.comparingDouble(SurveyEvidence::getScore)).orElse(null);
    }

    /**
     * Indicates if the entry has evidence of a protocol that is worth following up
     */
    static boolean isPromising(SurveyEntry entry)
    {
        SurveyEvidence best = getBest(entry);
        return best != null && best.getScore() >= PROMISING_SCORE;
    }

    /**
     * Merges the evidence of two entries that turned out to be the same signal.  Evidence from the same time may be
     * from the same transmission, so the stronger is kept.
     */
    static void merge(SurveyEntry kept, SurveyEntry other)
    {
        for(SurveyEvidence evidence: other.getEvidence())
        {
            SurveyEvidence existing = kept.getEvidence().stream()
                .filter(e -> evidence.mProtocol.equals(e.mProtocol)).findFirst().orElse(null);
            SurveyEvidence merged = new SurveyEvidence(evidence);

            if(existing != null)
            {
                if(existing.isCompatible(evidence) && !existing.overlaps(evidence))
                {
                    SurveyEvidence older = existing.mEnd <= evidence.mEnd ? existing : evidence;
                    merged = new SurveyEvidence(older == existing ? evidence : existing);
                    merged.add(older);
                }
                else if(existing.getScore() >= evidence.getScore())
                {
                    continue;
                }

                kept.getEvidence().remove(existing);
            }

            kept.getEvidence().add(merged);
        }
    }

    /**
     * Adds older evidence, which counts for less with its age
     */
    private void add(SurveyEvidence older)
    {
        double weight = Math.pow(0.5, (double)Math.max(0, mStart - older.mEnd) / HALF_LIFE_MILLIS);
        mDoubt = Math.max(MINIMUM_DOUBT, mDoubt * Math.pow(older.mDoubt, weight));
        mValidMessages += older.mValidMessages * weight;
        mInvalidMessages += older.mInvalidMessages * weight;
        mAnalyses += older.mAnalyses;
        mStart = Math.min(mStart, older.mStart);
        older.mDetails.forEach(mDetails::putIfAbsent);
    }

    /**
     * Indicates if samples of the other evidence may be among those of this one
     */
    private boolean overlaps(SurveyEvidence other)
    {
        return mStart < other.mEnd && other.mStart < mEnd;
    }

    /**
     * Indicates if the evidence can be from the same signal: the same frequency, and no conflicting identity
     */
    private boolean isCompatible(SurveyEvidence other)
    {
        if(Math.abs(mFrequency - other.mFrequency) > FREQUENCY_TOLERANCE_HZ)
        {
            return false;
        }

        for(String key: IDENTITY)
        {
            String value = mDetails.get(key);
            String otherValue = other.mDetails.get(key);

            if(value != null && otherValue != null && !value.equals(otherValue))
            {
                return false;
            }
        }

        return true;
    }

    /**
     * Combined score, from 0 to 1
     */
    @JsonIgnore
    public double getScore()
    {
        return (1.0 - mDoubt) * getValidity();
    }

    /**
     * Factor that reduces the score when few of the messages are valid
     */
    @JsonIgnore
    private double getValidity()
    {
        double total = mValidMessages + mInvalidMessages;
        return total > 0 ? Math.min(1.0, mValidMessages / total / FULL_VALID_SHARE) : 1.0;
    }

    /**
     * Summary for display, e.g. "DMR 45% from 2 analyses"
     */
    @Override
    public String toString()
    {
        return mProtocol + " " + Math.round(getScore() * 100) + "% from " + mAnalyses +
            (mAnalyses == 1 ? " analysis" : " analyses");
    }

    /**
     * Name of the protocol
     */
    public String getProtocol()
    {
        return mProtocol;
    }

    public void setProtocol(String protocol)
    {
        mProtocol = protocol;
    }

    /**
     * Doubt left by the valid messages, from 1 to 0
     */
    public double getDoubt()
    {
        return mDoubt;
    }

    public void setDoubt(double doubt)
    {
        mDoubt = doubt;
    }

    /**
     * Valid messages, the older ones counted for less
     */
    public double getValidMessages()
    {
        return mValidMessages;
    }

    public void setValidMessages(double validMessages)
    {
        mValidMessages = validMessages;
    }

    /**
     * Invalid messages, the older ones counted for less
     */
    public double getInvalidMessages()
    {
        return mInvalidMessages;
    }

    public void setInvalidMessages(double invalidMessages)
    {
        mInvalidMessages = invalidMessages;
    }

    /**
     * Number of analyses that found the evidence
     */
    public int getAnalyses()
    {
        return mAnalyses;
    }

    public void setAnalyses(int analyses)
    {
        mAnalyses = analyses;
    }

    /**
     * Frequency of the signal in Hertz
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    public void setFrequency(long frequency)
    {
        mFrequency = frequency;
    }

    /**
     * Time of the first sample analyzed, in milliseconds since the epoch
     */
    public long getStart()
    {
        return mStart;
    }

    public void setStart(long start)
    {
        mStart = start;
    }

    /**
     * Time of the last sample analyzed, in milliseconds since the epoch
     */
    public long getEnd()
    {
        return mEnd;
    }

    public void setEnd(long end)
    {
        mEnd = end;
    }

    /**
     * Details of the protocol's messages
     */
    public Map<String,String> getDetails()
    {
        return mDetails;
    }

    public void setDetails(Map<String,String> details)
    {
        mDetails = details != null ? new LinkedHashMap<>(details) : new LinkedHashMap<>();
    }
}
