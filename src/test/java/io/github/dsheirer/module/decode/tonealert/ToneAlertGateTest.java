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

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ToneAlertGateTest
{
    private static final int BUFFER = 160;
    private static final long BUFFER_MILLISECONDS = 20;

    /**
     * Drives a gate with a simulated clock that advances 20 ms per 160 sample buffer.
     */
    private static class Harness implements ToneAlertGate.CallControl
    {
        long mNow = 1_000_000;
        boolean mOpen;
        int mStarts;
        int mEnds;
        boolean mCallActive;
        final ToneAlertGate mGate = new ToneAlertGate(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B,
            1.5, 30, new MinitorAlertTone(), this, () -> mNow, () -> mOpen);

        /**
         * @return per buffer result: 'M' muted, 'A' alert sound, 'C' channel audio
         */
        String feed(float[] audio)
        {
            StringBuilder results = new StringBuilder();

            for(int offset = 0; offset + BUFFER <= audio.length; offset += BUFFER)
            {
                float[] buffer = new float[BUFFER];
                System.arraycopy(audio, offset, buffer, 0, BUFFER);
                float[] output = mGate.process(buffer);
                results.append(output == null ? 'M' : output == buffer ? 'C' : 'A');
                mNow += BUFFER_MILLISECONDS;
            }

            return results.toString();
        }

        void silence(long milliseconds)
        {
            mNow += milliseconds;
        }

        @Override
        public void callStart()
        {
            assertFalse(mCallActive, "call already started");
            mCallActive = true;
            mStarts++;
        }

        @Override
        public void callContinuation()
        {
            assertTrue(mCallActive, "continuation without a call");
        }

        @Override
        public void callEnd()
        {
            assertTrue(mCallActive, "end without a call");
            mCallActive = false;
            mEnds++;
        }
    }

    @Test
    void closedMutesUntilPageThenAlertsThenHoldsThirtySeconds()
    {
        Harness harness = new Harness();

        assertEquals("M".repeat(100), harness.feed(AudioSignals.voice(2000)));
        assertEquals(0, harness.mStarts);

        String page = harness.feed(AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B));
        assertTrue(page.matches("M+A+"), page);
        //Audio opens during tone B, within about 0.6 seconds of tone B starting
        assertTrue(page.indexOf('A') <= 50 + 35, page);
        assertEquals(1, harness.mStarts);

        //Alert stops when the tones end and the dispatch audio plays
        String voice = harness.feed(AudioSignals.voice(10_000));
        assertTrue(voice.matches("A{0,6}C+"), voice);

        //Still open about 28 seconds after the tones ended, closed after 30
        harness.silence(18_000);
        assertEquals("C", harness.feed(AudioSignals.voice(20)));
        harness.silence(3_000);
        assertEquals("M".repeat(50), harness.feed(AudioSignals.voice(1000)));
        assertEquals(1, harness.mEnds);
        assertFalse(harness.mGate.isHeldOpen());
    }

    @Test
    void repeatedPageAlertsTwice()
    {
        Harness harness = new Harness();
        float[] page = AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B);
        String results = harness.feed(AudioSignals.concat(page, page, AudioSignals.voice(3000)));

        //Alert, then the second tone A plays as channel audio, then the second alert
        assertTrue(results.matches("M+A+C+A+C+"), results);
        assertEquals(1, harness.mStarts);
    }

    @Test
    void repeatedPageRestartsHoldTime()
    {
        Harness harness = new Harness();
        float[] page = AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B);
        harness.feed(AudioSignals.concat(page, AudioSignals.voice(500)));
        harness.mGate.carrierLost();
        harness.silence(25_000);
        harness.feed(AudioSignals.concat(page, AudioSignals.voice(500)));
        harness.mGate.carrierLost();
        harness.silence(25_000);
        assertEquals("C", harness.feed(AudioSignals.voice(20)));
        assertEquals(3, harness.mStarts);
    }

    @Test
    void carrierReturnsDuringHold()
    {
        Harness harness = new Harness();
        harness.feed(AudioSignals.concat(AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B),
            AudioSignals.voice(200)));
        harness.mGate.carrierLost();
        assertEquals(1, harness.mEnds);
        assertTrue(harness.mGate.isHeldOpen());

        harness.silence(5_000);
        assertEquals("C".repeat(50), harness.feed(AudioSignals.voice(1000)));
        assertEquals(2, harness.mStarts);
    }

    @Test
    void carrierLostDuringToneBStartsHold()
    {
        Harness harness = new Harness();
        harness.feed(AudioSignals.concat(AudioSignals.tone(TwoToneDetectorTest.TONE_A, 1000),
            AudioSignals.tone(TwoToneDetectorTest.TONE_B, 1500)));
        assertTrue(harness.mGate.isAlerting());
        harness.mGate.carrierLost();
        assertFalse(harness.mGate.isAlerting());
        harness.silence(10_000);
        assertEquals("C", harness.feed(AudioSignals.voice(20)));
    }

    @Test
    void openPlaysEverythingAndStillAlerts()
    {
        Harness harness = new Harness();
        harness.mOpen = true;
        String voice = harness.feed(AudioSignals.voice(1000));
        assertEquals("C".repeat(50), voice);
        assertEquals(1, harness.mStarts);

        String page = harness.feed(AudioSignals.page(TwoToneDetectorTest.TONE_A, TwoToneDetectorTest.TONE_B));
        assertTrue(page.matches("C+A+"), page);
    }

    @Test
    void closingTheMonitorMutesImmediately()
    {
        Harness harness = new Harness();
        harness.mOpen = true;
        harness.feed(AudioSignals.voice(500));
        harness.mOpen = false;
        assertEquals("M".repeat(25), harness.feed(AudioSignals.voice(500)));
        assertEquals(1, harness.mEnds);
    }

    @Test
    void builtInAlertSoundIsAudible()
    {
        MinitorAlertTone tone = new MinitorAlertTone();
        float[] samples = tone.next(8000);
        assertNotNull(samples);
        double energy = 0;

        for(float sample : samples)
        {
            energy += sample * sample;
            assertTrue(Math.abs(sample) <= 1.0f);
        }

        assertTrue(Math.sqrt(energy / samples.length) > 0.2);
        float[] next = tone.next(160);
        assertNotSame(samples, next);
        tone.restart();
        assertEquals(0.0f, tone.next(1)[0], 1e-6);
    }

    @Test
    void mutedBufferIsNull()
    {
        Harness harness = new Harness();
        assertNull(harness.mGate.process(new float[BUFFER]));
        float[] buffer = new float[BUFFER];
        harness.mOpen = true;
        assertSame(buffer, harness.mGate.process(buffer));
    }
}
