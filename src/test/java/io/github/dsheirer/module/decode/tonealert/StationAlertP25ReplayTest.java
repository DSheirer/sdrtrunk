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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Local replay of decoded 78 FD DISP tone-outs.  The recordings stay in the build folder and are not part of the
 * repository.  The test skips when that folder is missing.
 */
public class StationAlertP25ReplayTest
{
    private static final int BUFFER = 160;
    private static final Path DEFAULT_FOLDER = Path.of("build/p25-78fd-toneouts");

    @Test
    void replayDecodedP25ToneOuts() throws Exception
    {
        Path folder = replayFolder();
        assumeTrue(Files.isDirectory(folder) && Files.isRegularFile(folder.resolve("tone-sets.json")),
            "No local 78 FD DISP tone-out folder");

        List<StationAlertToneSet> toneSets = readToneSets(folder.resolve("tone-sets.json"));
        List<Path> recordings;

        try(var stream = Files.list(folder))
        {
            recordings = stream.filter(path -> path.toString().endsWith(".wav")).sorted().toList();
        }

        assumeTrue(!recordings.isEmpty(), "No WAV recordings in " + folder);

        JsonNode index = Files.isRegularFile(folder.resolve("index.json")) ?
            new ObjectMapper().readTree(folder.resolve("index.json").toFile()) : null;
        int detected = 0;
        List<String> missedPages = new ArrayList<>();

        for(Path recording: recordings)
        {
            String match = replay(recording, toneSets);
            boolean expected = expectedPage(recording, toneSets, index);

            if(match != null)
            {
                detected++;
                System.out.println(recording.getFileName() + "  PAGE  " + match);
            }
            else
            {
                System.out.println(recording.getFileName() + "  no page");
            }

            if(expected && match == null)
            {
                missedPages.add(recording.getFileName().toString());
            }
        }

        System.out.println("Detected " + detected + " of " + recordings.size() + " decoded P25 tone-outs");
        assertTrue(missedPages.isEmpty(), "configured P25 pages were missed: " + missedPages);
    }

    private static Path replayFolder()
    {
        String configured = System.getenv("STATION_ALERT_P25_REPLAY");
        return configured != null && !configured.isBlank() ? Path.of(configured) : DEFAULT_FOLDER;
    }

    private static List<StationAlertToneSet> readToneSets(Path file) throws Exception
    {
        JsonNode root = new ObjectMapper().readTree(file.toFile());
        List<StationAlertToneSet> toneSets = new ArrayList<>();

        for(JsonNode node: root)
        {
            StationAlertToneSet toneSet = new StationAlertToneSet();
            toneSet.setLabel(node.path("label").asText(""));

            if("LONG_TONE".equals(node.path("kind").asText()))
            {
                toneSet.setKind(StationAlertToneSet.Kind.LONG_TONE);
                toneSet.setLongTone(node.path("longTone").asDouble());
                toneSet.setMinimumLongMilliseconds(node.path("minLong").asInt(5000));
            }
            else
            {
                toneSet.setToneA(node.path("toneA").asDouble());
                toneSet.setToneB(node.path("toneB").asDouble());
                toneSet.setMinimumAMilliseconds(node.path("minA").asInt(600));
                toneSet.setMinimumBMilliseconds(node.path("minB").asInt(600));
            }

            if(toneSet.isConfigured())
            {
                toneSets.add(toneSet);
            }
        }

        return toneSets;
    }

    /**
     * A recording is a configured page when ThinLine Radio's tones match a tone set and the file is the short tone
     * call, not the following voice dispatch that inherited those tones.
     */
    private static boolean expectedPage(Path recording, List<StationAlertToneSet> toneSets, JsonNode index)
        throws Exception
    {
        String name = recording.getFileName().toString().replace(".wav", "");
        double duration = durationSeconds(recording);

        if(index != null)
        {
            for(JsonNode call: index)
            {
                if(name.equals(call.path("callId").asText()) || name.equals(String.valueOf(call.path("callId").asInt())))
                {
                    return duration <= 7.5 && matchesConfiguredTones(call.path("tlrTones"), toneSets);
                }
            }
        }

        //Long-tone calls exported separately from the recent two-tone index
        return duration >= 7.0 && duration <= 12.0;
    }

    private static boolean matchesConfiguredTones(JsonNode tones, List<StationAlertToneSet> toneSets)
    {
        if(tones == null || !tones.isArray() || tones.isEmpty())
        {
            return false;
        }

        double first = tones.get(0).path("hz").asDouble();
        double firstSeconds = tones.get(0).path("sec").asDouble();

        if(tones.size() == 1)
        {
            for(StationAlertToneSet toneSet: toneSets)
            {
                if(toneSet.getKind() == StationAlertToneSet.Kind.LONG_TONE &&
                    close(first, toneSet.getLongTone()) &&
                    firstSeconds * 1000 >= toneSet.getMinimumLongMilliseconds())
                {
                    return true;
                }
            }

            return false;
        }

        double second = tones.get(1).path("hz").asDouble();

        for(StationAlertToneSet toneSet: toneSets)
        {
            if(toneSet.getKind() == StationAlertToneSet.Kind.TWO_TONE && close(first, toneSet.getToneA()) &&
                close(second, toneSet.getToneB()))
            {
                return true;
            }
        }

        return false;
    }

    private static boolean close(double heard, double configured)
    {
        return Math.abs(heard - configured) <= Math.max(15.0, configured * 0.03);
    }

    private static double durationSeconds(Path recording) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(recording.toFile()))
        {
            return stream.getFrameLength() / (double)stream.getFormat().getSampleRate();
        }
    }

    private static String replay(Path recording, List<StationAlertToneSet> toneSets) throws Exception
    {
        float[] audio = read(recording);
        long[] now = {0};
        String[] match = {null};
        ToneAlertGate gate = new ToneAlertGate(toneSets, 3.0, 30, new ToneAlertGate.CallControl()
        {
            @Override
            public void callStart() {}

            @Override
            public void callContinuation() {}

            @Override
            public void callEnd() {}
        }, () -> now[0], () -> false);
        gate.setPageListener(() -> match[0] = gate.getDescription());

        for(int offset = 0; offset + BUFFER <= audio.length; offset += BUFFER)
        {
            float[] buffer = new float[BUFFER];
            System.arraycopy(audio, offset, buffer, 0, BUFFER);
            now[0] += 20;
            gate.process(buffer);
        }

        gate.carrierLost();
        return match[0];
    }

    private static float[] read(Path file) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(file.toFile()))
        {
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
