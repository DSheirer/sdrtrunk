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
package io.github.dsheirer.record.wave;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.playlist.PlaylistCodec;
import io.github.dsheirer.playlist.PlaylistV2;
import io.github.dsheirer.record.BasebandRecordFormat;
import io.github.dsheirer.record.RecorderFactory;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.wave.IQSampleFormat;
import io.github.dsheirer.web.playlist.PlaylistJson;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComplexSamplesWaveRecorderTest
{
    @TempDir
    Path mDirectory;

    @Test
    void recordsBurstsAcrossBufferBoundaries() throws Exception
    {
        for(int rate: new int[]{25000, 50000})
        {
            int ms = rate / 1000;
            ComplexSamples samples = samples(730 * ms);
            Arrays.fill(samples.i(), 200 * ms, 260 * ms, 0.5f);
            Arrays.fill(samples.i(), 310 * ms, 370 * ms, -0.5f);
            Arrays.fill(samples.i(), 670 * ms, 730 * ms, 0.75f);

            for(BasebandRecordFormat format: BasebandRecordFormat.values())
            {
                for(boolean chunked: new boolean[]{false, true})
                {
                    List<Path> files = record(samples, rate, format, chunked, -30);
                    assertEquals(2, files.size());

                    if(format == BasebandRecordFormat.WAVE)
                    {
                        assertEquals("20261215_120000_123000000_Test_baseband.wav", files.get(0).getFileName().toString());
                        assertEquals("20261215_120000_123000000_Test-v2_baseband.wav", files.get(1).getFileName().toString());
                    }

                    //The 10 ms trigger completes the 100 ms ring. The fourth low block counts toward hang.
                    assertSamples(files.get(0), rate, format, samples, 110 * ms, 485 * ms);
                    assertSamples(files.get(1), rate, format, samples, 580 * ms, samples.length());
                }

                List<Path> continuous = record(samples, rate, format, true, null);
                assertEquals(1, continuous.size());
                assertSamples(continuous.get(0), rate, format, samples, 0, samples.length());
            }
        }
    }

    private List<Path> record(ComplexSamples samples, int rate, BasebandRecordFormat format, boolean chunked,
                              Integer threshold) throws Exception
    {
        Path directory = Files.createTempDirectory(mDirectory, "recording");
        List<Path> paths = new ArrayList<>();
        ComplexSamplesWaveRecorder recorder = new ComplexSamplesWaveRecorder(rate, format, sampleRate ->
        {
            Path path = format == BasebandRecordFormat.WAVE ?
                RecorderFactory.getWaveRecordingPath(directory, "20261215_120000", 123000000, "Test") :
                directory.resolve(paths.size() + format.getExtension());
            paths.add(path);
            return path;
        }, threshold, 12500);

        recorder.start();
        try
        {
            if(chunked)
            {
                int[] sizes = {17, 301, 1, 2079, 93};
                int index = 0;
                int start = 0;

                while(start < samples.length())
                {
                    int end = Math.min(samples.length(), start + sizes[index++ % sizes.length]);
                    recorder.write(new ComplexSamples(Arrays.copyOfRange(samples.i(), start, end),
                        Arrays.copyOfRange(samples.q(), start, end), 0));
                    start = end;
                }
            }
            else
            {
                recorder.write(samples);
            }
        }
        finally
        {
            recorder.stop();
        }

        return paths;
    }

    @Test
    void idleHistoryDoesNotSurviveRateChangeOrRestart() throws Exception
    {
        Path first = mDirectory.resolve("restart.wav");
        Path second = mDirectory.resolve("new-rate.wav");
        ComplexSamplesWaveRecorder recorder = new ComplexSamplesWaveRecorder(25000, BasebandRecordFormat.WAVE,
            rate -> rate == 25000 ? first : second, -30, 12500);
        ComplexSamples burst = samples(500);
        Arrays.fill(burst.i(), 0.5f);
        recorder.start();
        try
        {
            recorder.write(samples(5000));
            recorder.stop();
            assertFalse(Files.exists(first));
            recorder.start();
            recorder.write(burst);
            recorder.stop();
            recorder.start();
            recorder.write(samples(1000));
            recorder.setSampleRate(50000);
            recorder.write(burst);
        }
        finally
        {
            recorder.stop();
        }

        assertSamples(first, 25000, burst, 0, burst.length());
        assertSamples(second, 50000, burst, 0, burst.length());
    }

    //A sub-threshold marker identifies each sample even during the fade and tail.
    private ComplexSamples samples(int length)
    {
        float[] q = new float[length];

        for(int x = 0; x < length; x++)
        {
            q[x] = (x % 251 - 125) / 16384.0f;
        }

        return new ComplexSamples(new float[length], q, 0);
    }

    private void assertSamples(Path path, int rate, ComplexSamples expected, int start, int end) throws Exception
    {
        assertSamples(path, rate, BasebandRecordFormat.WAVE, expected, start, end);
    }

    private void assertSamples(Path path, int rate, BasebandRecordFormat format, ComplexSamples expected, int start,
                               int end) throws Exception
    {
        byte[] data;

        if(path.toString().endsWith(".wav"))
        {
            try(AudioInputStream input = AudioSystem.getAudioInputStream(path.toFile()))
            {
                assertEquals((float)rate, input.getFormat().getSampleRate());
                assertEquals(2, input.getFormat().getChannels());
                data = input.readAllBytes();
            }
        }
        else
        {
            data = Files.readAllBytes(path);
        }

        assertEquals((end - start) * format.getSampleFormat().getBytesPerFrame(), data.length);

        if(format.getSampleFormat() == IQSampleFormat.INT16)
        {
            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);

            for(int x = start; x < end; x++)
            {
                assertEquals((short)(expected.i()[x] * Short.MAX_VALUE), buffer.getShort());
                assertEquals((short)(expected.q()[x] * Short.MAX_VALUE), buffer.getShort());
            }
        }
        else
        {
            ComplexSamples span = new ComplexSamples(Arrays.copyOfRange(expected.i(), start, end),
                Arrays.copyOfRange(expected.q(), start, end), 0);
            ByteBuffer encoded = IQSampleEncoder.encode(format.getSampleFormat(), span);
            byte[] expectedBytes = new byte[encoded.remaining()];
            encoded.get(expectedBytes);
            assertArrayEquals(expectedBytes, data);
        }
    }

    @Test
    void playlistAndChannelCopyPreserveOptionalThreshold() throws Exception
    {
        for(DecoderType type: List.of(DecoderType.AM, DecoderType.NBFM, DecoderType.DMR))
        {
            checkConfiguration(type);
        }
    }

    private void checkConfiguration(DecoderType type) throws Exception
    {
        PlaylistV2 playlist = new PlaylistV2();
        Channel channel = new Channel("Test");
        channel.setDecodeConfiguration(DecoderFactory.getDecodeConfiguration(type));
        playlist.getChannels().add(channel);
        RecordConfiguration config = channel.getRecordConfiguration();
        config.addRecorder(RecorderType.BASEBAND);
        assertThrows(IllegalArgumentException.class, () -> config.setBasebandSquelchDb(-111));
        assertThrows(IllegalArgumentException.class, () -> config.setBasebandSquelchDb(1));

        for(Integer threshold: new Integer[]{null, -110, -30, 0, null})
        {
            config.setBasebandSquelchDb(threshold);
            var json = PlaylistJson.toTree(config);
            assertEquals(threshold != null, json.has("baseband_squelch_db"));
            RecordConfiguration web = PlaylistJson.fromTree(json, RecordConfiguration.class, "record");
            assertEquals(threshold, web.getBasebandSquelchDb());
            assertEquals(List.of(RecorderType.BASEBAND), web.getRecorders());

            byte[] xml = PlaylistCodec.writeXml(playlist);
            String text = new String(xml, StandardCharsets.UTF_8);

            if(threshold == null)
            {
                assertFalse(text.contains("baseband_squelch_db"));
            }
            else
            {
                assertTrue(text.contains("baseband_squelch_db=\"" + threshold + "\""));
            }

            Channel restored = PlaylistCodec.readXml(xml).getChannels().get(0);
            assertEquals(threshold, restored.getRecordConfiguration().getBasebandSquelchDb());
            RecordConfiguration copy = restored.copyOf().getRecordConfiguration();
            assertEquals(threshold, copy.getBasebandSquelchDb());
            assertEquals(List.of(RecorderType.BASEBAND), copy.getRecorders());
        }
    }
}
