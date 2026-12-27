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

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelProcessingManager;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.OpenSkyCandidate;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.record.AudioSegmentRecorder;
import io.github.dsheirer.record.RecordFormat;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.channel.TunerChannelSource;
import io.github.dsheirer.util.ThreadPool;
import java.nio.file.Files;
import java.nio.file.Path;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.ScrambleParameters;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Records the voice activity of the signals that a survey identified.  Each voice, traffic or conventional signal gets a
 * decode channel on the survey's reserved tuner while the tuner is on the signal's window.  Control channels don't
 * follow traffic channels during a survey: the survey finds the traffic channels itself as they key up, and decodes
 * them directly.  A P25 Phase 2 traffic channel gets its scrambling parameters from the survey's P25 control channel
 * with the same NAC.  The channels run in the survey's own channel processing manager, so the calls go only to the
 * survey folder: not to the Calls tab, the call database or the streaming services.
 */
public class SurveyVoice implements Listener<AudioSegment>
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyVoice.class);
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    /**
     * Folder in the survey folder that holds the call recordings
     */
    public static final String FOLDER = "audio";
    /**
     * System name of the survey's channels
     */
    public static final String SYSTEM = "Survey";
    /**
     * Channel types without voice
     */
    private static final Set<String> NO_VOICE_CHANNEL_TYPES = Set.of("Control", "Data",
        SurveyFingerprint.PAGING, CandidateFactory.ENHANCED_DATA_REVERT);
    private static final double WIDE_FM_BANDWIDTH = 14000.0;
    /**
     * Calls on the same frequency and talkgroup that start this close together are one call, which several control
     * channels of the same system each followed
     */
    private static final long DUPLICATE_WINDOW_MILLIS = 2000;

    private final Tuner mTuner;
    private final Settings mSettings;
    private final Path mSurveyFolder;
    private final SurveyModel mModel;
    private final long mTimeOffset;
    private final SurveyDiskBudget mDiskBudget;
    private final BiConsumer<Long,SurveyRecording> mRecordingListener;
    private final ChannelProcessingManager mProcessingManager;
    private final Map<Integer,Channel> mChannels = new LinkedHashMap<>();
    private int mFileIndex;
    private final Map<String,Long> mRecentCalls = new LinkedHashMap<>();

    /**
     * Constructs an instance
     * @param tuner reserved by the survey
     * @param context with the aliases, channel maps and settings for the decoders
     * @param model of the survey, whose folder holds the recordings
     * @param diskBudget of the survey folder
     * @param recordingListener receives each call recording with its channel frequency
     * @param timeOffset added to the clock for the recordings' times, e.g. to give a replayed recording's own time
     */
    public SurveyVoice(Tuner tuner, Context context, SurveyModel model, SurveyDiskBudget diskBudget,
                       BiConsumer<Long,SurveyRecording> recordingListener, long timeOffset)
    {
        mTuner = tuner;
        mSettings = context.settings();
        mModel = model;
        mSurveyFolder = model.getFolder();
        mTimeOffset = timeOffset;
        mDiskBudget = diskBudget;
        mRecordingListener = recordingListener;
        mProcessingManager = new ChannelProcessingManager(context.channelMapModel(), null, this::getSource,
            context.aliasModel(), context.settings());
        mProcessingManager.setTrafficChannelsAllowed(false);
        mProcessingManager.addAudioSegmentListener(this);
    }

    /**
     * Decode configuration for the entry's protocol, or null when it has none
     */
    static DecodeConfiguration getDecodeConfiguration(SurveyEntry entry)
    {
        String protocol = entry.getProtocol();

        if(protocol == null)
        {
            return null;
        }

        if(protocol.startsWith(SurveyFingerprint.ANALOG_FM) || protocol.equals(SurveyFingerprint.PAGER))
        {
            return getNBFMConfiguration(entry);
        }

        return CandidateFactory.createDecodeConfiguration(protocol);
    }

    /**
     * NBFM decoder for the entry, 25 kHz wide when the signal is wider than a 12.5 kHz channel's FM
     */
    static DecodeConfigNBFM getNBFMConfiguration(SurveyEntry entry)
    {
        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setBandwidth(entry.getBandwidth() > WIDE_FM_BANDWIDTH ? DecodeConfigAnalog.Bandwidth.BW_25_0 :
            DecodeConfigAnalog.Bandwidth.BW_12_5);
        return config;
    }

    /**
     * Indicates if the entry gets a voice channel: an identified signal with a decoder, that isn't a control or data
     * channel
     */
    static boolean isVoiceCandidate(SurveyEntry entry)
    {
        return entry.getStatus() == SurveyEntry.Status.IDENTIFIED &&
            !OpenSkyCandidate.NAME.equals(entry.getProtocol()) && //Raw FM monitoring only
            (entry.getChannelType() == null || !NO_VOICE_CHANNEL_TYPES.contains(entry.getChannelType())) &&
            getDecodeConfiguration(entry) != null;
    }

    /**
     * Scrambling parameters of a P25 Phase 2 entry: its NAC, with the WACN and system of the survey's P25 entry that
     * has the same NAC, or null when the survey doesn't have them
     */
    static ScrambleParameters getScrambleParameters(SurveyEntry entry, Collection<SurveyEntry> entries)
    {
        Integer nac = parseHex(entry.getDetails().get("NAC"));

        if(nac == null)
        {
            return null;
        }

        for(SurveyEntry other: entries)
        {
            Integer wacn = parseHex(other.getDetails().get("WACN"));
            Integer system = parseHex(other.getDetails().get("System"));

            if(wacn != null && system != null && nac.equals(parseHex(other.getDetails().get("NAC"))))
            {
                return new ScrambleParameters(wacn, system, nac);
            }
        }

        return null;
    }

    /**
     * Value of a detail written as decimal/xHEX, e.g. 481/x1E1, or null
     */
    private static Integer parseHex(String detail)
    {
        if(detail == null)
        {
            return null;
        }

        int x = detail.indexOf("/x");

        try
        {
            return x >= 0 ? Integer.parseInt(detail.substring(x + 2).trim(), 16) : Integer.parseInt(detail.trim());
        }
        catch(NumberFormatException e)
        {
            return null;
        }
    }

    /**
     * Runs voice channels for the window's identified signals, up to the maximum, and stops the channels of the
     * signals no longer listed.  Call only from the survey thread.
     * @param entries in the window
     * @param maximum number of channels
     */
    public void update(Collection<SurveyEntry> entries, int maximum)
    {
        Set<Integer> wanted = new HashSet<>();

        for(SurveyEntry entry: entries)
        {
            if(wanted.size() < maximum && isVoiceCandidate(entry))
            {
                wanted.add(entry.getId());
            }
        }

        for(Integer id: new ArrayList<>(mChannels.keySet()))
        {
            if(!wanted.contains(id))
            {
                stop(mChannels.remove(id));
            }
        }

        for(SurveyEntry entry: entries)
        {
            if(wanted.contains(entry.getId()) && !mChannels.containsKey(entry.getId()))
            {
                Channel channel = createChannel(entry);

                //A Phase 2 channel can't descramble its calls until the survey has its system's control channel
                if(channel.getDecodeConfiguration() instanceof DecodeConfigP25Phase2 phase2 &&
                   phase2.getScrambleParameters() == null)
                {
                    continue;
                }

                try
                {
                    mProcessingManager.start(channel);
                    mChannels.put(entry.getId(), channel);
                }
                catch(Exception e)
                {
                    mLog.debug("Survey voice channel not started at " + entry.getFrequency() + ": " + e.getMessage());
                }
            }
        }
    }

    /**
     * Number of voice channels running, not counting followed traffic channels
     */
    public int getChannelCount()
    {
        return mChannels.size();
    }

    /**
     * Stops every channel, e.g. before the tuner moves to another window
     */
    public void stopAll()
    {
        for(Channel channel: new ArrayList<>(mChannels.values()))
        {
            stop(channel);
        }

        mChannels.clear();

        //Traffic channels that the control channels started
        for(Channel channel: new ArrayList<>(mProcessingManager.getProcessingChannels()))
        {
            stop(channel);
        }
    }

    /**
     * Stops every channel and the processing manager
     */
    public void dispose()
    {
        stopAll();
        mProcessingManager.shutdown();
        mProcessingManager.removeAudioSegmentListener(this);
    }

    private void stop(Channel channel)
    {
        if(channel != null)
        {
            try
            {
                mProcessingManager.stop(channel);
            }
            catch(Exception e)
            {
                mLog.debug("Error stopping survey voice channel", e);
            }
        }
    }

    private Channel createChannel(SurveyEntry entry)
    {
        Channel channel = SurveyPlaylist.createChannel(entry, SYSTEM);

        if(channel.getDecodeConfiguration() instanceof DecodeConfigP25Phase2 phase2)
        {
            phase2.setScrambleParameters(getScrambleParameters(entry, mModel.getResults().getEntries()));
        }

        return channel;
    }

    /**
     * Sources a channel from the reserved tuner, but only inside the tuner's current window: a channel outside it would
     * make the channelizer retune the tuner and move the survey's window
     */
    private Source getSource(SourceConfiguration configuration, ChannelSpecification specification, String threadName)
    {
        if(!(configuration instanceof SourceConfigTuner tunerConfiguration))
        {
            return null;
        }

        TunerController controller = mTuner.getTunerController();
        TunerChannel tunerChannel = tunerConfiguration.getTunerChannel(specification.getBandwidth());
        long half = controller.getUsableBandwidth() / 2;
        long center = controller.getFrequency();

        if(tunerChannel.getMinFrequency() < center - half || tunerChannel.getMaxFrequency() > center + half)
        {
            return null;
        }

        TunerChannelSource source = mTuner.getChannelSourceManager().getSource(tunerChannel, specification,
            threadName);

        if(source != null)
        {
            source.setTunerName(mTuner.getPreferredName());
            source.setNoiseFloorEstimator(controller.getNoiseFloorEstimator());
            source.setChannelRotationHold(controller::isChannelRotationHeld);
        }

        return source;
    }

    /**
     * Receives each call's audio segment, and records it to the survey folder when the call ends
     */
    @Override
    public void receive(AudioSegment audioSegment)
    {
        AtomicBoolean handled = new AtomicBoolean();
        Runnable finish = () -> {
            if(handled.compareAndSet(false, true))
            {
                ThreadPool.CACHED.execute(() -> record(audioSegment));
            }
        };

        audioSegment.completeProperty().addListener((observable, oldValue, complete) -> {
            if(complete)
            {
                finish.run();
            }
        });

        //Completed before the listener was added
        if(audioSegment.isComplete())
        {
            finish.run();
        }
    }

    /**
     * Records a completed call, then releases the audio segment
     */
    private void record(AudioSegment audioSegment)
    {
        try
        {
            if(!audioSegment.hasAudio() || audioSegment.isEncrypted())
            {
                return;
            }

            //About 2 kB per second of 16 kbps MP3
            long estimate = audioSegment.getDuration() * 2;

            if(mDiskBudget.isFull(estimate))
            {
                return;
            }

            long frequency = getFrequency(audioSegment);

            if(isDuplicate(audioSegment, frequency))
            {
                return;
            }

            Path folder = mSurveyFolder.resolve(FOLDER);
            Files.createDirectories(folder);
            Path file = folder.resolve(getFileName(audioSegment, frequency));
            AudioSegmentRecorder.record(audioSegment, file, RecordFormat.MP3, mSettings);
            long bytes = Files.size(file);
            mDiskBudget.recorded(bytes);
            String relative = mSurveyFolder.relativize(file).toString().replace('\\', '/');
            mRecordingListener.accept(frequency, new SurveyRecording(SurveyRecording.Type.AUDIO, relative,
                audioSegment.getStartTimestamp() + mTimeOffset, audioSegment.getDuration(), bytes));
        }
        catch(Exception e)
        {
            mLog.error("Unable to record survey call audio", e);
        }
        finally
        {
            audioSegment.decrementConsumerCount();
        }
    }

    /**
     * Indicates if the call duplicates a call already recorded: the same frequency and talkgroup, starting at about the
     * same time.  Remembers the call otherwise.
     */
    private synchronized boolean isDuplicate(AudioSegment audioSegment, long frequency)
    {
        Identifier to = audioSegment.getIdentifierCollection().getToIdentifier();
        String key = frequency + "|" + (to != null ? to.toString() : "");
        long start = audioSegment.getStartTimestamp();
        Long previous = mRecentCalls.get(key);

        //Forget calls that can't be duplicated any more
        mRecentCalls.values().removeIf(time -> Math.abs(start - time) > DUPLICATE_WINDOW_MILLIS * 30);

        if(previous != null && Math.abs(start - previous) <= DUPLICATE_WINDOW_MILLIS)
        {
            return true;
        }

        mRecentCalls.put(key, start);
        return false;
    }

    /**
     * Channel frequency of the call, or 0
     */
    private static long getFrequency(AudioSegment audioSegment)
    {
        for(Identifier identifier: audioSegment.getIdentifierCollection().getIdentifiers(Form.CHANNEL_FREQUENCY))
        {
            if(identifier.getValue() instanceof Long frequency && frequency > 0)
            {
                return frequency;
            }
        }

        return 0;
    }

    /**
     * Unique file name for a call: its start time, frequency and talkgroup
     */
    private synchronized String getFileName(AudioSegment audioSegment, long frequency)
    {
        Identifier to = audioSegment.getIdentifierCollection().getToIdentifier();
        String talkgroup = to != null ? to.toString().replaceAll("[^A-Za-z0-9._-]+", "-") : "Unknown";

        if(talkgroup.length() > 40)
        {
            talkgroup = talkgroup.substring(0, 40);
        }

        LocalDateTime start = LocalDateTime.ofInstant(Instant.ofEpochMilli(audioSegment.getStartTimestamp() +
            mTimeOffset), ZoneId.systemDefault());
        return start.format(FILE_TIME) + "_" + frequency + "_" + talkgroup + "_" + (++mFileIndex) +
            RecordFormat.MP3.getExtension();
    }

    /**
     * Decoder resources for the survey's voice channels
     * @param aliasModel for aliasing the call identifiers
     * @param channelMapModel for the decoders that use channel maps
     * @param settings for the decoders and the MP3 encoder
     */
    public record Context(AliasModel aliasModel, ChannelMapModel channelMapModel, Settings settings)
    {
    }
}
