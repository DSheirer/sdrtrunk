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

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.database.call.CallRecord;
import io.github.dsheirer.database.call.RecordingState;
import io.github.dsheirer.settings.Settings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class CallRecorderTest
{
    @TempDir
    Path mTempDir;

    /**
     * A recording is written to a .part file during the call and renamed to its final name when the call completes,
     * so that software watching the recordings folder only sees completed recordings.
     */
    @Test
    public void recordingIsPartialUntilComplete() throws Exception
    {
        CallRecorder recorder = new CallRecorder(new Settings())
        {
            @Override
            public Path getRecordingBasePath()
            {
                return mTempDir;
            }
        };

        AudioSegment segment = new AudioSegment(new AliasList("test"), 0);
        segment.recordAudioProperty().set(true);

        for(int x = 0; x < 20; x++)
        {
            segment.addAudio(tone());
        }

        //Past the wait for the TO identifier
        segment.completeProperty().set(true);

        CallRecord call = new CallRecord();
        CallRecorder.Recording recording = recorder.createRecording(segment);
        recording.update(call);

        assertEquals(RecordingState.RECORDING, call.getRecordingState());
        Path partial = Path.of(call.getFilePath());
        assertTrue(PartialRecordings.isPartial(call.getFilePath()), "in progress recording is a .part file");
        assertTrue(Files.exists(partial));
        assertTrue(PartialRecordings.isActive(partial));
        assertTrue(partial.startsWith(mTempDir));

        recording.complete(call);

        assertEquals(RecordingState.RECORDED, call.getRecordingState());
        Path completed = Path.of(call.getFilePath());
        assertEquals(PartialRecordings.finalPath(partial), completed);
        assertTrue(completed.toString().endsWith(".mp3") || completed.toString().endsWith(".wav"));
        assertTrue(Files.exists(completed));
        assertEquals(Files.size(completed), call.getFileSize());
        assertFalse(Files.exists(partial));
        assertFalse(PartialRecordings.isActive(partial));

        try(Stream<Path> files = Files.walk(mTempDir))
        {
            assertTrue(files.noneMatch(path -> path.toString().endsWith(PartialRecordings.SUFFIX) ||
                path.toString().endsWith(".tmp")), "no partial or temporary files are left");
        }
    }

    private static float[] tone()
    {
        float[] samples = new float[160];

        for(int x = 0; x < samples.length; x++)
        {
            samples[x] = (float)(0.5 * Math.sin(2 * Math.PI * 1000 * x / 8000.0));
        }

        return samples;
    }
}
