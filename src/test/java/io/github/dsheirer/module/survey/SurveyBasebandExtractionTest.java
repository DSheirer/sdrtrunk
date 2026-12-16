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

import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.settings.Settings;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the extraction of a signal's channel from a recording to a 50 kHz baseband recording.
 */
public class SurveyBasebandExtractionTest
{
    private static final long CENTER = 460_000_000L;
    private static final float SAMPLE_RATE = 250_000;
    private static final int FRAMES = 500_000;
    //A tone 1 kHz above the channel at center + 50 kHz
    private static final long CHANNEL = CENTER + 50_000;
    private static final double TONE_OFFSET = 1_000;

    @TempDir
    Path mFolder;

    private Path writeRecording() throws Exception
    {
        Path file = mFolder.resolve("TUNER_" + CENTER + "_baseband_20231114_221320.wav");
        WaveWriter writer = new WaveWriter(new AudioFormat(SAMPLE_RATE, 16, 2, true, false), file);
        float[] samples = new float[FRAMES * 2];
        double step = 2 * Math.PI * (CHANNEL - CENTER + TONE_OFFSET) / SAMPLE_RATE;

        for(int x = 0; x < FRAMES; x++)
        {
            samples[2 * x] = (float)(0.5 * Math.cos(step * x));
            samples[2 * x + 1] = (float)(0.5 * Math.sin(step * x));
        }

        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();
        return file;
    }

    private static SurveyBasebandExtraction.Result extract(Path recording, long frequency, Path file) throws Exception
    {
        SurveyManager manager = new SurveyManager(null, new Settings(), null);
        return SurveyBasebandExtraction.extractRecording(manager.createPlaybackTuner(recording, null), frequency, file);
    }

    /**
     * Complex samples of a 16-bit stereo wave file: I, Q interleaved
     */
    private static float[] read(File file) throws Exception
    {
        try(AudioInputStream stream = AudioSystem.getAudioInputStream(file))
        {
            AudioFormat format = stream.getFormat();
            assertEquals(50_000, format.getSampleRate(), 0.001, "Sample rate");
            assertEquals(2, format.getChannels());
            assertEquals(16, format.getSampleSizeInBits());
            byte[] bytes = stream.readAllBytes();
            ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            float[] samples = new float[bytes.length / 2];

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = buffer.getShort() / (float)Short.MAX_VALUE;
            }

            return samples;
        }
    }

    private static double power(float[] samples, int from)
    {
        double sum = 0;
        int count = 0;

        for(int x = from * 2; x + 1 < samples.length; x += 2)
        {
            sum += samples[x] * samples[x] + samples[x + 1] * samples[x + 1];
            count++;
        }

        return count > 0 ? sum / count : 0;
    }

    /**
     * Average phase step between samples, in radians: the frequency of a tone
     */
    private static double phaseStep(float[] samples, int from)
    {
        double re = 0;
        double im = 0;

        for(int x = from * 2; x + 3 < samples.length; x += 2)
        {
            //z[n+1] * conj(z[n])
            double i0 = samples[x];
            double q0 = samples[x + 1];
            double i1 = samples[x + 2];
            double q1 = samples[x + 3];
            re += i1 * i0 + q1 * q0;
            im += q1 * i0 - i1 * q0;
        }

        return Math.atan2(im, re);
    }

    /**
     * Test: the channel is extracted from the whole recording at 50 kHz, with the signal at its offset from the
     * channel frequency.
     */
    @Test
    void extractsTheChannelAt50kHz() throws Exception
    {
        Path recording = writeRecording();
        Path file = SurveyBasebandExtraction.getFile(mFolder.resolve("survey"), CHANNEL, 1_700_000_000_000L);
        SurveyBasebandExtraction.Result result = extract(recording, CHANNEL, file);

        assertNull(result.error(), "Error: " + result.error());
        assertEquals(file, result.file());
        assertTrue(Files.isRegularFile(file));
        assertTrue(file.getParent().endsWith(SurveyChannelCapture.FOLDER), "In the survey's baseband folder");
        assertTrue(file.getFileName().toString().endsWith("_" + CHANNEL + "_extract_baseband.wav"));

        //The whole recording: 2 seconds, less the channel filter's start up
        float[] samples = read(file.toFile());
        int frames = samples.length / 2;
        assertTrue(frames > 95_000 && frames <= 100_500, "Frames: " + frames);
        assertEquals(frames * 1000.0 / 50_000, result.durationMillis(), 2);

        //The tone, 1 kHz above the channel frequency
        int settled = 5_000;
        assertTrue(power(samples, settled) > 0.01, "Tone power: " + power(samples, settled));
        assertEquals(2 * Math.PI * TONE_OFFSET / 50_000, phaseStep(samples, settled), 0.005);
    }

    /**
     * Test: a window of the recording is extracted: the part after the skip, for the duration, and the replay stops
     * there.  A window past the recording's end extracts nothing.
     */
    @Test
    void extractsAWindowOfTheRecording() throws Exception
    {
        Path recording = writeRecording();
        SurveyManager manager = new SurveyManager(null, new Settings(), null);
        Path file = SurveyBasebandExtraction.getFile(mFolder.resolve("survey"), CHANNEL, 1_700_000_000_000L);
        SurveyBasebandExtraction.Result result = SurveyBasebandExtraction.extractRecording(
            manager.createPlaybackTuner(recording, null), CHANNEL, file, 500, 1000);

        assertNull(result.error(), "Error: " + result.error());
        float[] samples = read(file.toFile());
        int frames = samples.length / 2;
        assertEquals(50_000, frames, 100, "One second at 50 kHz");
        assertEquals(1000, result.durationMillis(), 2);
        assertTrue(power(samples, 0) > 0.01, "Tone power: " + power(samples, 0));
        assertEquals(2 * Math.PI * TONE_OFFSET / 50_000, phaseStep(samples, 0), 0.005);

        //The recording is 2 seconds long
        Path past = SurveyBasebandExtraction.getFile(mFolder.resolve("survey"), CHANNEL, 1_700_000_100_000L);
        SurveyBasebandExtraction.Result none = SurveyBasebandExtraction.extractRecording(
            manager.createPlaybackTuner(recording, null), CHANNEL, past, 5_000, 1000);
        assertEquals(0, none.durationMillis());
    }

    /**
     * Test: a channel away from the signal is extracted without it.
     */
    @Test
    void channelWithoutTheSignalIsQuiet() throws Exception
    {
        Path recording = writeRecording();
        long quiet = CENTER - 60_000;
        Path toneFile = SurveyBasebandExtraction.getFile(mFolder.resolve("survey"), CHANNEL, 1_700_000_000_000L);
        SurveyBasebandExtraction.Result tone = extract(recording, CHANNEL, toneFile);
        Path quietFile = SurveyBasebandExtraction.getFile(mFolder.resolve("survey"), quiet, 1_700_000_000_000L);
        SurveyBasebandExtraction.Result result = extract(recording, quiet, quietFile);

        assertNotNull(result.file());
        double tonePower = power(read(tone.file().toFile()), 5_000);
        double quietPower = power(read(result.file().toFile()), 5_000);
        assertTrue(quietPower < tonePower / 1000, "Quiet " + quietPower + " vs tone " + tonePower);
    }

    /**
     * Test: a second extraction of the same channel and time gets its own file.
     */
    @Test
    void fileNamesDontCollide() throws Exception
    {
        Path survey = mFolder.resolve("survey");
        Path first = SurveyBasebandExtraction.getFile(survey, CHANNEL, 1_700_000_000_000L);
        Files.createDirectories(first.getParent());
        Files.createFile(first);
        Path second = SurveyBasebandExtraction.getFile(survey, CHANNEL, 1_700_000_000_000L);

        assertTrue(!first.equals(second));
        assertTrue(second.getFileName().toString().endsWith("_baseband.wav"));
    }
}
