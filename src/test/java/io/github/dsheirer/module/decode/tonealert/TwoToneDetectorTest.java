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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TwoToneDetectorTest
{
    static final double TONE_A = 524.8;
    static final double TONE_B = 707.3;

    private static class Counter implements TwoToneDetector.Listener
    {
        int mDetected;
        int mEnded;

        @Override
        public void twoToneDetected()
        {
            mDetected++;
        }

        @Override
        public void twoToneEnded()
        {
            mEnded++;
        }
    }

    private static TwoToneDetector detector(Counter counter)
    {
        return new TwoToneDetector(TONE_A, TONE_B, TwoToneDetector.DEFAULT_TOLERANCE_PERCENT,
            TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS, TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS, counter);
    }

    private static void feed(TwoToneDetector detector, float[] audio)
    {
        for(int offset = 0; offset < audio.length; offset += 160)
        {
            int length = Math.min(160, audio.length - offset);
            float[] buffer = new float[length];
            System.arraycopy(audio, offset, buffer, 0, length);
            detector.process(buffer);
        }
    }

    @Test
    void detectsPageWithCtcssAndNoise()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.noise(500), AudioSignals.page(TONE_A, TONE_B),
            AudioSignals.noise(1000)));
        assertEquals(1, counter.mDetected);
        assertEquals(1, counter.mEnded);
        assertFalse(detector.isMatched());
    }

    @Test
    void recoversFromInvalidSamples()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        float[] invalid = AudioSignals.noise(200);
        invalid[10] = Float.NaN;
        invalid[20] = Float.POSITIVE_INFINITY;
        feed(detector, AudioSignals.concat(invalid, AudioSignals.page(TONE_A, TONE_B), AudioSignals.noise(500)));
        assertEquals(1, counter.mDetected);
        assertEquals(1, counter.mEnded);
    }

    @Test
    void detectsRepeatedPageTwice()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.page(TONE_A, TONE_B), AudioSignals.page(TONE_A, TONE_B),
            AudioSignals.noise(500)));
        assertEquals(2, counter.mDetected);
        assertEquals(2, counter.mEnded);
    }

    @Test
    void detectsRepeatedPageWithGap()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.page(TONE_A, TONE_B), AudioSignals.noise(800),
            AudioSignals.page(TONE_A, TONE_B), AudioSignals.noise(500)));
        assertEquals(2, counter.mDetected);
        assertEquals(2, counter.mEnded);
    }

    @Test
    void detectsShortBTone()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 1000), AudioSignals.tone(TONE_B, 800),
            AudioSignals.noise(300)));
        assertEquals(1, counter.mDetected);
    }

    @Test
    void rejectsNeighboringToneB()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.page(TONE_A, TONE_B * 1.03));
        feed(detector, AudioSignals.page(TONE_A * 0.97, TONE_B));
        assertEquals(0, counter.mDetected);
    }

    @Test
    void rejectsSwappedTones()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.page(TONE_B, TONE_A));
        assertEquals(0, counter.mDetected);
    }

    @Test
    void rejectsShortToneA()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 200), AudioSignals.tone(TONE_B, 3000)));
        assertEquals(0, counter.mDetected);
    }

    @Test
    void detectsMinimumLengthTones()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        float[] page = AudioSignals.concat(AudioSignals.tone(TONE_A, 300), AudioSignals.tone(TONE_B, 300));
        feed(detector, AudioSignals.concat(AudioSignals.noise(300), page, AudioSignals.noise(300), page,
            AudioSignals.noise(300)));
        assertEquals(2, counter.mDetected);
        assertEquals(2, counter.mEnded);
    }

    @Test
    void rejectsToneShorterThanMinimum()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.noise(300), AudioSignals.tone(TONE_A, 200),
            AudioSignals.tone(TONE_B, 1000), AudioSignals.noise(300), AudioSignals.tone(TONE_A, 1000),
            AudioSignals.tone(TONE_B, 200), AudioSignals.noise(300)));
        assertEquals(0, counter.mDetected);
    }

    @Test
    void detectsToneWithExtraZeroCrossingsFromInterference()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        float[] toneB = AudioSignals.tone(TONE_B, 3000);

        for(int x = 0; x < toneB.length; x++)
        {
            toneB[x] += (float)(0.12 * Math.sin(2 * Math.PI * 3100.0 * x / 8000.0));
        }

        feed(detector, AudioSignals.concat(AudioSignals.noise(300), AudioSignals.tone(TONE_A, 1000), toneB,
            AudioSignals.noise(300)));
        assertEquals(1, counter.mDetected);
        assertEquals(1, counter.mEnded);
    }

    @Test
    void rejectsVoiceAndNoise()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.voice(20000), AudioSignals.noise(5000)));
        assertEquals(0, counter.mDetected);
    }

    @Test
    void laneStationTones()
    {
        double a = 1153.4;
        double b = 1357.6;
        double[][] detected = {{a, b}, {a * 1.01, b * 0.99}, {a * 0.99, b * 1.01}, {a * 1.014, b * 0.986}};
        double[][] rejected = {{a * 1.017, b}, {a, b * 0.983}, {1122.5, b}, {1185.2, b}, {a, 1321.5}, {a, 1395.0},
            {b, a}};

        for(double[] tones : detected)
        {
            Counter counter = new Counter();
            TwoToneDetector detector = new TwoToneDetector(a, b, 1.5, TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS,
                TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS, counter);
            feed(detector, AudioSignals.concat(AudioSignals.page(tones[0], tones[1]),
                AudioSignals.page(tones[0], tones[1]), AudioSignals.noise(500)));
            assertEquals(2, counter.mDetected, "A " + tones[0] + " B " + tones[1]);
        }

        for(double[] tones : rejected)
        {
            Counter counter = new Counter();
            TwoToneDetector detector = new TwoToneDetector(a, b, 1.5, TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS,
                TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS, counter);
            feed(detector, AudioSignals.page(tones[0], tones[1]));
            assertEquals(0, counter.mDetected, "A " + tones[0] + " B " + tones[1]);
        }
    }

    @Test
    void detectsSingleLongTonePage()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = new TwoToneDetector(TONE_A, TONE_A, 1.5, 700, 500, counter);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 3000), AudioSignals.noise(300)));
        assertEquals(1, counter.mDetected);
        assertEquals(1, counter.mEnded);
    }

    @Test
    void longToneFieldUsesItsOwnMinimum()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = TwoToneDetector.forLongTone(TONE_A, 1.5, 3000, counter);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 2000), AudioSignals.noise(300)));
        assertEquals(0, counter.mDetected);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 3000), AudioSignals.noise(300)));
        assertEquals(1, counter.mDetected);
        assertEquals(1, counter.mEnded);
    }

    @Test
    void resetEndsDetectedPage()
    {
        Counter counter = new Counter();
        TwoToneDetector detector = detector(counter);
        feed(detector, AudioSignals.concat(AudioSignals.tone(TONE_A, 1000), AudioSignals.tone(TONE_B, 1500)));
        assertTrue(detector.isMatched());
        detector.reset();
        assertEquals(1, counter.mEnded);
        assertFalse(detector.isMatched());
    }
}
