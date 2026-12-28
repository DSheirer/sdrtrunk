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
import io.github.dsheirer.record.BasebandRecordMode;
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
import java.util.Random;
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
        return record(samples, rate, format, chunked,
            threshold != null ? BasebandRecordMode.MANUAL : BasebandRecordMode.CONTINUOUS, threshold);
    }

    private List<Path> record(ComplexSamples samples, int rate, BasebandRecordFormat format, boolean chunked,
                              BasebandRecordMode mode, Integer threshold) throws Exception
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
        }, mode, threshold, 12500);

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
    void automaticModeSplitsBurstsBridgesShortGapAndPreservesIQ() throws Exception
    {
        double noisePower = 4E-8; //-74 dB
        double carrierAmplitude = Math.sqrt(noisePower * (Math.pow(10.0, 7.0 / 10.0) - 1.0)); //+7 dB total over noise

        for(int rate: new int[]{25000, 50000})
        {
            int ms = rate / 1000;
            //2000 ms noise (learns floor and closes startup file), 300 ms burst 1a, 300 ms gap (< 500 ms hang),
            //300 ms burst 1b, 1000 ms gap (> 500 ms hang), 300 ms burst 2, 1000 ms trailing noise
            ComplexSamples samples = gaussianNoise(5200 * ms, noisePower, new Random(1000 + rate));
            addCarrier(samples, 2000 * ms, 2300 * ms, carrierAmplitude);
            addCarrier(samples, 2600 * ms, 2900 * ms, carrierAmplitude);
            addCarrier(samples, 3900 * ms, 4200 * ms, carrierAmplitude);

            for(BasebandRecordFormat format: List.of(BasebandRecordFormat.WAVE, BasebandRecordFormat.CF32))
            {
                List<Path> files = record(samples, rate, format, true, BasebandRecordMode.AUTOMATIC, null);
                assertEquals(3, files.size(), "Startup file + 2 transmission files at " + rate + " " + format);

                if(format == BasebandRecordFormat.WAVE)
                {
                    assertEquals("20261215_120000_123000000_Test_baseband.wav", files.get(0).getFileName().toString());
                    assertEquals("20261215_120000_123000000_Test-v2_baseband.wav", files.get(1).getFileName().toString());
                    assertEquals("20261215_120000_123000000_Test-v3_baseband.wav", files.get(2).getFileName().toString());
                }

                //Startup file records from sample 0 until noise floor is established (~500 ms)
                assertSamples(files.get(0), rate, format, samples, 0, 500 * ms);

                //File 1: 100 ms pre-roll ending on the 10 ms trigger -> starts at 1910 ms,
                //bridges the 300 ms short gap, and records through the full 500 ms hang -> ends at 3400 ms
                assertSamples(files.get(1), rate, format, samples, 1910 * ms, 3400 * ms);

                //File 2: 100 ms pre-roll -> starts at 3810 ms, records through 500 ms hang -> ends at 4700 ms
                assertSamples(files.get(2), rate, format, samples, 3810 * ms, 4700 * ms);
            }
        }
    }

    @Test
    void automaticModeNoiseOnlyClosesAfterInitialLearning() throws Exception
    {
        int rate = 25000;
        int ms = rate / 1000;
        ComplexSamples samples = gaussianNoise(12000 * ms, 4E-8, new Random(2001));
        List<Path> files = record(samples, rate, BasebandRecordFormat.WAVE, true, BasebandRecordMode.AUTOMATIC, null);
        assertEquals(1, files.size());
        assertSamples(files.get(0), rate, BasebandRecordFormat.WAVE, samples, 0, 500 * ms);
    }

    @Test
    void automaticModeStartupDuringTransmissionRecordsFromSampleZero() throws Exception
    {
        int rate = 25000;
        int ms = rate / 1000;
        double noisePower = 4E-8;
        double carrierAmplitude = Math.sqrt(noisePower * (Math.pow(10.0, 7.0 / 10.0) - 1.0));
        //0..1500 ms carrier at startup, 1500..3500 ms noise, 3500..3900 ms second burst, 3900..4900 ms noise
        ComplexSamples samples = gaussianNoise(4900 * ms, noisePower, new Random(2002));
        addCarrier(samples, 0, 1500 * ms, carrierAmplitude);
        addCarrier(samples, 3500 * ms, 3900 * ms, carrierAmplitude);

        List<Path> files = record(samples, rate, BasebandRecordFormat.WAVE, true, BasebandRecordMode.AUTOMATIC, null);
        assertEquals(2, files.size());
        //First file begins at sample 0 with no samples lost and closes once noise is measured
        assertSamples(files.get(0), rate, BasebandRecordFormat.WAVE, samples, 0, 2000 * ms);
        //Second file splits cleanly with 100 ms pre-roll and 500 ms hang
        assertSamples(files.get(1), rate, BasebandRecordFormat.WAVE, samples, 3410 * ms, 4400 * ms);
    }

    @Test
    void automaticModeNoiseFloorStepUpRecoversAndSplitsNextBurst() throws Exception
    {
        int rate = 25000;
        int ms = rate / 1000;
        double lowNoise = 1E-9; //-90 dB
        double highNoise = 1.6E-8; //-78 dB (+12 dB step)
        double carrierAmplitude = Math.sqrt(highNoise * (Math.pow(10.0, 7.0 / 10.0) - 1.0));

        Random random = new Random(2003);
        ComplexSamples samples = gaussianNoise(9500 * ms, lowNoise, random);
        fillGaussianNoise(samples, 2000 * ms, 9500 * ms, highNoise, random);
        addCarrier(samples, 7500 * ms, 7900 * ms, carrierAmplitude);

        List<Path> files = record(samples, rate, BasebandRecordFormat.WAVE, true, BasebandRecordMode.AUTOMATIC, null);
        //File 0: startup learning, File 1: brief step-up before recovery, File 2: burst over new floor
        assertEquals(3, files.size());
        assertSamples(files.get(2), rate, BasebandRecordFormat.WAVE, samples, 7410 * ms, 8400 * ms);
    }

    private ComplexSamples gaussianNoise(int length, double noisePower, Random random)
    {
        ComplexSamples samples = new ComplexSamples(new float[length], new float[length], 0);
        fillGaussianNoise(samples, 0, length, noisePower, random);
        return samples;
    }

    private void fillGaussianNoise(ComplexSamples samples, int start, int end, double noisePower, Random random)
    {
        double sigma = Math.sqrt(noisePower / 2.0);

        for(int x = start; x < end; x++)
        {
            samples.i()[x] = (float)(sigma * random.nextGaussian());
            samples.q()[x] = (float)(sigma * random.nextGaussian());
        }
    }

    private void addCarrier(ComplexSamples samples, int start, int end, double amplitude)
    {
        for(int x = start; x < end; x++)
        {
            samples.i()[x] += (float)amplitude;
        }
    }

    @Test
    void playlistAndChannelCopyPreserveModeAndThreshold() throws Exception
    {
        //New configurations default to Automatic
        assertEquals(BasebandRecordMode.AUTOMATIC, new RecordConfiguration().getBasebandRecordMode());
        assertEquals(BasebandRecordMode.AUTOMATIC, new Channel("New").getRecordConfiguration().getBasebandRecordMode());

        //Legacy playlist XML with BASEBAND recorder and no mode/threshold loads as Continuous
        String legacyContinuousXml = """
            <playlist version="2">
              <channel name="Legacy">
                <decode_configuration type="decodeConfigNBFM"/>
                <record_configuration>
                  <recorder>BASEBAND</recorder>
                </record_configuration>
              </channel>
            </playlist>
            """;
        Channel legacyContinuous = PlaylistCodec.readXml(legacyContinuousXml.getBytes(StandardCharsets.UTF_8))
            .getChannels().get(0);
        assertEquals(BasebandRecordMode.CONTINUOUS, legacyContinuous.getRecordConfiguration().getBasebandRecordMode());
        assertEquals(null, legacyContinuous.getRecordConfiguration().getBasebandSquelchDb());

        //Legacy playlist XML with empty record_configuration and no mode never becomes Automatic
        String legacyEmptyXml = """
            <playlist version="2">
              <channel name="LegacyEmpty">
                <decode_configuration type="decodeConfigNBFM"/>
                <record_configuration/>
              </channel>
            </playlist>
            """;
        Channel legacyEmpty = PlaylistCodec.readXml(legacyEmptyXml.getBytes(StandardCharsets.UTF_8))
            .getChannels().get(0);
        assertEquals(BasebandRecordMode.CONTINUOUS, legacyEmpty.getRecordConfiguration().getBasebandRecordMode());

        //Legacy playlist XML with baseband_squelch_db and no mode loads as Manual Threshold
        String legacyManualXml = """
            <playlist version="2">
              <channel name="LegacyManual">
                <decode_configuration type="decodeConfigNBFM"/>
                <record_configuration baseband_squelch_db="-30">
                  <recorder>BASEBAND</recorder>
                </record_configuration>
              </channel>
            </playlist>
            """;
        Channel legacyManual = PlaylistCodec.readXml(legacyManualXml.getBytes(StandardCharsets.UTF_8))
            .getChannels().get(0);
        assertEquals(BasebandRecordMode.MANUAL, legacyManual.getRecordConfiguration().getBasebandRecordMode());
        assertEquals(-30, legacyManual.getRecordConfiguration().getBasebandSquelchDb());

        //Legacy JSON payloads without baseband_record_mode follow the same compatibility rules
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        RecordConfiguration jsonContinuous = PlaylistJson.fromTree(
            mapper.readTree("{\"recorder\":[\"BASEBAND\"]}"), RecordConfiguration.class, "record");
        assertEquals(BasebandRecordMode.CONTINUOUS, jsonContinuous.getBasebandRecordMode());
        assertEquals(null, jsonContinuous.getBasebandSquelchDb());

        RecordConfiguration jsonManual = PlaylistJson.fromTree(
            mapper.readTree("{\"recorder\":[\"BASEBAND\"],\"baseband_squelch_db\":-30}"),
            RecordConfiguration.class, "record");
        assertEquals(BasebandRecordMode.MANUAL, jsonManual.getBasebandRecordMode());
        assertEquals(-30, jsonManual.getBasebandSquelchDb());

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

        for(BasebandRecordMode mode: BasebandRecordMode.values())
        {
            Integer[] thresholds = mode == BasebandRecordMode.MANUAL ? new Integer[]{-110, -30, 0} : new Integer[]{null};

            for(Integer threshold: thresholds)
            {
                config.setBasebandRecordMode(mode);
                config.setBasebandSquelchDb(threshold);

                var json = PlaylistJson.toTree(config);
                assertEquals(mode.name(), json.get("baseband_record_mode").asText());
                assertEquals(threshold != null, json.has("baseband_squelch_db"));
                RecordConfiguration web = PlaylistJson.fromTree(json, RecordConfiguration.class, "record");
                assertEquals(mode, web.getBasebandRecordMode());
                assertEquals(threshold, web.getBasebandSquelchDb());
                assertEquals(List.of(RecorderType.BASEBAND), web.getRecorders());

                byte[] xml = PlaylistCodec.writeXml(playlist);
                String text = new String(xml, StandardCharsets.UTF_8);
                assertTrue(text.contains("baseband_record_mode=\"" + mode.name() + "\""));

                if(threshold == null)
                {
                    assertFalse(text.contains("baseband_squelch_db"));
                }
                else
                {
                    assertTrue(text.contains("baseband_squelch_db=\"" + threshold + "\""));
                }

                Channel restored = PlaylistCodec.readXml(xml).getChannels().get(0);
                assertEquals(mode, restored.getRecordConfiguration().getBasebandRecordMode());
                assertEquals(threshold, restored.getRecordConfiguration().getBasebandSquelchDb());
                RecordConfiguration copy = restored.copyOf().getRecordConfiguration();
                assertEquals(mode, copy.getBasebandRecordMode());
                assertEquals(threshold, copy.getBasebandSquelchDb());
                assertEquals(List.of(RecorderType.BASEBAND), copy.getRecorders());
            }
        }
    }
}
