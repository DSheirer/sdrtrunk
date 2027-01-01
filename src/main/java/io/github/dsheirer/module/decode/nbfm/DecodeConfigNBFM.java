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
package io.github.dsheirer.module.decode.nbfm;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.dsp.squelch.NoiseSquelch;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog;
import io.github.dsheirer.module.decode.squelch.SquelchDecoderConfig;
import io.github.dsheirer.module.decode.tonealert.StationAlertRecorder;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.module.decode.tonealert.TwoToneDetector;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;

import java.util.ArrayList;
import java.util.List;

/**
 * Decoder configuration for an NBFM channel.
 *
 * Supports channel-level CTCSS/DCS tone filtering and FM de-emphasis.
 */
public class DecodeConfigNBFM extends DecodeConfigAnalog
{
    private boolean mAudioFilter = true;
    private boolean mAudioALC = false;
    private boolean mAudioNoiseReduction = false;
    private boolean mCtcssFineResolution = false;
    private float mSquelchNoiseOpenThreshold = NoiseSquelch.DEFAULT_NOISE_OPEN_THRESHOLD;
    private float mSquelchNoiseCloseThreshold = NoiseSquelch.DEFAULT_NOISE_CLOSE_THRESHOLD;
    private int mSquelchHysteresisOpenThreshold = NoiseSquelch.DEFAULT_HYSTERESIS_OPEN_THRESHOLD;
    private int mSquelchHysteresisCloseThreshold = NoiseSquelch.DEFAULT_HYSTERESIS_CLOSE_THRESHOLD;

    // Channel-level squelch filtering
    private List<SquelchDecoderConfig> mSquelchDecoders = new ArrayList<>();

     // FM de-emphasis
    private DeemphasisMode mDeemphasis = DeemphasisMode.NONE;

    // Station alert (two-tone page).  Defaults match the Lane Station pager.
    public static final int DEFAULT_TONE_ALERT_HOLD_SECONDS = 30;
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


    /**
     * Constructs an instance
     */
    public DecodeConfigNBFM()
    {
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public DecoderType getDecoderType()
    {
        return DecoderType.NBFM;
    }

    @Override
    protected Bandwidth getDefaultBandwidth()
    {
        return Bandwidth.BW_12_5;
    }

    /**
     * Channel sample stream specification.
     */
    @JsonIgnore
    @Override
    public ChannelSpecification getChannelSpecification()
    {
        switch(getBandwidth())
        {
            case BW_7_5:
                return new ChannelSpecification(25000.0, 7500, 3500.0, 3750.0,
                    NBFMDecoder.getChannelFilter(7500));
            case BW_12_5:
                return new ChannelSpecification(25000.0, 12500, 6000.0, 7000.0,
                    NBFMDecoder.getChannelFilter(12500));
            case BW_25_0:
                return new ChannelSpecification(50000.0, 25000, 12500.0, 13500.0,
                    NBFMDecoder.getChannelFilter(25000));
            default:
                throw new IllegalArgumentException("Unrecognized FM bandwidth value: " + getBandwidth());
        }
    }

    /**
     * Indicates if the user wants the demodulated audio to be high-pass filtered.
     * @return enable status, defaults to true.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "audioFilter")
    public boolean isAudioFilter()
    {
        return mAudioFilter;
    }

    /**
     * Sets the enabled state of high-pass filtering of the demodulated audio.
     * @param audioFilter to true to enable high-pass filtering.
     */
    public void setAudioFilter(boolean audioFilter)
    {
        mAudioFilter = audioFilter;
    }

    /**
     * Indicates if the user wants automatic level control
     * @return enable status, defaults to false;
     */
    @JacksonXmlProperty(isAttribute = true, localName = "audioALC")
    public boolean isAudioALC()
    {
        return mAudioALC;
    }

    /**
     * Sets the enabled state of high-pass filtering of the demodulated audio.
     * @param audioALC set to enabled automatic level control (ALC)
     */
    public void setAudioALC(boolean audioALC)
    {
        mAudioALC = audioALC;
    }

    /**
     * Indicates if hiss noise reduction is applied to the audio that plays and is recorded.
     * @return enable status, defaults to false
     */
    @JacksonXmlProperty(isAttribute = true, localName = "audioNoiseReduction")
    public boolean isAudioNoiseReduction()
    {
        return mAudioNoiseReduction;
    }

    public void setAudioNoiseReduction(boolean audioNoiseReduction)
    {
        mAudioNoiseReduction = audioNoiseReduction;
    }

    /**
     * Indicates if the CTCSS detector re-evaluates the detected tone against its neighbors over a longer (256 ms)
     * window, to stop the detection flipping between adjacent tones (e.g. 91.5 / 94.8 / 97.4) which causes choppy
     * audio when CTCSS filtering is enabled.
     * @return enabled status, defaults to false.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "ctcssFineResolution")
    public boolean isCtcssFineResolution()
    {
        return mCtcssFineResolution;
    }

    /**
     * Sets the CTCSS fine resolution enabled state.
     */
    public void setCtcssFineResolution(boolean ctcssFineResolution)
    {
        mCtcssFineResolution = ctcssFineResolution;
    }

    /**
     * Squelch noise open threshold in the range 0.0 to 1.0 with a default of 0.1
     * @return noise open threshold
     */
    @JacksonXmlProperty(isAttribute = true, localName = "squelchNoiseOpenThreshold")
    public float getSquelchNoiseOpenThreshold()
    {
        return mSquelchNoiseOpenThreshold;
    }

    /**
     * Sets the squelch noise threshold.
     * @param open in range 0.0 to 1.0 with a default of 0.1
     */
    public void setSquelchNoiseOpenThreshold(float open)
    {
        if(open < NoiseSquelch.MINIMUM_NOISE_THRESHOLD || open > NoiseSquelch.MAXIMUM_NOISE_THRESHOLD)
        {
            throw new IllegalArgumentException("Squelch noise open threshold is out of range: " + open);
        }
        mSquelchNoiseOpenThreshold = open;
    }

    /**
     * Squelch noise close threshold in the range 0.0 to 1.0, greater than or equal to open threshold, with a default of 0.2
     * @return noise close threshold
     */
    @JacksonXmlProperty(isAttribute = true, localName = "squelchNoiseCloseThreshold")
    public float getSquelchNoiseCloseThreshold()
    {
        return mSquelchNoiseCloseThreshold;
    }

    /**
     * Sets the squelch noise close threshold.
     * @param close in range 0.0 to 1.0 and greater than or equal to open, with a default of 0.1
     */
    public void setSquelchNoiseCloseThreshold(float close)
    {
        if(close < NoiseSquelch.MINIMUM_NOISE_THRESHOLD || close > NoiseSquelch.MAXIMUM_NOISE_THRESHOLD)
        {
            throw new IllegalArgumentException("Squelch noise close threshold is out of range: " + close);
        }
        mSquelchNoiseCloseThreshold = close;
    }

    /**
     * Squelch hysteresis open threshold in range 1-10 with a default of 4.
     * @return hysteresis open threshold
     */
    @JacksonXmlProperty(isAttribute = true, localName = "squelchHysteresisOpenThreshold")
    public int getSquelchHysteresisOpenThreshold()
    {
        return mSquelchHysteresisOpenThreshold;
    }

    /**
     * Sets the squelch time threshold in the range 1-10.
     * @param open threshold
     */
    public void setSquelchHysteresisOpenThreshold(int open)
    {
        if(open < NoiseSquelch.MINIMUM_HYSTERESIS_THRESHOLD || open > NoiseSquelch.MAXIMUM_HYSTERESIS_THRESHOLD)
        {
            throw new IllegalArgumentException("Squelch hysteresis open threshold is out of range: " + open);
        }
        mSquelchHysteresisOpenThreshold = open;
    }

    /**
     * Squelch hysteresis close threshold in range 1-10 with a default of 4.
     * @return hysteresis close threshold
     */
    @JacksonXmlProperty(isAttribute = true, localName = "squelchHysteresisCloseThreshold")
    public int getSquelchHysteresisCloseThreshold()
    {
        return mSquelchHysteresisCloseThreshold;
    }

    /**
     * Sets the squelch close threshold in the range 1-10.
     * @param close threshold
     */
    public void setSquelchHysteresisCloseThreshold(int close)
    {
        if(close < NoiseSquelch.MINIMUM_HYSTERESIS_THRESHOLD || close > NoiseSquelch.MAXIMUM_HYSTERESIS_THRESHOLD)
        {
            throw new IllegalArgumentException("Squelch hysteresis close threshold is out of range: " + close);
        }
        mSquelchHysteresisCloseThreshold = close;
    }

     /**
     * List of CTCSS/DCS squelch decoders for this channel.
     */
    @JacksonXmlElementWrapper(localName = "squelchDecoders")
    @JacksonXmlProperty(localName = "squelchDecoder")
    public List<SquelchDecoderConfig> getSquelchDecoders()
    {
        return mSquelchDecoders;
    }

    public void setSquelchDecoders(List<SquelchDecoderConfig> squelchDecoders)
    {
        mSquelchDecoders = squelchDecoders != null ? squelchDecoders : new ArrayList<>();
    }

    /**
     * Adds a squelch decoder to the channel configuration
     */
    public void addSquelchDecoder(SquelchDecoderConfig decoder)
    {
        if(decoder != null)
        {
            mSquelchDecoders.add(decoder);
        }
    }

    /**
     * Removes a squelch filter from the channel configuration
     */
    public void removeSquelchDecoder(SquelchDecoderConfig decoder)
    {
        mSquelchDecoders.remove(decoder);
    }

    /**
     * Indicates if squelch filtering is enabled for this channel
     */
    @JsonIgnore
    public boolean isSquelchDecoderEnabled()
    {
        List<SquelchDecoderConfig> decoders = getSquelchDecoders();
        // TODO right now only looking at first and only decoder, need to fix when multiple decoders are possible
        return !decoders.isEmpty() && decoders.getFirst().getSquelchType() != SquelchDecoderConfig.SquelchType.NONE;
    }

    /**
     * FM de-emphasis mode. Standard FM broadcasting uses pre-emphasis to boost high
     * frequencies during transmission. De-emphasis restores flat frequency response
     * during receive, improving audio clarity.
     * TIA-603-E is the US standard for NBFM de-emphasis.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "deemphasis")
    public DeemphasisMode getDeemphasis()
    {
        return mDeemphasis;
    }

    public void setDeemphasis(DeemphasisMode deemphasis)
    {
        mDeemphasis = deemphasis != null ? deemphasis : DeemphasisMode.NONE;
    }

    /**
     * Indicates if the channel audio is gated by a two-tone station alert page.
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

    /**
     * Station alert page tone A frequency in hertz.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertToneA")
    public double getToneAlertToneA()
    {
        return mToneAlertToneA;
    }

    public void setToneAlertToneA(double frequency)
    {
        mToneAlertToneA = frequency;
    }

    /**
     * Station alert page tone B frequency in hertz.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertToneB")
    public double getToneAlertToneB()
    {
        return mToneAlertToneB;
    }

    public void setToneAlertToneB(double frequency)
    {
        mToneAlertToneB = frequency;
    }

    /**
     * Station alert tone frequency tolerance in percent.
     */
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
     * Seconds that the audio stays open after the page tones end.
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

    /**
     * Minimum duration of tone A, in milliseconds.
     */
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

    /**
     * Minimum duration of tone B, in milliseconds.
     */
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

    /**
     * Seconds of audio kept from before the page is detected, so the recording includes the tones.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertPreRollSeconds")
    public int getToneAlertPreRollSeconds()
    {
        return mToneAlertPreRollSeconds;
    }

    public void setToneAlertPreRollSeconds(int seconds)
    {
        mToneAlertPreRollSeconds = seconds > 0 ? seconds : StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000;
    }

    /**
     * Indicates if every transmission on the channel is saved, so a missed page can be checked.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "toneAlertRecordTransmissions")
    public boolean isToneAlertRecordTransmissions()
    {
        return mToneAlertRecordTransmissions;
    }

    public void setToneAlertRecordTransmissions(boolean record)
    {
        mToneAlertRecordTransmissions = record;
    }

    /**
     * Station alert tone sets.  An empty list uses the single tone A and tone B fields.
     */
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

    /**
     * Indicates if the station alert is enabled with at least one usable tone set.
     */
    @JsonIgnore
    public boolean isToneAlertConfigured()
    {
        return mToneAlertEnabled && !getConfiguredToneSets().isEmpty();
    }
}
