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
import com.fasterxml.jackson.core.JsonProcessingException;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings of a survey run.  Saved with the results, so a reloaded survey shows how it was run.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SurveyConfiguration
{
    public static final int DEFAULT_DWELL_SECONDS = 30;
    public static final int DEFAULT_ANALYSIS_SECONDS = 10;
    public static final int DEFAULT_MAX_CONCURRENT_ANALYSES = 8;
    public static final int MAXIMUM_CONCURRENT_ANALYSES = 20;
    public static final int DEFAULT_MAX_CONCURRENT_CAPTURES = 32;
    public static final int MAXIMUM_CONCURRENT_CAPTURES = 256;
    public static final int DEFAULT_BASEBAND_SECONDS = 30;
    public static final int DEFAULT_MAX_DISK_MB = 2048;
    public static final int DEFAULT_MAX_VOICE_CHANNELS = 16;
    public static final int DEFAULT_MAX_WINDOW_MINUTES = 10;

    private String mName;
    private Source mSource = Source.LIVE;
    private String mTunerName;
    private String mRecordingPath;
    private boolean mIncludeSubfolders = true;
    private boolean mSkipSurveyed = true;
    private int mMaxWindowMinutes = DEFAULT_MAX_WINDOW_MINUTES;
    private List<FrequencyRange> mRanges = new ArrayList<>();
    private int mDwellSeconds = DEFAULT_DWELL_SECONDS;
    private double mThresholdDb = BandActivityDetector.DEFAULT_THRESHOLD_DB;
    private int mAnalysisSeconds = DEFAULT_ANALYSIS_SECONDS;
    private int mMaxConcurrentAnalyses = DEFAULT_MAX_CONCURRENT_ANALYSES;
    private int mMaxConcurrentCaptures = DEFAULT_MAX_CONCURRENT_CAPTURES;
    private RunMode mRunMode = RunMode.CONTINUOUS;
    private int mDurationMinutes = 60;
    private long mScheduleStart;
    private long mScheduleEnd;
    private boolean mKeepIdentifiedBaseband;
    private boolean mKeepUnknownBaseband = true;
    private int mBasebandSeconds = DEFAULT_BASEBAND_SECONDS;
    private boolean mVoiceRecording;
    private int mMaxVoiceChannels = DEFAULT_MAX_VOICE_CHANNELS;
    private int mMaxDiskMB = DEFAULT_MAX_DISK_MB;
    private boolean mAutoGain = true;
    private boolean mOpcodeInventory;
    private boolean mMultiPass = true;

    public SurveyConfiguration()
    {
    }

    /**
     * Configuration as JSON
     */
    public String toJson()
    {
        try
        {
            return SurveyResults.MAPPER.writeValueAsString(this);
        }
        catch(JsonProcessingException e)
        {
            throw new IllegalStateException("Unable to write survey configuration", e);
        }
    }

    /**
     * Configuration from JSON, or a default configuration when the JSON is null or can't be read
     */
    public static SurveyConfiguration fromJson(String json)
    {
        if(json != null && !json.isBlank())
        {
            try
            {
                return SurveyResults.MAPPER.readValue(json, SurveyConfiguration.class);
            }
            catch(JsonProcessingException e)
            {
                //Fall through to the default
            }
        }

        return new SurveyConfiguration();
    }

    /**
     * Independent copy
     */
    public SurveyConfiguration copy()
    {
        return fromJson(toJson());
    }

    /**
     * Optional name of the survey, used in its folder name
     */
    public String getName()
    {
        return mName;
    }

    public void setName(String name)
    {
        mName = name;
    }

    /**
     * Preferred name of the tuner that the survey reserves
     */
    /**
     * What the survey listens to: a live tuner, a baseband recording, or the baseband recordings in a folder
     */
    public Source getSource()
    {
        return mSource != null ? mSource : Source.LIVE;
    }

    public void setSource(Source source)
    {
        mSource = source;
    }

    /**
     * Baseband recording, or folder of baseband recordings, that a recording survey replays
     */
    public String getRecordingPath()
    {
        return mRecordingPath;
    }

    public void setRecordingPath(String recordingPath)
    {
        mRecordingPath = recordingPath;
    }

    /**
     * Indicates if a folder survey also surveys the recordings in the folder's subfolders
     */
    public boolean isIncludeSubfolders()
    {
        return mIncludeSubfolders;
    }

    public void setIncludeSubfolders(boolean includeSubfolders)
    {
        mIncludeSubfolders = includeSubfolders;
    }

    /**
     * Indicates if a folder survey skips the recordings that already have a completed survey
     */
    public boolean isSkipSurveyed()
    {
        return mSkipSurveyed;
    }

    public void setSkipSurveyed(boolean skipSurveyed)
    {
        mSkipSurveyed = skipSurveyed;
    }

    /**
     * Most time that a live survey of several windows stays on a window whose signals aren't all accounted for, in
     * minutes.  Zero stays until they are.
     */
    public int getMaxWindowMinutes()
    {
        return mMaxWindowMinutes;
    }

    public void setMaxWindowMinutes(int maxWindowMinutes)
    {
        mMaxWindowMinutes = maxWindowMinutes;
    }

    public String getTunerName()
    {
        return mTunerName;
    }

    public void setTunerName(String tunerName)
    {
        mTunerName = tunerName;
    }

    /**
     * Frequency ranges to survey
     */
    public List<FrequencyRange> getRanges()
    {
        return mRanges;
    }

    public void setRanges(List<FrequencyRange> ranges)
    {
        mRanges = ranges != null ? new ArrayList<>(ranges) : new ArrayList<>();
    }

    /**
     * Time that the tuner stays on each window to find signals, in seconds
     */
    public int getDwellSeconds()
    {
        return mDwellSeconds;
    }

    public void setDwellSeconds(int dwellSeconds)
    {
        mDwellSeconds = dwellSeconds;
    }

    /**
     * Level above the local noise floor for activity, in dB
     */
    public double getThresholdDb()
    {
        return mThresholdDb;
    }

    public void setThresholdDb(double thresholdDb)
    {
        mThresholdDb = thresholdDb;
    }

    /**
     * Time that each signal is analyzed, in seconds
     */
    public int getAnalysisSeconds()
    {
        return mAnalysisSeconds;
    }

    public void setAnalysisSeconds(int analysisSeconds)
    {
        mAnalysisSeconds = analysisSeconds;
    }

    /**
     * Signals analyzed at the same time
     */
    public int getMaxConcurrentAnalyses()
    {
        return mMaxConcurrentAnalyses;
    }

    public void setMaxConcurrentAnalyses(int maxConcurrentAnalyses)
    {
        mMaxConcurrentAnalyses = maxConcurrentAnalyses;
    }

    /**
     * Signals captured at the same time by a live survey.  Each capture takes a tuner channel and writes its baseband
     * to disk.  A recording survey isn't limited: its replay waits for the captures and their analyses.
     */
    public int getMaxConcurrentCaptures()
    {
        return mMaxConcurrentCaptures;
    }

    public void setMaxConcurrentCaptures(int maxConcurrentCaptures)
    {
        mMaxConcurrentCaptures = Math.max(1, Math.min(MAXIMUM_CONCURRENT_CAPTURES, maxConcurrentCaptures));
    }

    /**
     * How long the survey runs
     */
    public RunMode getRunMode()
    {
        return mRunMode;
    }

    public void setRunMode(RunMode runMode)
    {
        mRunMode = runMode != null ? runMode : RunMode.CONTINUOUS;
    }

    /**
     * Run time of a timed survey, in minutes
     */
    public int getDurationMinutes()
    {
        return mDurationMinutes;
    }

    public void setDurationMinutes(int durationMinutes)
    {
        mDurationMinutes = durationMinutes;
    }

    /**
     * Start time of a scheduled survey, in milliseconds since the epoch
     */
    public long getScheduleStart()
    {
        return mScheduleStart;
    }

    public void setScheduleStart(long scheduleStart)
    {
        mScheduleStart = scheduleStart;
    }

    /**
     * End time of a scheduled survey, in milliseconds since the epoch
     */
    public long getScheduleEnd()
    {
        return mScheduleEnd;
    }

    public void setScheduleEnd(long scheduleEnd)
    {
        mScheduleEnd = scheduleEnd;
    }

    /**
     * Indicates if the survey keeps the captured channel baseband of the signals that it identifies.  The survey
     * captures each signal's channel baseband to analyze it, and deletes what it doesn't keep.
     */
    public boolean isKeepIdentifiedBaseband()
    {
        return mKeepIdentifiedBaseband;
    }

    public void setKeepIdentifiedBaseband(boolean keepIdentifiedBaseband)
    {
        mKeepIdentifiedBaseband = keepIdentifiedBaseband;
    }

    /**
     * Indicates if the survey keeps the captured channel baseband of the signals that no decoder recognizes
     */
    public boolean isKeepUnknownBaseband()
    {
        return mKeepUnknownBaseband;
    }

    public void setKeepUnknownBaseband(boolean keepUnknownBaseband)
    {
        mKeepUnknownBaseband = keepUnknownBaseband;
    }

    /**
     * Earlier configurations: baseband recordings of the signals that no decoder recognizes
     */
    @com.fasterxml.jackson.annotation.JsonSetter("basebandRecording")
    void setLegacyBasebandRecording(boolean basebandRecording)
    {
        mKeepUnknownBaseband = basebandRecording;
    }

    /**
     * Most seconds of signal kept of each signal's channel baseband.  The survey goes on capturing a signal whose
     * baseband it keeps until it has this much.
     */
    public int getBasebandSeconds()
    {
        return mBasebandSeconds;
    }

    public void setBasebandSeconds(int basebandSeconds)
    {
        mBasebandSeconds = basebandSeconds;
    }

    /**
     * Indicates if the survey records the voice activity of the signals that it identifies
     */
    public boolean isVoiceRecording()
    {
        return mVoiceRecording;
    }

    public void setVoiceRecording(boolean voiceRecording)
    {
        mVoiceRecording = voiceRecording;
    }

    /**
     * Indicates if a live survey optimizes the tuner's gain for its frequency range before it starts.  Defaults to
     * true.
     */
    public boolean isAutoGain()
    {
        return mAutoGain;
    }

    public void setAutoGain(boolean autoGain)
    {
        mAutoGain = autoGain;
    }

    /**
     * Indicates if a live survey of several windows first visits every window for a few seconds, and then returns to the
     * windows with the most to gain.  Otherwise it stays on each window until its signals are accounted for.  Defaults
     * to true.
     */
    public boolean isMultiPass()
    {
        return mMultiPass;
    }

    public void setMultiPass(boolean multiPass)
    {
        mMultiPass = multiPass;
    }

    /**
     * Indicates if a recording or folder survey takes an inventory of the vendor-specific opcodes, and the standard
     * opcodes that the decoder doesn't recognize, in each signal's valid messages.  Defaults to false.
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
     * Indicates if this survey takes an opcode inventory: it's enabled and the survey replays a recording or a folder
     * of recordings
     */
    @JsonIgnore
    public boolean isTakingOpcodeInventory()
    {
        return mOpcodeInventory && getSource() != Source.LIVE;
    }

    /**
     * Most voice channels that the survey runs at the same time, not counting followed traffic channels
     */
    public int getMaxVoiceChannels()
    {
        return mMaxVoiceChannels;
    }

    public void setMaxVoiceChannels(int maxVoiceChannels)
    {
        mMaxVoiceChannels = maxVoiceChannels;
    }

    /**
     * Most disk space that the survey's folder may use, in megabytes
     */
    public int getMaxDiskMB()
    {
        return mMaxDiskMB;
    }

    public void setMaxDiskMB(int maxDiskMB)
    {
        mMaxDiskMB = maxDiskMB;
    }

    /**
     * A frequency range to survey
     * @param minimum frequency in Hertz
     * @param maximum frequency in Hertz
     */
    public record FrequencyRange(long minimum, long maximum)
    {
        /**
         * Indicates if the frequency is inside the range
         */
        public boolean contains(long frequency)
        {
            return minimum <= frequency && frequency <= maximum;
        }
    }

    /**
     * What a survey listens to
     */
    public enum Source
    {
        FOLDER("Recordings Folder"),
        LIVE("Live Tuner"),
        RECORDING("Recording");

        private final String mLabel;

        Source(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * How long a survey runs
     */
    public enum RunMode
    {
        CONTINUOUS("Continuous"),
        DURATION("Timed"),
        SCHEDULED("Scheduled");

        private final String mLabel;

        RunMode(String label)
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
