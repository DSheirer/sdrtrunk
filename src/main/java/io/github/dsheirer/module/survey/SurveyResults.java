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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Contents of a survey's results file: how the survey was run and every signal it found, with the recordings that it
 * made, by path relative to the survey folder.  The results file is the survey's record: the live table shows it, and
 * reloading a survey reads it.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SurveyResults
{
    /**
     * Name of the results file in a survey folder
     */
    public static final String FILE_NAME = "results.json";
    public static final int CURRENT_VERSION = 1;
    static final ObjectMapper MAPPER = new ObjectMapper()
        .enable(SerializationFeature.INDENT_OUTPUT)
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

    private int mVersion = CURRENT_VERSION;
    private SurveyConfiguration mConfiguration = new SurveyConfiguration();
    private String mTunerName;
    private long mStartTime;
    private long mEndTime;
    private long mPlannedEndTime;
    private State mState = State.STOPPED;
    private String mStateMessage;
    private long mDiskUsageBytes;
    private List<SurveyEntry> mEntries = new ArrayList<>();

    public SurveyResults()
    {
    }

    /**
     * Copy constructor
     */
    public SurveyResults(SurveyResults other)
    {
        mVersion = other.mVersion;
        mConfiguration = other.mConfiguration;
        mTunerName = other.mTunerName;
        mStartTime = other.mStartTime;
        mEndTime = other.mEndTime;
        mPlannedEndTime = other.mPlannedEndTime;
        mState = other.mState;
        mStateMessage = other.mStateMessage;
        mDiskUsageBytes = other.mDiskUsageBytes;

        for(SurveyEntry entry: other.mEntries)
        {
            mEntries.add(new SurveyEntry(entry));
        }
    }

    /**
     * Version of the file format
     */
    public int getVersion()
    {
        return mVersion;
    }

    public void setVersion(int version)
    {
        mVersion = version;
    }

    /**
     * How the survey was run
     */
    public SurveyConfiguration getConfiguration()
    {
        return mConfiguration;
    }

    public void setConfiguration(SurveyConfiguration configuration)
    {
        mConfiguration = configuration != null ? configuration : new SurveyConfiguration();
    }

    /**
     * Name of the tuner that the survey used, with its type
     */
    public String getTunerName()
    {
        return mTunerName;
    }

    public void setTunerName(String tunerName)
    {
        mTunerName = tunerName;
    }

    /**
     * Start time, in milliseconds since the epoch
     */
    public long getStartTime()
    {
        return mStartTime;
    }

    public void setStartTime(long startTime)
    {
        mStartTime = startTime;
    }

    /**
     * End time, in milliseconds since the epoch, or 0 while running
     */
    public long getEndTime()
    {
        return mEndTime;
    }

    public void setEndTime(long endTime)
    {
        mEndTime = endTime;
    }

    /**
     * Time a timed or scheduled survey will end, in milliseconds since the epoch, or 0 when it runs until stopped
     */
    public long getPlannedEndTime()
    {
        return mPlannedEndTime;
    }

    public void setPlannedEndTime(long plannedEndTime)
    {
        mPlannedEndTime = plannedEndTime;
    }

    /**
     * State of the survey
     */
    public State getState()
    {
        return mState;
    }

    public void setState(State state)
    {
        mState = state != null ? state : State.STOPPED;
    }

    /**
     * Description of the state, e.g. the window being surveyed or why the survey stopped, or null
     */
    public String getStateMessage()
    {
        return mStateMessage;
    }

    public void setStateMessage(String stateMessage)
    {
        mStateMessage = stateMessage;
    }

    /**
     * Disk space that the survey folder uses, in bytes
     */
    public long getDiskUsageBytes()
    {
        return mDiskUsageBytes;
    }

    public void setDiskUsageBytes(long diskUsageBytes)
    {
        mDiskUsageBytes = diskUsageBytes;
    }

    /**
     * Signals found, in the order found
     */
    public List<SurveyEntry> getEntries()
    {
        return mEntries;
    }

    public void setEntries(List<SurveyEntry> entries)
    {
        mEntries = entries != null ? new ArrayList<>(entries) : new ArrayList<>();
    }

    /**
     * Writes the results to the file, replacing it in one step so that a reader never sees a partial file
     */
    public void save(Path file) throws IOException
    {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        MAPPER.writeValue(temporary.toFile(), this);

        try
        {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        catch(IOException e)
        {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Reads results from a file
     * @param file to read: a results file, or a survey folder that holds one
     */
    public static SurveyResults load(Path file) throws IOException
    {
        if(Files.isDirectory(file))
        {
            file = file.resolve(FILE_NAME);
        }

        SurveyResults results = MAPPER.readValue(file.toFile(), SurveyResults.class);

        //A survey that was running when the application closed
        if(results.getState() == State.RUNNING || results.getState() == State.WAITING)
        {
            results.setState(State.STOPPED);
            results.setStateMessage("Stopped when the application closed");
        }

        return results;
    }

    /**
     * Survey states
     */
    public enum State
    {
        WAITING("Waiting for the scheduled start"),
        RUNNING("Running"),
        STOPPED("Stopped"),
        COMPLETE("Complete"),
        ERROR("Error");

        private final String mLabel;

        State(String label)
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
