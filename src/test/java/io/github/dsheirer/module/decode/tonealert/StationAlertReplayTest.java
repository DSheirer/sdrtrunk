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

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Plays page or transmission recordings saved on the station PC through the station alert gate and the tone log,
 * with the Station 6 settings, and prints what was detected.  Set the environment variable STATION_ALERT_REPLAY to a
 * folder of recordings copied from C:\Users\Admin\SDRTrunk\station_alerts.  When the folder has the station's
 * page_log.csv, each page recording must detect the number of pages that the station detected.
 */
public class StationAlertReplayTest
{
    private static final double TONE_A = 1153.4;
    private static final double TONE_B = 1357.6;
    private static final int BUFFER = 160;

    @Test
    void replaySavedRecordings() throws Exception
    {
        String folder = System.getenv("STATION_ALERT_REPLAY");
        assumeTrue(folder != null && Files.isDirectory(Path.of(folder)), "Set STATION_ALERT_REPLAY to a folder");
        Path directory = Path.of(folder);
        Map<String,Integer> expectedPages = readPageLog(directory.resolve(StationAlertLog.LOG_FILE));
        List<Path> recordings;

        try(var stream = Files.list(directory))
        {
            recordings = stream.filter(path -> path.toString().endsWith(".wav")).sorted().toList();
        }

        assumeTrue(!recordings.isEmpty(), "No recordings in " + directory);
        List<String> mismatches = new ArrayList<>();

        for(Path recording : recordings)
        {
            int pages = replay(recording);
            Integer expected = expectedPages.get(recording.getFileName().toString());

            if(expected != null && expected != pages)
            {
                mismatches.add(recording.getFileName() + ": station detected " + expected + ", replay " + pages);
            }
        }

        assertEquals(List.of(), mismatches);
    }

    /**
     * @return pages detected in the recording
     */
    private static int replay(Path recording) throws Exception
    {
        float[] audio = read(recording);
        long[] now = {0};
        List<String> lines = new ArrayList<>();
        List<StationAlertLog.Tone> tones = new ArrayList<>();
        StationAlertLog log = new StationAlertLog(Path.of("unused"), () -> now[0], ZoneOffset.UTC, null);

        ToneAlertGate gate = new ToneAlertGate(TONE_A, TONE_B, 1.5, 30, new MinitorAlertTone(),
            new ToneAlertGate.CallControl()
            {
                @Override
                public void callStart() {}

                @Override
                public void callContinuation() {}

                @Override
                public void callEnd() {}
            }, () -> now[0], () -> false);
        int[] pages = {0};
        gate.setPageListener(() -> {
            pages[0]++;
            lines.add(String.format("  %6.2f s  PAGE DETECTED", now[0] / 1000.0));
        });
        StationAlertToneTracker tracker = new StationAlertToneTracker("replay", TONE_A, TONE_B, 1.5,
            TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS, TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS,
            () -> now[0], () -> "", tones::add);
        tracker.setToneOutListener(toneOut -> lines.add(String.format("  %6.2f s  TONE OUT EVENT %s",
            toneOut.time() / 1000.0, new StationAlertToneOutMessage(toneOut).getDetails(1))));
        gate.setBlockListener(tracker);

        boolean alerting = false;
        double alertStart = 0;

        for(int offset = 0; offset + BUFFER <= audio.length; offset += BUFFER)
        {
            float[] buffer = new float[BUFFER];
            System.arraycopy(audio, offset, buffer, 0, BUFFER);
            now[0] += 20;
            gate.process(buffer);

            if(gate.isAlerting() != alerting)
            {
                alerting = gate.isAlerting();

                if(alerting)
                {
                    alertStart = now[0] / 1000.0;
                }
                else
                {
                    lines.add(String.format("  %6.2f s  alert sound played %.2f s", alertStart,
                        now[0] / 1000.0 - alertStart));
                }
            }
        }

        gate.carrierLost();

        for(StationAlertLog.Tone tone : tones)
        {
            lines.add(String.format("  %6.2f s  tone %7.1f Hz %5.2f s  closest %s %+5.1f%%  %s", tone.time() / 1000.0,
                tone.frequency(), tone.seconds(), tone.closest(), tone.offPercent(),
                tone.match().isEmpty() ? "(no match)" : tone.match()));
        }

        lines.sort(String::compareTo);
        System.out.printf("%s  %.1f s, %d page(s) detected%n", recording.getFileName(), audio.length / 8000.0,
            pages[0]);
        lines.forEach(System.out::println);
        return pages[0];
    }

    private static Map<String,Integer> readPageLog(Path log) throws Exception
    {
        Map<String,Integer> pages = new HashMap<>();

        if(Files.exists(log))
        {
            List<String> lines = Files.readAllLines(log);

            for(int x = 1; x < lines.size(); x++)
            {
                String[] fields = lines.get(x).split(",");

                if(fields.length >= 6)
                {
                    pages.put(fields[5], Integer.parseInt(fields[3]));
                }
            }
        }

        return pages;
    }

    private static float[] read(Path file) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(file.toFile()))
        {
            assertEquals(8000.0f, stream.getFormat().getSampleRate(), file.toString());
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
}
