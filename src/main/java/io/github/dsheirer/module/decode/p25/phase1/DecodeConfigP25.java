/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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
package io.github.dsheirer.module.decode.p25.phase1;


import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.module.decode.config.DecodeConfigJMBE;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.tonealert.StationAlertRecorder;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.module.decode.tonealert.TwoToneDetector;

import java.util.ArrayList;
import java.util.List;

@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = "type")
@JsonSubTypes({
        @JsonSubTypes.Type(value = DecodeConfigP25Phase1.class, name = "decodeConfigP25Phase1"),
        @JsonSubTypes.Type(value = DecodeConfigP25Phase2.class, name = "decodeConfigP25Phase2"),
})
public abstract class DecodeConfigP25 extends DecodeConfigJMBE
{
    public static final int DEFAULT_TONE_ALERT_HOLD_SECONDS = 30;

    private int mTrafficChannelPoolSize = TRAFFIC_CHANNEL_LIMIT_DEFAULT;
    private boolean mIgnoreDataCalls = false;
    private boolean mIgnoreEncryptedCalls = false;

    // Station alert (two-tone or long-tone page) on decoded call audio
    private boolean mToneAlertEnabled = false;
    private double mToneAlertToneA = 0;
    private double mToneAlertToneB = 0;
    private double mToneAlertTolerance = TwoToneDetector.DEFAULT_TOLERANCE_PERCENT;
    private int mToneAlertHoldSeconds = DEFAULT_TONE_ALERT_HOLD_SECONDS;
    private int mToneAlertMinimumAMilliseconds = TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS;
    private int mToneAlertMinimumBMilliseconds = TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS;
    private int mToneAlertPreRollSeconds = StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000;
    private boolean mToneAlertRecordTransmissions = true;
    private List<StationAlertToneSet> mToneAlertToneSets = new ArrayList<>();

    public DecodeConfigP25()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "ignore_data_calls")
    public boolean getIgnoreDataCalls()
    {
        return mIgnoreDataCalls;
    }

    public void setIgnoreDataCalls(boolean ignore)
    {
        mIgnoreDataCalls = ignore;
    }

    /**
     * Indicates if the traffic channel manager should not allocate (ie tune) a traffic channel for a channel grant
     * where the service options indicate the call is encrypted.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "ignore_encrypted_calls")
    public boolean getIgnoreEncryptedCalls()
    {
        return mIgnoreEncryptedCalls;
    }

    /**
     * Sets the ignore encrypted calls option.
     * @param ignore true to not allocate traffic channels for encrypted calls.
     */
    public void setIgnoreEncryptedCalls(boolean ignore)
    {
        mIgnoreEncryptedCalls = ignore;
    }


    @JacksonXmlProperty(isAttribute = true, localName = "traffic_channel_pool_size")
    public int getTrafficChannelPoolSize()
    {
        return mTrafficChannelPoolSize;
    }

    /**
     * Sets the traffic channel pool size which is the maximum number of
     * simultaneous traffic channels that can be allocated.
     *
     * This limits the maximum calls so that busy systems won't cause more
     * traffic channels to be allocated than the decoder/software/host computer
     * can support.
     */
    public void setTrafficChannelPoolSize(int size)
    {
        mTrafficChannelPoolSize = size;
    }

    /**
     * Indicates if decoded call audio is gated by a station alert page.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertEnabled")
    public boolean isToneAlertEnabled()
    {
        return mToneAlertEnabled;
    }

    public void setToneAlertEnabled(boolean enabled)
    {
        mToneAlertEnabled = enabled;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertToneA")
    public double getToneAlertToneA()
    {
        return mToneAlertToneA;
    }

    public void setToneAlertToneA(double frequency)
    {
        mToneAlertToneA = frequency;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertToneB")
    public double getToneAlertToneB()
    {
        return mToneAlertToneB;
    }

    public void setToneAlertToneB(double frequency)
    {
        mToneAlertToneB = frequency;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertTolerance")
    public double getToneAlertTolerance()
    {
        return mToneAlertTolerance;
    }

    public void setToneAlertTolerance(double tolerancePercent)
    {
        mToneAlertTolerance = tolerancePercent > 0 ? tolerancePercent : TwoToneDetector.DEFAULT_TOLERANCE_PERCENT;
    }

    /**
     * Seconds that the paged talkgroup stays open after the page tones end.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertHoldSeconds")
    public int getToneAlertHoldSeconds()
    {
        return mToneAlertHoldSeconds;
    }

    public void setToneAlertHoldSeconds(int seconds)
    {
        mToneAlertHoldSeconds = seconds > 0 ? seconds : DEFAULT_TONE_ALERT_HOLD_SECONDS;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertMinimumAMilliseconds")
    public int getToneAlertMinimumAMilliseconds()
    {
        return mToneAlertMinimumAMilliseconds;
    }

    public void setToneAlertMinimumAMilliseconds(int milliseconds)
    {
        mToneAlertMinimumAMilliseconds = milliseconds > 0 ? milliseconds :
            TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertMinimumBMilliseconds")
    public int getToneAlertMinimumBMilliseconds()
    {
        return mToneAlertMinimumBMilliseconds;
    }

    public void setToneAlertMinimumBMilliseconds(int milliseconds)
    {
        mToneAlertMinimumBMilliseconds = milliseconds > 0 ? milliseconds :
            TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertPreRollSeconds")
    public int getToneAlertPreRollSeconds()
    {
        return mToneAlertPreRollSeconds;
    }

    public void setToneAlertPreRollSeconds(int seconds)
    {
        mToneAlertPreRollSeconds = seconds > 0 ? seconds : StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertRecordTransmissions")
    public boolean isToneAlertRecordTransmissions()
    {
        return mToneAlertRecordTransmissions;
    }

    public void setToneAlertRecordTransmissions(boolean record)
    {
        mToneAlertRecordTransmissions = record;
    }

    @JacksonXmlElementWrapper(localName = "toneAlertToneSets")
    @JacksonXmlProperty(localName = "toneAlertToneSet")
    public List<StationAlertToneSet> getToneAlertToneSets()
    {
        return mToneAlertToneSets;
    }

    public void setToneAlertToneSets(List<StationAlertToneSet> toneSets)
    {
        mToneAlertToneSets = toneSets != null ? toneSets : new ArrayList<>();
    }

    /**
     * Tone sets the detector should use.  A playlist with only the older tone A and tone B fields becomes one
     * two-tone set.
     */
    @JsonIgnore
    public List<StationAlertToneSet> getConfiguredToneSets()
    {
        List<StationAlertToneSet> configured = new ArrayList<>();

        for(StationAlertToneSet toneSet: mToneAlertToneSets)
        {
            if(toneSet != null && toneSet.isConfigured())
            {
                configured.add(toneSet);
            }
        }

        if(configured.isEmpty() && mToneAlertToneA > 250 && mToneAlertToneA < 4000 && mToneAlertToneB > 250 &&
            mToneAlertToneB < 4000)
        {
            StationAlertToneSet legacy = new StationAlertToneSet();
            legacy.setToneA(mToneAlertToneA);
            legacy.setToneB(mToneAlertToneB);
            legacy.setMinimumAMilliseconds(mToneAlertMinimumAMilliseconds);
            legacy.setMinimumBMilliseconds(mToneAlertMinimumBMilliseconds);
            configured.add(legacy);
        }

        return configured;
    }

    @JsonIgnore
    public boolean isToneAlertConfigured()
    {
        return mToneAlertEnabled && !getConfiguredToneSets().isEmpty();
    }

    /**
     * Copies station alert settings onto another P25 decode configuration.
     */
    public void copyStationAlertTo(DecodeConfigP25 target)
    {
        if(target == null)
        {
            return;
        }

        target.setToneAlertEnabled(isToneAlertEnabled());
        target.setToneAlertToneA(getToneAlertToneA());
        target.setToneAlertToneB(getToneAlertToneB());
        target.setToneAlertTolerance(getToneAlertTolerance());
        target.setToneAlertHoldSeconds(getToneAlertHoldSeconds());
        target.setToneAlertMinimumAMilliseconds(getToneAlertMinimumAMilliseconds());
        target.setToneAlertMinimumBMilliseconds(getToneAlertMinimumBMilliseconds());
        target.setToneAlertPreRollSeconds(getToneAlertPreRollSeconds());
        target.setToneAlertRecordTransmissions(isToneAlertRecordTransmissions());
        List<StationAlertToneSet> copyToneSets = new ArrayList<>();

        if(getToneAlertToneSets() != null)
        {
            for(StationAlertToneSet toneSet: getToneAlertToneSets())
            {
                if(toneSet != null)
                {
                    copyToneSets.add(toneSet.copy());
                }
            }
        }

        target.setToneAlertToneSets(copyToneSets);
    }
}
