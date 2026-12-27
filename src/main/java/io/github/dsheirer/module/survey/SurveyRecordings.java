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

import io.github.dsheirer.source.wave.ComplexWaveSource;
import io.github.dsheirer.source.wave.IQRecording;
import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import javax.sound.sampled.AudioInputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Baseband recordings that a survey can replay: the application's tuner recordings
 * (TUNER_123456789_baseband_yyyyMMdd_HHmmss.wav), its channel recordings
 * (yyyyMMdd_HHmmss_123456789_System_Site_Channel_1_baseband.wav), the baseband that surveys capture
 * (RF_123456789_yyyyMMdd_HHmmss.wav) and SDRSharp I/Q recordings.  A recording's survey results are kept
 * in a folder next to the recording.
 */
public final class SurveyRecordings
{
    /**
     * Suffix of the folder, next to a recording, that holds the recording's survey
     */
    public static final String FOLDER_SUFFIX = "_survey";
    private static final Pattern TUNER_RECORDING = Pattern.compile(".*_(\\d+)_baseband_(\\d{8}_\\d{6})\\.wav",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern CHANNEL_RECORDING = Pattern.compile("(\\d{8}_\\d{6})_(\\d+)_(?:.*_)?baseband\\.wav",
        Pattern.CASE_INSENSITIVE);
    private static final Pattern RF_RECORDING = Pattern.compile("RF_(\\d+)_(\\d{8}_\\d{6})(?:_\\d+)?\\.wav",
        Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private SurveyRecordings()
    {
    }

    /**
     * Center frequency of a tuner recording, from its file name
     * @return frequency in Hertz, or 0 when the file name doesn't have one
     */
    public static long getCenterFrequency(Path recording)
    {
        if(IQRecording.hasIQExtension(recording.toFile()))
        {
            IQRecording iq = IQRecording.parse(recording.toFile());
            return iq != null ? iq.getCenterFrequency() : 0;
        }

        String name = recording.getFileName().toString();
        Matcher m = TUNER_RECORDING.matcher(name);
        Matcher channel = CHANNEL_RECORDING.matcher(name);
        Matcher rf = RF_RECORDING.matcher(name);
        String frequency = m.matches() ? m.group(1) : channel.matches() ? channel.group(2) :
            rf.matches() ? rf.group(1) : null;

        if(frequency != null)
        {
            try
            {
                return Long.parseLong(frequency);
            }
            catch(NumberFormatException e)
            {
                return 0;
            }
        }

        return 0;
    }

    /**
     * Start time of a tuner recording, from its file name
     * @return milliseconds since the epoch, or 0 when the file name doesn't have one
     */
    public static long getStartTime(Path recording)
    {
        String name = recording.getFileName().toString();
        Matcher m = TUNER_RECORDING.matcher(name);
        Matcher channel = CHANNEL_RECORDING.matcher(name);
        Matcher rf = RF_RECORDING.matcher(name);
        String timestamp = m.matches() ? m.group(2) : channel.matches() ? channel.group(1) :
            rf.matches() ? rf.group(2) : null;

        if(timestamp != null)
        {
            try
            {
                return LocalDateTime.parse(timestamp, TIMESTAMP).atZone(ZoneId.systemDefault()).toInstant()
                    .toEpochMilli();
            }
            catch(Exception e)
            {
                return 0;
            }
        }

        //SDRSharp: yyyyMMdd-HHmmss_label...
        if(IQRecording.hasIQExtension(recording.toFile()) && name.length() >= 15)
        {
            try
            {
                return LocalDateTime.parse(name.substring(0, 15), DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                    .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
            }
            catch(Exception e)
            {
                return 0;
            }
        }

        return 0;
    }

    /**
     * Length of a recording, from its sample count and rate
     * @return milliseconds, or 0 when unknown
     */
    public static long getLengthMillis(Path recording)
    {
        try(AudioInputStream stream = ComplexWaveSource.getAudioInputStream(recording.toFile()))
        {
            long frames = stream.getFrameLength();
            float sampleRate = stream.getFormat().getSampleRate();

            if(frames > 0 && sampleRate > 0)
            {
                return Math.round(frames * 1000.0 / sampleRate);
            }
        }
        catch(Exception e)
        {
            //Unknown
        }

        return 0;
    }

    /**
     * Indicates if the file is a tuner recording that a survey can replay
     */
    public static boolean isTunerRecording(Path file)
    {
        return Files.isRegularFile(file) && getCenterFrequency(file) > 0;
    }

    /**
     * Folder, next to the recording, that holds the recording's survey
     */
    public static Path getSurveyFolder(Path recording)
    {
        String name = recording.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return recording.resolveSibling(base + FOLDER_SUFFIX);
    }

    /**
     * Indicates if the recording has a completed survey
     */
    public static boolean isSurveyed(Path recording)
    {
        Path results = getSurveyFolder(recording).resolve(SurveyResults.FILE_NAME);

        if(!Files.isRegularFile(results))
        {
            return false;
        }

        try
        {
            return SurveyResults.load(results).getState() == SurveyResults.State.COMPLETE;
        }
        catch(Exception e)
        {
            return false;
        }
    }

    /**
     * Finds the tuner recordings in a folder, sorted by path.  Survey folders are skipped, so the short recordings a
     * survey makes of its signals aren't surveyed.
     * @param folder to search
     * @param includeSubfolders to search the folders inside the folder too
     * @return recordings
     */
    public static List<Path> find(Path folder, boolean includeSubfolders) throws IOException
    {
        List<Path> recordings = new ArrayList<>();

        Files.walkFileTree(folder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), Integer.MAX_VALUE, new SimpleFileVisitor<>()
        {
            @Override
            public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
            {
                if(directory.equals(folder))
                {
                    return FileVisitResult.CONTINUE;
                }

                if(!includeSubfolders || directory.getFileName().toString().endsWith(FOLDER_SUFFIX))
                {
                    return FileVisitResult.SKIP_SUBTREE;
                }

                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes)
            {
                if(attributes.isRegularFile() && getCenterFrequency(file) > 0)
                {
                    recordings.add(file);
                }

                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e)
            {
                //Unreadable folders and files, and links that loop, are skipped
                return FileVisitResult.CONTINUE;
            }
        });

        recordings.sort(Comparator.naturalOrder());
        return recordings;
    }
}
