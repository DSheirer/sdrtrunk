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

import java.util.Random;

/**
 * Synthesized 8 kHz demodulated audio for the station alert tests.  Tones carry a 100 Hz CTCSS tone and noise.
 */
final class AudioSignals
{
    private static final double SAMPLE_RATE = 8000.0;
    private static final Random RANDOM = new Random(1234);

    private AudioSignals()
    {
    }

    static int samples(int milliseconds)
    {
        return (int)(SAMPLE_RATE * milliseconds / 1000);
    }

    static float[] tone(double frequency, int milliseconds)
    {
        float[] audio = new float[samples(milliseconds)];
        double phase = RANDOM.nextDouble() * 2 * Math.PI;

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(0.3 * Math.sin(phase + 2 * Math.PI * frequency * x / SAMPLE_RATE) +
                0.05 * Math.sin(2 * Math.PI * 100.0 * x / SAMPLE_RATE) + 0.02 * RANDOM.nextGaussian());
        }

        return audio;
    }

    /**
     * Standard Minitor page: tone A for 1 second then tone B for 3 seconds.
     */
    static float[] page(double toneA, double toneB)
    {
        return concat(tone(toneA, 1000), tone(toneB, 3000));
    }

    static float[] noise(int milliseconds)
    {
        float[] audio = new float[samples(milliseconds)];

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(0.2 * RANDOM.nextGaussian());
        }

        return audio;
    }

    /**
     * Voice-like audio: a wandering pitch with many harmonics and syllable envelopes.
     */
    static float[] voice(int milliseconds)
    {
        float[] audio = new float[samples(milliseconds)];
        double pitch = 160;
        double phase = 0;

        for(int x = 0; x < audio.length; x++)
        {
            pitch = Math.max(90, Math.min(260, pitch + RANDOM.nextGaussian() * 0.5));
            phase += 2 * Math.PI * pitch / SAMPLE_RATE;
            double sample = 0;

            for(int harmonic = 1; harmonic <= 15; harmonic++)
            {
                sample += Math.sin(phase * harmonic) / harmonic;
            }

            double envelope = 0.5 + 0.5 * Math.sin(2 * Math.PI * 4.0 * x / SAMPLE_RATE);
            audio[x] = (float)(0.15 * envelope * sample + 0.01 * RANDOM.nextGaussian());
        }

        return audio;
    }

    static float[] concat(float[]... parts)
    {
        int length = 0;

        for(float[] part : parts)
        {
            length += part.length;
        }

        float[] audio = new float[length];
        int offset = 0;

        for(float[] part : parts)
        {
            System.arraycopy(part, 0, audio, offset, part.length);
            offset += part.length;
        }

        return audio;
    }
}
