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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies the file names of the channel baseband that a survey captures
 */
public class SurveyChannelCaptureTest
{
    @TempDir
    Path mFolder;

    private static long time(int hour, int minute, int second)
    {
        return LocalDateTime.of(2026, 3, 23, hour, minute, second).atZone(ZoneId.systemDefault()).toInstant()
            .toEpochMilli();
    }

    /**
     * Test: a chunk file is named RF_frequency_date_time.wav
     */
    @Test
    void chunkFileName()
    {
        Path file = SurveyChannelCapture.getChunkFile(mFolder, 851075000, time(14, 45, 57) + 250);
        assertEquals("RF_851075000_20260323_144557.wav", file.getFileName().toString());
    }

    /**
     * Test: a chunk that starts in the same second as an existing file gets a number added
     */
    @Test
    void chunkFileNameIsUnique() throws Exception
    {
        long start = time(14, 45, 57);
        Files.createFile(SurveyChannelCapture.getChunkFile(mFolder, 851075000, start));
        Path second = SurveyChannelCapture.getChunkFile(mFolder, 851075000, start);
        assertEquals("RF_851075000_20260323_144557_2.wav", second.getFileName().toString());
        Files.createFile(second);
        assertEquals("RF_851075000_20260323_144557_3.wav",
            SurveyChannelCapture.getChunkFile(mFolder, 851075000, start).getFileName().toString());
    }

    /**
     * Test: a survey's captured baseband can be replayed by a later survey: its frequency and time come from its name
     */
    @Test
    void capturedBasebandIsARecording()
    {
        Path file = mFolder.resolve("RF_851075000_20260323_144557.wav");
        assertEquals(851075000, SurveyRecordings.getCenterFrequency(file));
        assertEquals(time(14, 45, 57), SurveyRecordings.getStartTime(file));
        Path numbered = mFolder.resolve("RF_851075000_20260323_144557_2.wav");
        assertEquals(851075000, SurveyRecordings.getCenterFrequency(numbered));
        assertEquals(time(14, 45, 57), SurveyRecordings.getStartTime(numbered));
    }

    /**
     * Test: the progress duration format
     */
    @Test
    void durationFormat()
    {
        assertEquals("0:00", SurveyEngine.formatDuration(0));
        assertEquals("1:46", SurveyEngine.formatDuration(106_900));
        assertEquals("1:02:03", SurveyEngine.formatDuration(3_723_000));
    }
}
