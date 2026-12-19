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

import io.github.dsheirer.source.wave.IQRecording;
import io.github.dsheirer.source.wave.IQSampleFormat;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class BasebandRecordFormatTest
{
    @TempDir
    Path mTempDir;

    @Test
    void rawFormatsWriteTheSampleTypeTheirExtensionReadsAs()
    {
        for(BasebandRecordFormat format : BasebandRecordFormat.values())
        {
            if(format.isRawIQ())
            {
                Path path = Path.of("recording" + format.getExtension());
                assertTrue(IQRecording.hasIQExtension(path.toFile()), format.name());
                assertEquals(format.getSampleFormat(), IQRecording.getSampleFormat(path.toFile()), format.name());
            }
        }

        assertFalse(BasebandRecordFormat.WAVE.isRawIQ());
        assertEquals(IQSampleFormat.INT16, BasebandRecordFormat.WAVE.getSampleFormat());
    }

    @Test
    void recordingPathUsesFormatExtensionAndStaysUnique() throws Exception
    {
        Path first = RecorderFactory.getIQRecordingPath(mTempDir, "Site 1", "AIRSPY", 851_012_500L, 2_500_000,
            BasebandRecordFormat.CF32.getExtension());
        assertTrue(first.getFileName().toString().endsWith("_AIRSPY_851012500Hz_2.5MSps.cf32"));
        assertNotNull(IQRecording.parse(first.toFile()));

        Files.createFile(first);
        Path second = RecorderFactory.getIQRecordingPath(mTempDir, "Site 1", "AIRSPY", 851_012_500L, 2_500_000,
            BasebandRecordFormat.CF32.getExtension());
        assertTrue(second.getFileName().toString().contains("_Site 1-v2_"));
        assertTrue(second.getFileName().toString().endsWith(".cf32"));
    }
}
