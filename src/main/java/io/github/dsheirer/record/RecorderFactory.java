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

package io.github.dsheirer.record;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.dmr.audio.DMRCallSequenceRecorder;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSProVoiceCallSequenceRecorder;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.module.decode.nxdn.audio.NXDNCallSequenceRecorder;
import io.github.dsheirer.module.decode.dpmr.audio.DPMRCallSequenceRecorder;
import io.github.dsheirer.module.decode.dstar.audio.DSTARCallSequenceRecorder;
import io.github.dsheirer.module.decode.ysf.audio.YSFCallSequenceRecorder;
import io.github.dsheirer.module.decode.p25.audio.P25P1CallSequenceRecorder;
import io.github.dsheirer.module.decode.p25.audio.P25P2CallSequenceRecorder;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.record.binary.BinaryRecorder;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.record.wave.ComplexSamplesWaveRecorder;
import io.github.dsheirer.record.wave.IRecordingStatusListener;
import io.github.dsheirer.record.wave.NativeBufferWaveRecorder;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfigTunerMultipleFrequency;
import io.github.dsheirer.source.wave.IQRecording;
import io.github.dsheirer.util.StringUtils;
import io.github.dsheirer.util.TimeStamp;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Factory for creating recorder modules.
 */
public class RecorderFactory
{
    public static final float BASEBAND_SAMPLE_RATE = 25000.0f; //Default sample rate - source can override

    /**
     * Tuner type token used in SDRSharp (.iq) file names for channel baseband recordings, since a channel is a
     * down-converted (decimated) slice of a tuner's spectrum rather than a tuner's raw output.
     */
    public static final String CHANNEL_TUNER_TYPE = "SDRTRUNK";

    /**
     * Creates recorder modules based on the channel configuration details
     * @param settings
     * @param channel
     * @return
     */
    public static List<Module> getRecorders(Settings settings, Channel channel)
    {
        List<Module> recorderModules = new ArrayList<>();

        for(RecorderType recorderType: channel.getRecordConfiguration().getRecorders())
        {
            long frequency = getFrequency(channel);

            switch(recorderType)
            {
                case BASEBAND:
                    if(channel.isStandardChannel())
                    {
                        RecordConfiguration recordConfig = channel.getRecordConfiguration();
                        BasebandRecordMode mode = recordConfig.getBasebandRecordMode();
                        Integer threshold = mode == BasebandRecordMode.MANUAL ? recordConfig.getBasebandSquelchDb() : null;

                        if(mode == BasebandRecordMode.MANUAL && threshold == null)
                        {
                            mode = BasebandRecordMode.CONTINUOUS;
                        }

                        double bandwidth = mode == BasebandRecordMode.MANUAL ?
                            channel.getDecodeConfiguration().getChannelSpecification().getBandwidth() : 0;
                        recorderModules.add(getBasebandRecorder(channel.toString(), frequency, settings, mode, threshold,
                            bandwidth));
                    }
                    break;
                case DEMODULATED_BIT_STREAM:
                    if(channel.isStandardChannel() && channel.getDecodeConfiguration().getDecoderType().providesBitstream())
                    {
                        recorderModules.add(new BinaryRecorder(getRecordingBasePath(settings),
                                StringUtils.replaceIllegalCharacters(channel.toString()),
                                channel.getDecodeConfiguration().getDecoderType().getProtocol(),
                                channel.getDecodeConfiguration().getBitRate(),
                                frequency));
                    }
                    break;
                case TRAFFIC_BASEBAND:
                    if(channel.isTrafficChannel())
                    {
                        recorderModules.add(getBasebandRecorder(channel.toString(), frequency, settings));
                    }
                    break;
                case TRAFFIC_DEMODULATED_BIT_STREAM:
                    //An EDACS traffic channel for an analog call uses the NBFM decoder, which has no bit stream
                    if(channel.isTrafficChannel() && channel.getDecodeConfiguration().getDecoderType().providesBitstream() &&
                        !isEdacsAnalog(channel))
                    {
                        recorderModules.add(new BinaryRecorder(getRecordingBasePath(settings),
                                StringUtils.replaceIllegalCharacters(channel.toString()),
                                channel.getDecodeConfiguration().getDecoderType().getProtocol(),
                                channel.getDecodeConfiguration().getBitRate(),
                                frequency));
                    }
                    break;
                case MBE_CALL_SEQUENCE:
                    if(channel.isStandardChannel() && channel.getSourceConfiguration() instanceof SourceConfigTuner)
                    {

                        switch(channel.getDecodeConfiguration().getDecoderType())
                        {
                            case DMR:
                                recorderModules.add(new DMRCallSequenceRecorder(settings, frequency,
                                        channel.getSystem(), channel.getSite()));
                                break;
                            case NXDN:
                                recorderModules.add(new NXDNCallSequenceRecorder(settings, frequency,
                                        channel.getSystem(), channel.getSite()));
                                break;
                            case YSF:
                                recorderModules.add(new YSFCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case DPMR:
                                recorderModules.add(new DPMRCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case DSTAR:
                                recorderModules.add(new DSTARCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case P25_PHASE1:
                                recorderModules.add(new P25P1CallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case P25_PHASE2:
                                recorderModules.add(new P25P2CallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                        }
                    }
                    break;
                case TRAFFIC_MBE_CALL_SEQUENCE:
                    if(channel.isTrafficChannel() && channel.getSourceConfiguration() instanceof SourceConfigTuner)
                    {
                        switch(channel.getDecodeConfiguration().getDecoderType())
                        {
                            case DMR:
                                recorderModules.add(new DMRCallSequenceRecorder(settings, frequency,
                                        channel.getSystem(), channel.getSite()));
                                break;
                            case EDACS:
                                //An EDACS traffic channel for an analog call has no voice frames to record
                                if(!isEdacsAnalog(channel))
                                {
                                    recorderModules.add(new EDACSProVoiceCallSequenceRecorder(settings, frequency,
                                        channel.getSystem(), channel.getSite()));
                                }
                                break;
                            case NXDN:
                                recorderModules.add(new NXDNCallSequenceRecorder(settings, frequency,
                                        channel.getSystem(), channel.getSite()));
                                break;
                            case YSF:
                                recorderModules.add(new YSFCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case DPMR:
                                recorderModules.add(new DPMRCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case DSTAR:
                                recorderModules.add(new DSTARCallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case P25_PHASE1:
                                recorderModules.add(new P25P1CallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                            case P25_PHASE2:
                                recorderModules.add(new P25P2CallSequenceRecorder(settings, frequency,
                                    channel.getSystem(), channel.getSite()));
                                break;
                        }
                    }
                    break;
            }
        }

        return recorderModules;
    }

    /**
     * Indicates if the channel is an EDACS channel for analog voice, which uses the NBFM decoder.
     */
    private static boolean isEdacsAnalog(Channel channel)
    {
        return channel.getDecodeConfiguration() instanceof DecodeConfigEDACS edacs &&
            edacs.getVoiceMode() == VoiceMode.ANALOG;
    }

    /**
     * Extract the frequency from the channel configuration
     * @param channel with a source configuration
     * @return frequency
     */
    private static long getFrequency(Channel channel)
    {
        if(channel.getSourceConfiguration() instanceof SourceConfigTuner)
        {
            return ((SourceConfigTuner)channel.getSourceConfiguration()).getFrequency();
        }
        else if(channel.getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency)
        {
            return ((SourceConfigTunerMultipleFrequency)channel.getSourceConfiguration()).getFrequencies().get(0);
        }

        return 0;
    }

    /**
     * Base path to recordings folder
     */
    public static Path getRecordingBasePath(Settings settings)
    {
        return settings.getDirectorySettings().getDirectoryRecording();
    }

    /**
     * Constructs a channel baseband recorder for use in a processing chain, using the user's preferred baseband
     * recording format.
     * @param channelName for the file name
     * @param frequency of the channel
     * @param settings for the recording directory and baseband record format
     */
    public static ComplexSamplesWaveRecorder getBasebandRecorder(String channelName, long frequency, Settings settings)
    {
        return getBasebandRecorder(channelName, frequency, settings, BasebandRecordMode.CONTINUOUS, null, 0);
    }

    private static ComplexSamplesWaveRecorder getBasebandRecorder(String channelName, long frequency, Settings settings,
                                                                 BasebandRecordMode mode, Integer threshold,
                                                                 double bandwidth)
    {
        BasebandRecordFormat format = settings.getRecordSettings().getBasebandRecordFormat();
        Path directory = getRecordingBasePath(settings);
        String label = StringUtils.replaceIllegalCharacters(channelName);

        if(format.isRawIQ())
        {
            return new ComplexSamplesWaveRecorder(BASEBAND_SAMPLE_RATE, format,
                sampleRate -> getIQRecordingPath(directory, label, CHANNEL_TUNER_TYPE, frequency, sampleRate,
                    format.getExtension()),
                mode, threshold, bandwidth);
        }
        else if(mode != BasebandRecordMode.CONTINUOUS)
        {
            return new ComplexSamplesWaveRecorder(BASEBAND_SAMPLE_RATE, format,
                sampleRate -> getWaveRecordingPath(directory, TimeStamp.getTimeStamp("_"), frequency, label),
                mode, threshold, bandwidth);
        }

        StringBuilder sb = new StringBuilder();
        sb.append(directory);
        sb.append(File.separator);
        sb.append(TimeStamp.getTimeStamp("_"));
        sb.append("_");
        sb.append(frequency);
        sb.append("_");
        sb.append(label).append("_baseband");

        return new ComplexSamplesWaveRecorder(BASEBAND_SAMPLE_RATE, sb.toString());
    }

    /**
     * Versions the sanitized channel label when multiple transmissions start in the same second.
     */
    public static Path getWaveRecordingPath(Path directory, String timestamp, long frequency, String label)
    {
        String prefix = timestamp + "_" + frequency + "_" + label;
        Path path = directory.resolve(prefix + "_baseband.wav");

        for(int version = 2; Files.exists(path); version++)
        {
            path = directory.resolve(prefix + "-v" + version + "_baseband.wav");
        }

        return path;
    }

    /**
     * Constructs a tuner baseband recorder, using the user's preferred baseband recording format.
     * @param tunerName (e.g. tuner class AIRSPY) used in the file name
     * @param frequency tuner center frequency
     * @param settings for the recording directory and baseband record format
     * @param statusListener to receive recording status updates
     */
    public static NativeBufferWaveRecorder getTunerRecorder(String tunerName, long frequency,
                                                            Settings settings,
                                                            IRecordingStatusListener statusListener)
    {
        BasebandRecordFormat format = settings.getRecordSettings().getBasebandRecordFormat();
        Path directory = getRecordingBasePath(settings);
        String tuner = StringUtils.replaceIllegalCharacters(tunerName);

        if(format.isRawIQ())
        {
            return new NativeBufferWaveRecorder(BASEBAND_SAMPLE_RATE, format,
                sampleRate -> getIQRecordingPath(directory, null, tuner, frequency, sampleRate,
                    format.getExtension()), statusListener);
        }

        StringBuilder sb = new StringBuilder();
        sb.append(directory);
        sb.append(File.separator).append(tuner).append("_").append(frequency).append("_baseband");
        return new NativeBufferWaveRecorder(BASEBAND_SAMPLE_RATE, sb.toString(), statusListener);
    }

    /**
     * Creates a unique raw I/Q (.iq, .cs16, .cu8, .cs8, .cf32) recording file path, time stamped with the current time.  If the
     * file already exists, a version suffix is appended to the label to keep the file name parseable.
     * @param directory for the recording
     * @param label optional label (e.g. channel name)
     * @param tunerType for the file name
     * @param frequency center frequency
     * @param sampleRate of the recording
     * @param extension for the file (e.g. .iq or .cf32)
     * @return unique path
     * @throws IOException if a unique path can't be created
     */
    static Path getIQRecordingPath(Path directory, String label, String tunerType, long frequency, double sampleRate,
                                   String extension)
        throws IOException
    {
        LocalDateTime now = LocalDateTime.now();
        Path path = directory.resolve(IQRecording.createFileName(now, label, tunerType, frequency, sampleRate,
            extension));

        for(int version = 2; Files.exists(path); version++)
        {
            if(version > 20)
            {
                throw new IOException("Unable to create a unique file name for recording - exceeded 20 versioning attempts");
            }

            String versionedLabel = (label == null || label.isBlank()) ? "v" + version : label + "-v" + version;
            path = directory.resolve(IQRecording.createFileName(now, versionedLabel, tunerType, frequency,
                sampleRate, extension));
        }

        return path;
    }
}
