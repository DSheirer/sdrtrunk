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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static io.github.dsheirer.module.decode.tonealert.TwoToneDetectorTest.TONE_A;
import static io.github.dsheirer.module.decode.tonealert.TwoToneDetectorTest.TONE_B;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tone log and transmission recordings for checking pages that weren't detected.
 */
public class StationAlertToneLogTest
{
    private static final int BUFFER = 160;
    private static final long START = 1_766_188_800_000L; //2025-12-20 00:00:00 UTC

    @TempDir
    Path mDirectory;

    private class Harness
    {
        long mWall = START;
        final List<StationAlertLog.Tone> mTones = new ArrayList<>();
        final StationAlertLog mLog = new StationAlertLog(mDirectory, () -> mWall, ZoneOffset.UTC, null);
        final StationAlertTransmissionRecorder mTransmissions = new StationAlertTransmissionRecorder("Ch", mLog,
            () -> mWall);
        final TwoToneDetector mDetector = new TwoToneDetector(TONE_A, TONE_B, 1.5, 500, 500,
            new TwoToneDetector.Listener()
            {
                @Override
                public void twoToneDetected() {}

                @Override
                public void twoToneEnded() {}
            });

        final List<StationAlertToneTracker.ToneOut> mToneOuts = new ArrayList<>();

        Harness()
        {
            StationAlertToneTracker tracker = new StationAlertToneTracker("Ch", TONE_A, TONE_B, 1.5, 500, 500,
                () -> mWall, mTransmissions::getFileName, mTones::add);
            tracker.setToneOutListener(mToneOuts::add);
            mDetector.setBlockListener(tracker);
        }

        /**
         * One transmission: the carrier is present for the audio, then drops.
         */
        void transmit(float[] audio)
        {
            for(int offset = 0; offset + BUFFER <= audio.length; offset += BUFFER)
            {
                float[] buffer = new float[BUFFER];
                System.arraycopy(audio, offset, buffer, 0, BUFFER);
                mWall += 20;
                mTransmissions.audio(buffer);
                mDetector.process(buffer);
            }

            mDetector.reset();
            mTransmissions.end();
            mWall += 5000;
        }

        String tones()
        {
            StringBuilder sb = new StringBuilder();

            for(StationAlertLog.Tone tone : mTones)
            {
                sb.append(String.format("%s %.1f;", tone.match().isEmpty() ? "-" : tone.match(), tone.seconds()));
            }

            return sb.toString();
        }
    }

    @Test
    void pageTonesAreLoggedAsAAndB()
    {
        Harness harness = new Harness();
        harness.transmit(AudioSignals.concat(AudioSignals.voice(2000), AudioSignals.page(TONE_A, TONE_B),
            AudioSignals.voice(2000)));

        assertEquals(2, harness.mTones.size(), harness.tones());
        StationAlertLog.Tone a = harness.mTones.get(0);
        StationAlertLog.Tone b = harness.mTones.get(1);
        assertEquals("A", a.match());
        assertEquals("B", b.match());
        assertEquals(TONE_A, a.frequency(), TONE_A * 0.01);
        assertEquals(TONE_B, b.frequency(), TONE_B * 0.01);
        assertEquals(1.0, a.seconds(), 0.15);
        assertEquals(3.0, b.seconds(), 0.15);
        assertEquals(START + 2000, a.time(), 150);
        assertEquals("1970-01-01_00-00-00-000_Ch.wav".length(), a.transmission().length());
        assertTrue(a.transmission().startsWith("2025-12-20_00-00-00-"), a.transmission());
    }

    @Test
    void otherToneOutsAreReportedButNotOurPage()
    {
        Harness harness = new Harness();
        float[] other = AudioSignals.page(1000, 1300);
        harness.transmit(AudioSignals.concat(AudioSignals.voice(1000), other, other, AudioSignals.voice(1000)));
        harness.transmit(AudioSignals.concat(AudioSignals.voice(1000), AudioSignals.page(TONE_A, TONE_B),
            AudioSignals.voice(1000)));

        assertEquals(2, harness.mToneOuts.size(), harness.tones());
        StationAlertToneTracker.ToneOut toneOut = harness.mToneOuts.get(0);
        assertEquals(1000, toneOut.first().frequency(), 10);
        assertEquals(1300, toneOut.second().frequency(), 13);
        assertEquals(3.0, toneOut.second().seconds(), 0.15);
        assertFalse(toneOut.ourTones());
        assertTrue(toneOut.sameTones(harness.mToneOuts.get(1)));

        String details = new StationAlertToneOutMessage(toneOut).getDetails(2);
        assertTrue(details.startsWith("Tone out 1000.") && details.contains(" x2 - not our tones - 2025-12-20_"),
            details);
    }

    @Test
    void pageTonesThatDidNotAlertAreReportedAsOurTones()
    {
        Harness harness = new Harness();
        harness.transmit(AudioSignals.concat(AudioSignals.voice(1000), AudioSignals.tone(TONE_A, 1000),
            AudioSignals.tone(TONE_B, 400), AudioSignals.voice(1000)));

        assertEquals(1, harness.mToneOuts.size(), harness.tones());
        assertTrue(harness.mToneOuts.get(0).ourTones());
    }

    @Test
    void warbleIsNotAToneOut()
    {
        Harness harness = new Harness();
        float[][] steps = new float[12][];

        for(int x = 0; x < steps.length; x++)
        {
            steps[x] = AudioSignals.tone(x % 2 == 0 ? 800 : 1500, 200);
        }

        harness.transmit(AudioSignals.concat(AudioSignals.voice(1000), AudioSignals.concat(steps),
            AudioSignals.voice(1000)));
        assertTrue(harness.mToneOuts.isEmpty(), harness.tones());
    }

    @Test
    void unmatchedTonesAreLoggedWithHowCloseTheyAre()
    {
        Harness harness = new Harness();
        //3% off tone A, tone A that is too short, an unrelated tone, then tone B with no tone A
        harness.transmit(AudioSignals.concat(AudioSignals.tone(TONE_A * 1.03, 1000), AudioSignals.voice(500)));
        harness.transmit(AudioSignals.concat(AudioSignals.tone(TONE_A, 300), AudioSignals.voice(500)));
        harness.transmit(AudioSignals.concat(AudioSignals.tone(1800, 1000), AudioSignals.voice(500)));
        harness.transmit(AudioSignals.concat(AudioSignals.tone(TONE_B, 2000), AudioSignals.voice(500)));

        assertEquals(List.of("near A", "A short", "", "B"), harness.mTones.stream().map(StationAlertLog.Tone::match)
            .toList(), harness.tones());
        assertEquals(3.0, harness.mTones.get(0).offPercent(), 0.5);
        assertEquals(0.3, harness.mTones.get(1).seconds(), 0.1);
        assertEquals(1800, harness.mTones.get(2).frequency(), 20);
        assertEquals("B", harness.mTones.get(2).closest());
    }

    @Test
    void voiceAndNoiseAreNotTones()
    {
        Harness harness = new Harness();
        harness.transmit(AudioSignals.concat(AudioSignals.voice(10_000), AudioSignals.noise(5000)));
        assertEquals("", harness.tones());
    }

    @Test
    void eachTransmissionIsRecorded() throws Exception
    {
        Harness harness = new Harness();
        harness.transmit(AudioSignals.voice(2000));
        harness.transmit(AudioSignals.voice(100));
        harness.transmit(AudioSignals.concat(AudioSignals.page(TONE_A, TONE_B), AudioSignals.voice(1000)));

        Path transmissions = mDirectory.resolve(StationAlertLog.TRANSMISSIONS_FOLDER);
        List<Path> files;

        try(var stream = Files.list(transmissions))
        {
            files = stream.sorted().toList();
        }

        assertEquals(2, files.size(), "the 0.1 second transmission isn't saved: " + files);
        assertEquals(2.0, seconds(files.get(0)), 0.05);
        assertEquals(5.0, seconds(files.get(1)), 0.05);
        assertEquals(files.get(1).getFileName().toString(), harness.mTones.get(0).transmission(),
            "tone log names the transmission with the tone");
    }

    @Test
    void toneLogIsWritten() throws Exception
    {
        Harness harness = new Harness();
        harness.transmit(AudioSignals.page(TONE_A, TONE_B));
        harness.mTones.forEach(harness.mLog::saveTone);

        List<String> lines = Files.readAllLines(mDirectory.resolve(StationAlertLog.TONE_LOG_FILE));
        assertEquals(StationAlertLog.TONE_LOG_HEADER, lines.get(0));
        assertEquals(3, lines.size());
        assertTrue(lines.get(1).matches("2025-12-20 00:00:00\\.\\d{3},Ch,52\\d\\.\\d,1\\.\\d0,A,[+-]\\d\\.\\d,A,.*\\.wav"),
            lines.get(1));
    }

    @Test
    void oldTonesAndTransmissionsAreDeletedAndTheTransmissionsFolderIsLimited() throws Exception
    {
        long now = START + Duration.ofDays(10).toMillis();
        StationAlertLog log = new StationAlertLog(mDirectory, () -> now, ZoneOffset.UTC, null, 25);
        Path transmissions = Files.createDirectories(mDirectory.resolve(StationAlertLog.TRANSMISSIONS_FOLDER));
        Path expired = write(transmissions.resolve("expired.wav"), now - Duration.ofHours(73).toMillis());
        Path oldest = write(transmissions.resolve("oldest.wav"), now - Duration.ofHours(3).toMillis());
        Path middle = write(transmissions.resolve("middle.wav"), now - Duration.ofHours(2).toMillis());
        Path newest = write(transmissions.resolve("newest.wav"), now - Duration.ofHours(1).toMillis());
        Files.writeString(mDirectory.resolve(StationAlertLog.TONE_LOG_FILE), String.join("\n",
            StationAlertLog.TONE_LOG_HEADER,
            "2025-12-26 23:00:00.000,Ch,524.8,1.00,A,+0.0,A,expired.wav",
            "2025-12-27 01:00:00.000,Ch,524.8,1.00,A,+0.0,A,newest.wav") + "\n", StandardCharsets.UTF_8);
        //A page log from the previous version, without the detected column
        Files.writeString(mDirectory.resolve(StationAlertLog.LOG_FILE),
            "time,channel,tones,pages,seconds,file\n2025-12-27 01:00:00,Ch,A/B,1,40.0,p.wav\n",
            StandardCharsets.UTF_8);

        log.deleteExpired();

        assertFalse(Files.exists(expired));
        assertFalse(Files.exists(oldest), "oldest recording deleted for the size limit");
        assertTrue(Files.exists(middle));
        assertTrue(Files.exists(newest));
        assertEquals(List.of(StationAlertLog.TONE_LOG_HEADER, "2025-12-27 01:00:00.000,Ch,524.8,1.00,A,+0.0,A,newest.wav"),
            Files.readAllLines(mDirectory.resolve(StationAlertLog.TONE_LOG_FILE)));
        assertEquals(List.of(StationAlertLog.LOG_HEADER, "2025-12-27 01:00:00,Ch,A/B,1,40.0,p.wav"),
            Files.readAllLines(mDirectory.resolve(StationAlertLog.LOG_FILE)), "page log header updated");
    }

    private static Path write(Path file, long modified) throws Exception
    {
        Files.writeString(file, "0123456789");
        Files.setLastModifiedTime(file, FileTime.fromMillis(modified));
        return file;
    }

    private static double seconds(Path file) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(file.toFile()))
        {
            return stream.getFrameLength() / stream.getFormat().getFrameRate();
        }
    }
}
