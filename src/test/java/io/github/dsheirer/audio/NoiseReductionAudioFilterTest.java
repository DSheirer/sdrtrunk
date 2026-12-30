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
package io.github.dsheirer.audio;

import org.junit.jupiter.api.Test;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

public class NoiseReductionAudioFilterTest
{
    private static final int RATE = NoiseReductionAudioFilter.SAMPLE_RATE;

    private static float[] run(NoiseReductionAudioFilter filter, float[] audio, int buffer)
    {
        float[] output = new float[audio.length];

        for(int offset = 0; offset < audio.length; offset += buffer)
        {
            int length = Math.min(buffer, audio.length - offset);
            float[] in = new float[length];
            System.arraycopy(audio, offset, in, 0, length);
            float[] out = filter.filter(in);
            assertEquals(length, out.length);
            System.arraycopy(out, 0, output, offset, length);
        }

        return output;
    }

    private static double rms(float[] audio, double startSeconds, double endSeconds)
    {
        double sum = 0;
        int start = (int)(startSeconds * RATE);
        int end = (int)(endSeconds * RATE);

        for(int x = start; x < end; x++)
        {
            sum += audio[x] * audio[x];
        }

        return Math.sqrt(sum / (end - start));
    }

    /**
     * Hiss like the station's: white noise above 1 kHz.
     */
    private static float[] hiss(int samples, double rms, long seed)
    {
        Random random = new Random(seed);
        float[] hiss = new float[samples];
        double x1 = 0, x2 = 0, y1 = 0, y2 = 0, sum = 0;

        for(int x = 0; x < samples; x++)
        {
            double in = random.nextGaussian();
            double y = 0.5690355937288492 * in - 1.1380711874576983 * x1 + 0.5690355937288492 * x2 +
                0.9428090415820631 * y1 - 0.3333333333333332 * y2;
            x2 = x1;
            x1 = in;
            y2 = y1;
            y1 = y;
            hiss[x] = (float)y;
            sum += y * y;
        }

        double scale = rms / Math.sqrt(sum / samples);

        for(int x = 0; x < samples; x++)
        {
            hiss[x] *= (float)scale;
        }

        return hiss;
    }

    @Test
    void fftRoundTrip()
    {
        double[] re = new double[512];
        double[] im = new double[512];
        Random random = new Random(1);

        for(int x = 0; x < re.length; x++)
        {
            re[x] = random.nextGaussian();
        }

        double[] original = re.clone();
        NoiseReductionAudioFilter.fft(re, im, false);
        NoiseReductionAudioFilter.fft(re, im, true);

        for(int x = 0; x < re.length; x++)
        {
            assertEquals(original[x], re[x], 1e-9);
            assertEquals(0, im[x], 1e-9);
        }
    }

    @Test
    void reducesHissAndKeepsVoiceBandTone()
    {
        //2 s of hiss, 2 s of a 1 kHz tone in the same hiss, 2 s of hiss
        float[] audio = hiss(RATE * 6, 0.1, 3);

        for(int x = RATE * 2; x < RATE * 4; x++)
        {
            audio[x] += (float)(0.3 * Math.sin(2 * Math.PI * 1000 * x / RATE));
        }

        float[] output = run(new NoiseReductionAudioFilter(), audio, 160);
        double hissBefore = rms(audio, 0.5, 1.9) / rms(audio, 2.5, 3.5);
        double hissAfter = rms(output, 0.5, 1.9) / rms(output, 2.5, 3.5);
        double reduction = 20 * Math.log10(hissBefore / hissAfter);
        assertTrue(reduction > 15, "hiss reduced by " + reduction + " dB");
        //De-emphasis lowers 1 kHz by about 10 dB before the makeup gain
        assertTrue(rms(output, 2.5, 3.5) > 0.1, "tone still plays at a normal level: " + rms(output, 2.5, 3.5));
    }

    @Test
    void sameOutputForAnyBufferSize()
    {
        float[] audio = hiss(RATE * 2, 0.2, 5);
        float[] small = run(new NoiseReductionAudioFilter(), audio, 17);
        float[] large = run(new NoiseReductionAudioFilter(), audio, 2000);

        for(int x = 0; x < audio.length; x++)
        {
            assertEquals(small[x], large[x], 1e-6);
        }
    }

    @Test
    void resetDropsTheEndOfTheLastTransmission()
    {
        NoiseReductionAudioFilter filter = new NoiseReductionAudioFilter();
        float[] tone = new float[RATE];

        for(int x = 0; x < tone.length; x++)
        {
            tone[x] = (float)(0.5 * Math.sin(2 * Math.PI * 1000 * x / RATE));
        }

        run(filter, tone, 160);
        filter.reset();
        float[] next = run(filter, new float[RATE / 2], 160);
        assertEquals(0, rms(next, 0, 0.5), 1e-9, "no audio from the previous transmission");
    }

    @Test
    void loudAudioIsNotClipped()
    {
        float[] audio = new float[RATE * 2];

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(0.95 * Math.sin(2 * Math.PI * 600 * x / RATE));
        }

        for(float sample : run(new NoiseReductionAudioFilter(), audio, 160))
        {
            assertTrue(Math.abs(sample) < 1.0f);
        }
    }

    /**
     * Writes a noise reduced copy of each WAV in NOISE_REDUCTION_IN to NOISE_REDUCTION_OUT, for listening.
     */
    @Test
    void recordings() throws Exception
    {
        String in = System.getenv("NOISE_REDUCTION_IN");
        String out = System.getenv("NOISE_REDUCTION_OUT");
        assumeTrue(in != null && out != null, "Set NOISE_REDUCTION_IN and NOISE_REDUCTION_OUT to process recordings");
        Files.createDirectories(Path.of(out));
        List<Path> files = new ArrayList<>();

        try(Stream<Path> stream = Files.list(Path.of(in)))
        {
            stream.filter(path -> path.toString().endsWith(".wav")).sorted().forEach(files::add);
        }

        for(Path file : files)
        {
            byte[] bytes;

            try(AudioInputStream stream = AudioSystem.getAudioInputStream(file.toFile()))
            {
                assumeTrue(stream.getFormat().getSampleRate() == RATE);
                bytes = stream.readAllBytes();
            }

            float[] audio = new float[bytes.length / 2];
            ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

            for(int x = 0; x < audio.length; x++)
            {
                audio[x] = buffer.getShort() / 32768.0f;
            }

            float[] reduced = run(new NoiseReductionAudioFilter(), audio, 160);
            ByteBuffer outBytes = ByteBuffer.allocate(reduced.length * 2).order(ByteOrder.LITTLE_ENDIAN);

            for(float sample : reduced)
            {
                outBytes.putShort((short)Math.round(Math.max(-1, Math.min(1, sample)) * 32767));
            }

            AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
            String name = file.getFileName().toString().replace(".wav", "_java-nr.wav");

            try(AudioInputStream stream = new AudioInputStream(new ByteArrayInputStream(outBytes.array()), format,
                reduced.length))
            {
                AudioSystem.write(stream, AudioFileFormat.Type.WAVE, new File(out, name));
            }

            System.out.println("noise reduced " + name);
        }
    }
}
