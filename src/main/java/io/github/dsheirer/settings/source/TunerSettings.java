/*
 * *****************************************************************************
 * Copyright (C) 2014-2022 Dennis Sheirer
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

package io.github.dsheirer.settings.source;

import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.gui.settings.tuner.RspDuoSelectionMode;
import io.github.dsheirer.settings.AbstractSettings;
import io.github.dsheirer.settings.SettingsType;
import io.github.dsheirer.sample.Listener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tuner settings
 */
public class TunerSettings extends AbstractSettings
{
    public static final ChannelizerType DEFAULT_CHANNELIZER_TYPE = ChannelizerType.POLYPHASE;
    public static final RspDuoSelectionMode DEFAULT_RSP_DUO_TUNER_MODE = RspDuoSelectionMode.DUAL;
    public static final boolean DEFAULT_CHANNEL_SIGNAL_LEVEL = false;
    public static final boolean DEFAULT_DECODE_QUALITY_LOGGING = false;
    public static final boolean DEFAULT_TUNER_PLANNING_LOGGING = false;
    public static final TunerStrategy DEFAULT_TUNER_STRATEGY = TunerStrategy.COVERAGE_OPTIMIZATION;
    public static final R8xUsableBandwidth DEFAULT_R8X_USABLE_BANDWIDTH = R8xUsableBandwidth.WIDE;
    private final static Logger mLog = LoggerFactory.getLogger(TunerSettings.class);

    private ChannelizerType mChannelizerType;
    private RspDuoSelectionMode mRspDuoSelectionMode;
    //Changed on the JavaFX thread and read on the channel sample threads
    private volatile Boolean mChannelSignalLevel;
    private Boolean mDecodeQualityLogging;
    private Boolean mTunerPlanningLogging;
    private TunerStrategy mTunerStrategy;
    private R8xUsableBandwidth mR8xUsableBandwidth;

    /**
     * Constructs a tuner setting with the update listener
     *
     * @param updateListener
     */
    public TunerSettings(Listener<SettingsType> updateListener)
    {
        super(updateListener);
    }

    @Override
    public SettingsType getSettingsType()
    {
        return SettingsType.TUNER;
    }


    /**
     * Channelizer type used by the tuners.  A stored value that isn't a channelizer type (for example one saved by a
     * version with other types) reads as the default.
     */
    public ChannelizerType getChannelizerType()
    {
        if(mChannelizerType == null)
        {
            String type = Setting.TUNER_CHANNELIZER_TYPE.get(DEFAULT_CHANNELIZER_TYPE.name());
            mChannelizerType = DEFAULT_CHANNELIZER_TYPE;

            for(ChannelizerType channelizerType : ChannelizerType.values())
            {
                if(channelizerType.name().equalsIgnoreCase(type))
                {
                    mChannelizerType = channelizerType;
                }
            }
        }

        return mChannelizerType;
    }

    /**
     * Sets the channelizer type use by tuners
     */
    public void setChannelizerType(ChannelizerType type)
    {
        mChannelizerType = type;
        Setting.TUNER_CHANNELIZER_TYPE.put(mChannelizerType.name());
        notifySettingsUpdated();
    }

    /**
     * RSPduo tuner select mode.
     * @return mode or a default value of DUAL
     */
    public RspDuoSelectionMode getRspDuoTunerMode()
    {
        if(mRspDuoSelectionMode == null)
        {
            String mode = Setting.TUNER_RSP_DUO_TUNER_MODE.get(DEFAULT_RSP_DUO_TUNER_MODE.name());
            mRspDuoSelectionMode = RspDuoSelectionMode.fromValue(mode);
        }

        return mRspDuoSelectionMode;
    }

    /**
     * Sets the RSPduo tuner select mode
     * @param mode to use
     */
    public void setRspDuoTunerMode(RspDuoSelectionMode mode)
    {
        mRspDuoSelectionMode = mode;
        Setting.TUNER_RSP_DUO_TUNER_MODE.put(mRspDuoSelectionMode.name());
        notifySettingsUpdated();
    }

    /**
     * Indicates if each channel measures its signal level for the Now Playing Signal column.
     * @return true if enabled.  Default is false, since the measurement adds processing to every channel.
     */
    public boolean isChannelSignalLevel()
    {
        if(mChannelSignalLevel == null)
        {
            mChannelSignalLevel = Setting.TUNER_CHANNEL_SIGNAL_LEVEL.getBoolean(DEFAULT_CHANNEL_SIGNAL_LEVEL);
        }

        return mChannelSignalLevel;
    }

    /**
     * Sets the enabled state for channel signal level measurement.  Running channels pick up the change without a
     * restart.
     * @param enabled true to measure the signal level of each channel.
     */
    public void setChannelSignalLevel(boolean enabled)
    {
        mChannelSignalLevel = enabled;
        Setting.TUNER_CHANNEL_SIGNAL_LEVEL.putBoolean(enabled);
        notifySettingsUpdated();
    }

    /**
     * Indicates if the decode quality of each control and conventional channel is periodically logged with the
     * channel's position in its tuner's band.
     * @return true if enabled, default false
     */
    public boolean isDecodeQualityLogging()
    {
        if(mDecodeQualityLogging == null)
        {
            mDecodeQualityLogging = Setting.TUNER_DECODE_QUALITY_LOGGING.getBoolean(DEFAULT_DECODE_QUALITY_LOGGING);
        }

        return mDecodeQualityLogging;
    }

    /**
     * Sets the decode quality logging option
     * @param enabled true to log decode quality
     */
    public void setDecodeQualityLogging(boolean enabled)
    {
        mDecodeQualityLogging = enabled;
        Setting.TUNER_DECODE_QUALITY_LOGGING.putBoolean(enabled);
        notifySettingsUpdated();
    }

    /**
     * Indicates if tuner planning activity is logged: learned traffic frequencies, tuner plan moves and tuners retuned
     * to fit a traffic channel.
     * @return true if enabled, default false
     */
    public boolean isTunerPlanningLogging()
    {
        if(mTunerPlanningLogging == null)
        {
            mTunerPlanningLogging = Setting.TUNER_PLANNING_LOGGING.getBoolean(DEFAULT_TUNER_PLANNING_LOGGING);
        }

        return mTunerPlanningLogging;
    }

    /**
     * Sets the tuner planning logging option
     * @param enabled true to log tuner planning activity
     */
    public void setTunerPlanningLogging(boolean enabled)
    {
        mTunerPlanningLogging = enabled;
        Setting.TUNER_PLANNING_LOGGING.putBoolean(enabled);
        notifySettingsUpdated();
    }

    /**
     * How the tuner manager chooses a tuner for each channel.
     * @return strategy, default Coverage Optimization
     */
    public TunerStrategy getTunerStrategy()
    {
        if(mTunerStrategy == null)
        {
            mTunerStrategy = TunerStrategy.fromName(Setting.TUNER_STRATEGY.get(DEFAULT_TUNER_STRATEGY.name()),
                DEFAULT_TUNER_STRATEGY);
        }

        return mTunerStrategy;
    }

    /**
     * Sets the tuner strategy
     * @param strategy to use
     */
    public void setTunerStrategy(TunerStrategy strategy)
    {
        mTunerStrategy = strategy;
        Setting.TUNER_STRATEGY.put(strategy.name());
        notifySettingsUpdated();
    }

    /**
     * Share of the sample rate used for channels on R820T and R828D tuners.
     * @return usable bandwidth, default 98%
     */
    public R8xUsableBandwidth getR8xUsableBandwidth()
    {
        if(mR8xUsableBandwidth == null)
        {
            mR8xUsableBandwidth = R8xUsableBandwidth.fromName(Setting.TUNER_R8X_USABLE_BANDWIDTH
                .get(DEFAULT_R8X_USABLE_BANDWIDTH.name()), DEFAULT_R8X_USABLE_BANDWIDTH);
        }

        return mR8xUsableBandwidth;
    }

    /**
     * Sets the R820T and R828D usable bandwidth, applied when the tuners start.
     * @param usableBandwidth to use
     */
    public void setR8xUsableBandwidth(R8xUsableBandwidth usableBandwidth)
    {
        mR8xUsableBandwidth = usableBandwidth;
        Setting.TUNER_R8X_USABLE_BANDWIDTH.put(usableBandwidth.name());
        notifySettingsUpdated();
    }
}
