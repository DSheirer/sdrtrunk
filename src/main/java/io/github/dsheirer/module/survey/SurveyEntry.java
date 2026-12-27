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
import io.github.dsheirer.module.analyze.OpcodeCount;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One signal found by a survey: where and how often it was active, and what it is.  Changed only through the survey
 * model, which owns the lock.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SurveyEntry
{
    private int mId;
    private long mFrequency;
    private double mBandwidth;
    private double mSearchBandwidth;
    private long mFirstSeen;
    private long mLastSeen;
    private int mObservations;
    private long mActiveMillis;
    private long mObservedMillis;
    private double mPeakSnrDb = Double.NaN;
    private Status mStatus = Status.DETECTED;
    private String mProtocol;
    private double mConfidence;
    private String mChannelType;
    private String mVendors;
    private Map<String,String> mDetails = new LinkedHashMap<>();
    private List<String> mSignaling = new ArrayList<>();
    private List<String> mHeuristics = new ArrayList<>();
    private int mAnalyses;
    private int mMissedAnalyses;
    private long mLastAnalyzed;
    private List<SurveyRecording> mRecordings = new ArrayList<>();
    private List<OpcodeCount> mOpcodes = new ArrayList<>();
    private boolean mOpcodeInventory;
    private List<SurveyEvidence> mEvidence = new ArrayList<>();

    public SurveyEntry()
    {
    }

    /**
     * Copy constructor, for snapshots handed to listeners
     */
    public SurveyEntry(SurveyEntry other)
    {
        mId = other.mId;
        mFrequency = other.mFrequency;
        mBandwidth = other.mBandwidth;
        mSearchBandwidth = other.mSearchBandwidth;
        mFirstSeen = other.mFirstSeen;
        mLastSeen = other.mLastSeen;
        mObservations = other.mObservations;
        mActiveMillis = other.mActiveMillis;
        mObservedMillis = other.mObservedMillis;
        mPeakSnrDb = other.mPeakSnrDb;
        mStatus = other.mStatus;
        mProtocol = other.mProtocol;
        mConfidence = other.mConfidence;
        mChannelType = other.mChannelType;
        mVendors = other.mVendors;
        mDetails = new LinkedHashMap<>(other.mDetails);
        mSignaling = new ArrayList<>(other.mSignaling);
        mHeuristics = new ArrayList<>(other.mHeuristics);
        mAnalyses = other.mAnalyses;
        mMissedAnalyses = other.mMissedAnalyses;
        mLastAnalyzed = other.mLastAnalyzed;
        mRecordings = new ArrayList<>(other.mRecordings);
        mOpcodes = new ArrayList<>(other.mOpcodes);
        mOpcodeInventory = other.mOpcodeInventory;
        other.mEvidence.forEach(evidence -> mEvidence.add(new SurveyEvidence(evidence)));
    }

    /**
     * Identifier of the entry, unique within its survey
     */
    public int getId()
    {
        return mId;
    }

    public void setId(int id)
    {
        mId = id;
    }

    /**
     * Center frequency in Hertz: the detected center, and the analyzed channel frequency once analyzed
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
     * Occupied bandwidth in Hertz
     */
    public double getBandwidth()
    {
        return mBandwidth;
    }

    public void setBandwidth(double bandwidth)
    {
        mBandwidth = bandwidth;
    }

    /**
     * Width in Hertz around the entry's frequency where its signal is, or 0 when it isn't limited.  A signal found beside
     * identified signals in a wider detection is in the gap between them: an analysis that finds a signal outside the
     * gap found one of its stronger neighbors instead, and doesn't count, and its analyses don't retry centered on
     * channels outside the gap.
     */
    public double getSearchBandwidth()
    {
        return mSearchBandwidth;
    }

    public void setSearchBandwidth(double searchBandwidth)
    {
        mSearchBandwidth = searchBandwidth;
    }

    /**
     * Time the signal was first seen, in milliseconds since the epoch
     */
    public long getFirstSeen()
    {
        return mFirstSeen;
    }

    public void setFirstSeen(long firstSeen)
    {
        mFirstSeen = firstSeen;
    }

    /**
     * Time the signal was last seen, in milliseconds since the epoch
     */
    public long getLastSeen()
    {
        return mLastSeen;
    }

    public void setLastSeen(long lastSeen)
    {
        mLastSeen = lastSeen;
    }

    /**
     * Number of dwells that saw the signal
     */
    public int getObservations()
    {
        return mObservations;
    }

    public void setObservations(int observations)
    {
        mObservations = observations;
    }

    /**
     * Time the signal was active across all dwells that covered its frequency, in milliseconds
     */
    public long getActiveMillis()
    {
        return mActiveMillis;
    }

    public void setActiveMillis(long activeMillis)
    {
        mActiveMillis = activeMillis;
    }

    /**
     * Time of all dwells that covered the signal's frequency, in milliseconds
     */
    public long getObservedMillis()
    {
        return mObservedMillis;
    }

    public void setObservedMillis(long observedMillis)
    {
        mObservedMillis = observedMillis;
    }

    /**
     * Share of the observed time that the signal was active, 0.0 to 1.0
     */
    @JsonIgnore
    public double getDutyCycle()
    {
        return mObservedMillis > 0 ? Math.min(1.0, (double)mActiveMillis / mObservedMillis) : 0.0;
    }

    /**
     * Highest signal to noise ratio seen, in dB per detector bin
     */
    public double getPeakSnrDb()
    {
        return mPeakSnrDb;
    }

    public void setPeakSnrDb(double peakSnrDb)
    {
        mPeakSnrDb = peakSnrDb;
    }

    /**
     * Identification status
     */
    public Status getStatus()
    {
        return mStatus;
    }

    public void setStatus(Status status)
    {
        mStatus = status != null ? status : Status.DETECTED;
    }

    /**
     * Protocol or signal class, e.g. "DMR" or "Analog FM", or null before analysis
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
     * Score of the protocol, 0.0 to 1.0
     */
    public double getConfidence()
    {
        return mConfidence;
    }

    public void setConfidence(double confidence)
    {
        mConfidence = confidence;
    }

    /**
     * Role of the channel, e.g. Control, Traffic, Voice or Repeater, or null when not known
     */
    public String getChannelType()
    {
        return mChannelType;
    }

    public void setChannelType(String channelType)
    {
        mChannelType = channelType;
    }

    /**
     * Most frequent non-standard vendors seen in the messages, comma separated, or null
     */
    public String getVendors()
    {
        return mVendors;
    }

    public void setVendors(String vendors)
    {
        mVendors = vendors;
    }

    /**
     * System details by label, e.g. WACN, System, Site, NAC, Color Code
     */
    public Map<String,String> getDetails()
    {
        return mDetails;
    }

    public void setDetails(Map<String,String> details)
    {
        mDetails = details != null ? new LinkedHashMap<>(details) : new LinkedHashMap<>();
    }

    /**
     * Squelch and in-band signaling found on the signal, e.g. "CTCSS 127.3"
     */
    public List<String> getSignaling()
    {
        return mSignaling;
    }

    public void setSignaling(List<String> signaling)
    {
        mSignaling = signaling != null ? new ArrayList<>(signaling) : new ArrayList<>();
    }

    /**
     * Signal analysis heuristics, e.g. "FSK: 4 level", from the latest analysis
     */
    public List<String> getHeuristics()
    {
        return mHeuristics;
    }

    public void setHeuristics(List<String> heuristics)
    {
        mHeuristics = heuristics != null ? new ArrayList<>(heuristics) : new ArrayList<>();
    }

    /**
     * Analyses that found the signal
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
     * Analyses that didn't find the signal, e.g. an intermittent signal that was off at the time
     */
    public int getMissedAnalyses()
    {
        return mMissedAnalyses;
    }

    public void setMissedAnalyses(int missedAnalyses)
    {
        mMissedAnalyses = missedAnalyses;
    }

    /**
     * Time of the latest analysis, in milliseconds since the epoch, or 0
     */
    public long getLastAnalyzed()
    {
        return mLastAnalyzed;
    }

    public void setLastAnalyzed(long lastAnalyzed)
    {
        mLastAnalyzed = lastAnalyzed;
    }

    /**
     * Recordings of the signal, with paths relative to the survey folder
     */
    public List<SurveyRecording> getRecordings()
    {
        return mRecordings;
    }

    public void setRecordings(List<SurveyRecording> recordings)
    {
        mRecordings = recordings != null ? new ArrayList<>(recordings) : new ArrayList<>();
    }

    /**
     * Details as one line, e.g. "WACN BEE00 · System 1A2 · Site 3"
     */
    /**
     * Opcode inventory: counts of the vendor-specific opcodes, and the standard opcodes that the decoder doesn't
     * recognize, in the signal's valid messages, largest count first.  Empty unless the survey takes an inventory.
     */
    public List<OpcodeCount> getOpcodes()
    {
        return mOpcodes;
    }

    public void setOpcodes(List<OpcodeCount> opcodes)
    {
        mOpcodes = opcodes != null ? new ArrayList<>(opcodes) : new ArrayList<>();
    }

    /**
     * Indicates if an analysis took the signal's opcode inventory, so that no opcode counts means none were seen
     */
    public boolean isOpcodeInventory()
    {
        return mOpcodeInventory;
    }

    public void setOpcodeInventory(boolean opcodeInventory)
    {
        mOpcodeInventory = opcodeInventory;
    }

    /**
     * Evidence for protocols from the analyses that didn't identify the signal
     */
    public List<SurveyEvidence> getEvidence()
    {
        return mEvidence;
    }

    public void setEvidence(List<SurveyEvidence> evidence)
    {
        mEvidence = evidence != null ? new ArrayList<>(evidence) : new ArrayList<>();
    }

    @JsonIgnore
    public String getDetailsText()
    {
        List<String> parts = new ArrayList<>();

        for(Map.Entry<String,String> entry: mDetails.entrySet())
        {
            parts.add(entry.getValue().startsWith(entry.getKey()) ? entry.getValue() :
                entry.getKey() + (SurveyFingerprint.SIGNAL_DETAIL.equals(entry.getKey()) ? ": " : " ") +
                    entry.getValue());
        }

        parts.addAll(mSignaling);

        return String.join(" · ", parts);
    }

    /**
     * Identification status of an entry
     */
    public enum Status
    {
        DETECTED("Detected"),
        ANALYZING("Analyzing"),
        IDENTIFIED("Identified"),
        POSSIBLE("Possible"),
        UNIDENTIFIED("Unidentified");

        private final String mLabel;

        Status(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }
}
