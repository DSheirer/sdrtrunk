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
package io.github.dsheirer.module.decode.tonealert;

import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoderState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StationAlertRecorderTest
{
    private static final int BUFFER = 160;
    private static final long BUFFER_MILLISECONDS = 20;
    private static final long START = 1_766_188_800_000L; //2025-12-20 00:00:00 UTC

    @TempDir
    Path mDirectory;

    /**
     * Drives a gate and a recorder the way the NBFM decoder does, with a stream clock and a wall clock that advance
     * 20 ms per 160 sample buffer.
     */
    private class Harness implements ToneAlertGate.CallControl, StationAlertRecorder.Listener
    {
        long mStream = 1_000_000;
        long mWall = START;
        final List<String> mEvents = new ArrayList<>();
        final StationAlertLog mLog = new StationAlertLog(mDirectory, () -> mWall, ZoneOffset.UTC, null);
        final ToneAlertGate mGate = new ToneAlertGate(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B,
            1.5, 30, new MinitorAlertTone(), this, () -> mStream, () -> false);
        final StationAlertRecorder mRecorder = new StationAlertRecorder("461.575 Station 6", "A/B", mLog,
            () -> mWall, this);

        Harness()
        {
            mGate.setPageListener(mRecorder::pageDetected);
        }

        void feed(float[] audio)
        {
            for(int offset = 0; offset + BUFFER <= audio.length; offset += BUFFER)
            {
                float[] buffer = new float[BUFFER];
                System.arraycopy(audio, offset, buffer, 0, BUFFER);
                advance(BUFFER_MILLISECONDS);
                mRecorder.audio(buffer, mStream);
                mGate.process(buffer);
                mRecorder.update(mGate.isHeldOpen());
            }
        }

        /**
         * Carrier off: time passes with no audio.
         */
        void silence(long milliseconds)
        {
            mGate.carrierLost();

            for(long x = 0; x < milliseconds; x += BUFFER_MILLISECONDS)
            {
                advance(BUFFER_MILLISECONDS);
                mRecorder.update(mGate.isHeldOpen());
            }
        }

        private void advance(long milliseconds)
        {
            mStream += milliseconds;
            mWall += milliseconds;
        }

        @Override
        public void pageDetected(long time, String fileName, int pages)
        {
            mEvents.add("detected " + pages + " " + fileName);
        }

        @Override
        public void pageSaved(StationAlertLog.Page page, String fileName)
        {
            mEvents.add("saved " + page.pages() + " " + fileName);
        }

        @Override
        public void callStart() {}

        @Override
        public void callContinuation() {}

        @Override
        public void callEnd() {}
    }

    @Test
    void pageIsSavedWithTonesAndDispatchAudioUntilTheAudioCloses() throws Exception
    {
        Harness harness = new Harness();
        harness.feed(AudioSignals.voice(10_000));
        assertFalse(harness.mRecorder.isRecording());

        harness.feed(AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B));
        assertTrue(harness.mRecorder.isRecording());
        //The hold ends 30 seconds after the tones, 25 seconds after this dispatch audio
        harness.feed(AudioSignals.voice(5000));
        harness.silence(24_000);
        assertTrue(harness.mRecorder.isRecording(), "still recording inside the 30 second hold");
        harness.silence(2000);
        assertFalse(harness.mRecorder.isRecording());

        //Recording starts 6 seconds before the detection, about 1.3 seconds into the page
        String fileName = "2025-12-20_00-00-05_461.575_Station_6.wav";
        assertEquals(List.of("detected 1 " + fileName, "saved 1 " + fileName), harness.mEvents);

        float[] audio = read(mDirectory.resolve(fileName));
        double seconds = audio.length / 8000.0;
        assertTrue(seconds > 13.0 && seconds < 14.0, "6 s before the detection, rest of the page, 5 s voice: " +
            seconds);
        assertTrue(toneLevel(audio, 5.0, TwoToneDetectorTest.TONE_A) > 0.5, "recording has tone A");
        assertTrue(toneLevel(audio, 6.5, TwoToneDetectorTest.TONE_B) > 0.5, "recording has tone B");
        assertTrue(toneLevel(audio, 2.0, TwoToneDetectorTest.TONE_A) < 0.1, "voice before the page");

        List<String> log = Files.readAllLines(mDirectory.resolve(StationAlertLog.LOG_FILE));
        assertEquals(StationAlertLog.LOG_HEADER, log.get(0));
        assertEquals(2, log.size());
        assertTrue(log.get(1).startsWith("2025-12-20 00:00:05,461.575 Station 6,A/B,1,"), log.get(1));
        assertTrue(log.get(1).endsWith("," + fileName + ",2025-12-20 00:00:11"), "detection time: " + log.get(1));
    }

    @Test
    void repeatedPageInsideTheHoldIsOneRecordingWithTheSilenceKept() throws Exception
    {
        Harness harness = new Harness();
        float[] page = AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B);
        harness.feed(AudioSignals.concat(AudioSignals.voice(2000), page, AudioSignals.voice(1000)));
        harness.silence(10_000);
        harness.feed(AudioSignals.concat(page, AudioSignals.voice(1000)));
        harness.silence(31_000);

        assertEquals(3, harness.mEvents.size(), harness.mEvents.toString());
        assertTrue(harness.mEvents.get(1).startsWith("detected 2 "));
        assertTrue(harness.mEvents.get(2).startsWith("saved 2 "));

        String fileName = harness.mEvents.get(2).substring("saved 2 ".length());
        double seconds = read(mDirectory.resolve(fileName)).length / 8000.0;
        //3.5 s before the detection, 2.5 s rest of the page, 1 s voice, 10 s carrier off, 4 s page, 1 s voice
        assertTrue(seconds > 21.5 && seconds < 22.5, "recording keeps the 10 seconds between pages: " + seconds);
    }

    @Test
    void pagesOlderThan72HoursAreDeleted() throws Exception
    {
        long now = START + Duration.ofDays(10).toMillis();
        StationAlertLog log = new StationAlertLog(mDirectory, () -> now, ZoneOffset.UTC, null);
        Path old = Files.writeString(mDirectory.resolve("old.wav"), "x");
        Path recent = Files.writeString(mDirectory.resolve("recent.wav"), "x");
        Path other = Files.writeString(mDirectory.resolve("notes.txt"), "x");
        Files.setLastModifiedTime(old, FileTime.fromMillis(now - Duration.ofHours(73).toMillis()));
        Files.setLastModifiedTime(recent, FileTime.fromMillis(now - Duration.ofHours(71).toMillis()));
        Files.setLastModifiedTime(other, FileTime.fromMillis(now - Duration.ofHours(100).toMillis()));
        Files.writeString(mDirectory.resolve(StationAlertLog.LOG_FILE), String.join("\n",
            StationAlertLog.LOG_HEADER,
            "2025-12-26 23:00:00,Ch,A/B,1,40.0,old.wav",
            "2025-12-27 01:00:00,Ch,A/B,1,40.0,recent.wav",
            "not a time,Ch,A/B,1,40.0,unknown.wav") + "\n", StandardCharsets.UTF_8);

        log.deleteExpired();

        assertFalse(Files.exists(old));
        assertTrue(Files.exists(recent));
        assertTrue(Files.exists(other), "only recordings are deleted");
        assertEquals(List.of(StationAlertLog.LOG_HEADER, "2025-12-27 01:00:00,Ch,A/B,1,40.0,recent.wav",
            "not a time,Ch,A/B,1,40.0,unknown.wav"), Files.readAllLines(mDirectory.resolve(StationAlertLog.LOG_FILE)));
    }

    @Test
    void pageShowsInTheEventsTab()
    {
        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setToneAlertEnabled(true);
        NBFMDecoderState state = new NBFMDecoderState("461.575 Station 6", config);
        List<String> events = new ArrayList<>();
        List<IDecodeEvent> received = new ArrayList<>();
        state.addDecodeEventListener(event -> {
            received.add(event);
            events.add(event.getEventType() + " " + event.getDetails() + " " + event.getDuration());
        });

        state.receive(new StationAlertMessage(START, StationAlertMessage.State.DETECTED, "A/B", "p.wav", 1, 0));
        state.receive(new StationAlertMessage(START + 4000, StationAlertMessage.State.DETECTED, "A/B", "p.wav", 2,
            0));
        state.receive(new StationAlertMessage(START + 40_000, StationAlertMessage.State.SAVED, "A/B", "p.wav", 2,
            44.0));

        assertEquals(List.of("Page Two-tone page A/B - recording p.wav 0",
            "Page Two-tone page A/B x2 - recording p.wav 4000",
            "Page Two-tone page A/B x2 - saved p.wav 40000"), events);
        assertTrue(received.stream().allMatch(event -> event == received.getFirst()), "one event, updated");
        assertEquals(DecodeEventType.PAGE, received.getFirst().getEventType());
    }

    private static float[] read(Path file) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(file.toFile()))
        {
            assertEquals(8000.0f, stream.getFormat().getSampleRate());
            assertEquals(16, stream.getFormat().getSampleSizeInBits());
            byte[] bytes = stream.readAllBytes();
            ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            float[] audio = new float[bytes.length / 2];

            for(int x = 0; x < audio.length; x++)
            {
                audio[x] = buffer.getShort() / 32768.0f;
            }

            return audio;
        }
    }

    /**
     * Fraction of the energy at the frequency in the 0.2 seconds at the time.
     */
    private static double toneLevel(float[] audio, double seconds, double frequency)
    {
        int start = (int)(seconds * 8000);
        int length = 1600;
        double coefficient = 2.0 * Math.cos(2.0 * Math.PI * frequency / 8000.0);
        double s1 = 0;
        double s2 = 0;
        double energy = 0;

        for(int x = start; x < start + length; x++)
        {
            double s = audio[x] + coefficient * s1 - s2;
            s2 = s1;
            s1 = s;
            energy += audio[x] * audio[x];
        }

        return (s1 * s1 + s2 * s2 - coefficient * s1 * s2) * 2.0 / (length * energy);
    }
}
