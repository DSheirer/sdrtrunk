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

import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelProcessingManager;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.channel.TunerChannelSource;
import java.text.DecimalFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Listens to one signal of a tuner: FM demodulates it with the squelch held open, so that anything on the channel can
 * be heard, and sends the audio to the audio playback.  One signal at a time: listening to another stops the last.
 *
 * Methods are synchronized and may be called from any thread.
 */
public class SurveyListen
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyListen.class);
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final String SYSTEM = "Survey Listen";
    //Signals wider than this get the wide FM channel
    private static final double WIDE_FM_BANDWIDTH = 14000.0;

    private final ChannelProcessingManager mProcessingManager;
    private Tuner mTuner;
    private Channel mChannel;
    private int mEntryId = -1;

    /**
     * Constructs an instance
     * @param context with the aliases, channel maps and settings for the channel
     * @param audioListener that plays the audio
     */
    public SurveyListen(SurveyVoice.Context context, Listener<AudioSegment> audioListener)
    {
        mProcessingManager = new ChannelProcessingManager(context.channelMapModel(), null, this::getSource,
            context.aliasModel(), context.settings());
        mProcessingManager.setTrafficChannelsAllowed(false);
        mProcessingManager.addAudioSegmentListener(audioListener);
    }

    /**
     * Starts listening to the signal, stopping the signal listened to before
     * @param tuner with the signal
     * @param entry for the signal
     * @return null when listening, or why it couldn't listen
     */
    public synchronized String listen(Tuner tuner, SurveyEntry entry)
    {
        stop();

        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setBandwidth(entry.getBandwidth() > WIDE_FM_BANDWIDTH ? DecodeConfigAnalog.Bandwidth.BW_25_0 :
            DecodeConfigAnalog.Bandwidth.BW_12_5);

        Channel channel = new Channel();
        channel.setSystem(SYSTEM);
        channel.setSite("");
        channel.setName("Listen " + MHZ.format(entry.getFrequency() / 1E6));
        SourceConfigTuner source = new SourceConfigTuner();
        source.setFrequency(entry.getFrequency());
        channel.setSourceConfiguration(source);
        channel.setDecodeConfiguration(config);

        mTuner = tuner;

        try
        {
            mProcessingManager.start(channel);
        }
        catch(Exception e)
        {
            mTuner = null;
            mLog.debug("Unable to listen at " + entry.getFrequency() + ": " + e.getMessage());
            return e.getMessage() != null ? e.getMessage() : "Unable to start the channel";
        }

        if(mProcessingManager.getProcessingChain(channel) == null)
        {
            mTuner = null;
            return "The tuner has no channel available at this frequency";
        }

        mChannel = channel;
        mEntryId = entry.getId();
        openSquelch(channel);
        return null;
    }

    /**
     * Holds the channel's squelch open
     */
    private void openSquelch(Channel channel)
    {
        ProcessingChain chain = mProcessingManager.getProcessingChain(channel);

        if(chain != null)
        {
            for(Module module: chain.getModules())
            {
                if(module instanceof NBFMDecoder decoder)
                {
                    decoder.setSquelchOverride(true);
                }
            }
        }
    }

    /**
     * Id of the signal listened to, or -1 when not listening
     */
    public synchronized int getEntryId()
    {
        return mEntryId;
    }

    /**
     * Tuner of the signal listened to, or null when not listening
     */
    public synchronized Tuner getTuner()
    {
        return mChannel != null ? mTuner : null;
    }

    /**
     * Stops listening
     */
    public synchronized void stop()
    {
        if(mChannel != null)
        {
            try
            {
                mProcessingManager.stop(mChannel);
            }
            catch(Exception e)
            {
                mLog.debug("Error stopping the survey listen channel", e);
            }
        }

        mChannel = null;
        mTuner = null;
        mEntryId = -1;
    }

    /**
     * Stops listening and shuts down the processing manager
     */
    public synchronized void dispose()
    {
        stop();
        mProcessingManager.shutdown();
    }

    /**
     * Sources the channel from the tuner being listened to, but only inside the tuner's current window: a channel
     * outside it would make the channelizer retune the tuner, and move a survey's window.  Called during listen().
     */
    private Source getSource(SourceConfiguration configuration, ChannelSpecification specification, String threadName)
    {
        Tuner tuner = mTuner;

        if(tuner == null || !(configuration instanceof SourceConfigTuner tunerConfiguration))
        {
            return null;
        }

        TunerController controller = tuner.getTunerController();
        TunerChannel tunerChannel = tunerConfiguration.getTunerChannel(specification.getBandwidth());
        long half = controller.getUsableBandwidth() / 2;
        long center = controller.getFrequency();

        if(tunerChannel.getMinFrequency() < center - half || tunerChannel.getMaxFrequency() > center + half)
        {
            return null;
        }

        TunerChannelSource source = tuner.getChannelSourceManager().getSource(tunerChannel, specification, threadName);

        if(source != null)
        {
            source.setTunerName(tuner.getPreferredName());
            source.setNoiseFloorEstimator(controller.getNoiseFloorEstimator());
            source.setChannelRotationHold(controller::isChannelRotationHeld);
        }

        return source;
    }
}
