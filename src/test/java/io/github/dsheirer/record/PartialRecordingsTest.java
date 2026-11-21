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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class PartialRecordingsTest
{
    @TempDir
    Path mTempDir;

    @Test
    public void paths()
    {
        Path recording = mTempDir.resolve("20261205_101500_TO_1234.mp3");
        Path partial = PartialRecordings.partialPath(recording);
        assertEquals("20261205_101500_TO_1234.mp3.part", partial.getFileName().toString());
        assertTrue(PartialRecordings.isPartial(partial.toString()));
        assertFalse(PartialRecordings.isPartial(recording.toString()));
        assertFalse(PartialRecordings.isPartial(null));
        assertEquals(recording, PartialRecordings.finalPath(partial));
    }

    @Test
    public void taken() throws Exception
    {
        Path recording = mTempDir.resolve("a.wav");
        assertFalse(PartialRecordings.isTaken(recording));
        Files.writeString(PartialRecordings.partialPath(recording), "x");
        assertTrue(PartialRecordings.isTaken(recording), "a partial file reserves the name");
    }

    @Test
    public void complete() throws Exception
    {
        Path recording = mTempDir.resolve("a.mp3");
        Path partial = PartialRecordings.partialPath(recording);
        Files.writeString(partial, "audio");

        assertEquals(recording, PartialRecordings.complete(partial));
        assertFalse(Files.exists(partial));
        assertEquals("audio", Files.readString(recording));
    }

    @Test
    public void completeNeverReplacesExistingRecording() throws Exception
    {
        Path recording = mTempDir.resolve("a.mp3");
        Files.writeString(recording, "existing");
        Files.writeString(mTempDir.resolve("a_V2.mp3"), "existing 2");
        Path partial = PartialRecordings.partialPath(recording);
        Files.writeString(partial, "new");

        Path completed = PartialRecordings.complete(partial);
        assertEquals(mTempDir.resolve("a_V3.mp3"), completed);
        assertEquals("existing", Files.readString(recording));
        assertEquals("new", Files.readString(completed));
    }

    @Test
    public void sweep() throws Exception
    {
        Path folder = Files.createDirectories(mTempDir.resolve("Metro").resolve("2026-12-06"));
        Path orphan = old(Files.writeString(folder.resolve("a.mp3.part"), "audio"));
        Path empty = old(Files.writeString(folder.resolve("b.wav.part"), ""));
        Path temporary = old(Files.writeString(folder.resolve("c.mp3.part.tmp"), "rewrite"));
        Path collision = old(Files.writeString(mTempDir.resolve("d.mp3.part"), "new"));
        Files.writeString(mTempDir.resolve("d.mp3"), "existing");
        Path active = old(Files.writeString(folder.resolve("e.mp3.part"), "writing"));
        Path activeTemporary = old(Files.writeString(folder.resolve("e.mp3.part.tmp"), "rewriting"));
        Path recent = Files.writeString(folder.resolve("f.mp3.part"), "another process");
        Path recording = old(Files.writeString(folder.resolve("g.mp3"), "done"));
        PartialRecordings.setActive(active);

        try
        {
            PartialRecordings.SweepResult result = PartialRecordings.sweep(mTempDir,
                PartialRecordings.SWEEP_MINIMUM_AGE_MS);
            assertEquals(new PartialRecordings.SweepResult(2, 2, 0), result);

            assertFalse(Files.exists(orphan));
            assertEquals("audio", Files.readString(folder.resolve("a.mp3")));
            assertFalse(Files.exists(empty));
            assertFalse(Files.exists(folder.resolve("b.wav")), "an empty partial file is deleted, not renamed");
            assertFalse(Files.exists(temporary));
            assertEquals("existing", Files.readString(mTempDir.resolve("d.mp3")));
            assertEquals("new", Files.readString(mTempDir.resolve("d_V2.mp3")));
            assertFalse(Files.exists(collision));
            assertTrue(Files.exists(active), "a partial file that is being written is left alone");
            assertTrue(Files.exists(activeTemporary));
            assertTrue(Files.exists(recent), "a recently modified partial file is left alone");
            assertEquals("done", Files.readString(recording));
        }
        finally
        {
            PartialRecordings.clearActive(active);
        }
    }

    @Test
    public void sweepMissingFolder()
    {
        assertEquals(new PartialRecordings.SweepResult(0, 0, 0),
            PartialRecordings.sweep(mTempDir.resolve("missing"), 0));
        assertEquals(new PartialRecordings.SweepResult(0, 0, 0), PartialRecordings.sweep(null, 0));
    }

    /**
     * Sets the modified time of the file past the sweep minimum age.
     */
    private static Path old(Path file) throws Exception
    {
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis() - 10 * 60_000));
        return file;
    }

    @Test
    public void active()
    {
        Path partial = mTempDir.resolve("b.mp3.part");
        assertFalse(PartialRecordings.isActive(partial));
        PartialRecordings.setActive(partial);
        assertTrue(PartialRecordings.isActive(mTempDir.resolve("x/../b.mp3.part")));
        PartialRecordings.clearActive(partial);
        assertFalse(PartialRecordings.isActive(partial));
    }
}
