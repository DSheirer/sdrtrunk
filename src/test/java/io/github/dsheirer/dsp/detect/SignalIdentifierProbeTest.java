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
package io.github.dsheirer.dsp.detect;

import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceTone;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The tone or code of an FM transmission read from the channel's demodulated audio
 */
public class SignalIdentifierProbeTest
{
    private static final double RATE = 8000;
    private static final int BUFFER = 512;

    /**
     * Runs the probe over demodulated audio that arrives without a gap
     * @param listed tone of a listing on the frequency, or null
     * @param seconds receives the seconds into the audio of each report
     */
    private static List<RadioReferenceTone> run(float[] audio, RadioReferenceTone listed, List<Double> seconds)
    {
        List<RadioReferenceTone> reported = new ArrayList<>();
        long[] nanoseconds = new long[1];
        int[] position = new int[1];
        SignalIdentifierProbe probe = new SignalIdentifierProbe(true, tone -> tone.equals(listed), tone -> {
            reported.add(tone);
            seconds.add(position[0] / RATE);
        }, () -> nanoseconds[0]);

        for(int start = 0; start + BUFFER <= audio.length; start += BUFFER)
        {
            float[] buffer = new float[BUFFER];
            System.arraycopy(audio, start, buffer, 0, BUFFER);
            position[0] = start + BUFFER;
            nanoseconds[0] = (long)(position[0] / RATE * 1e9);
            probe.getBufferListener().receive(buffer);
        }

        return reported;
    }

    private static List<RadioReferenceTone> run(float[] audio)
    {
        return run(audio, null, new ArrayList<>());
    }

    /**
     * Demodulated audio of a voice-band tone that wanders, with a squelch tone that changes to the next of the tones
     * every so many seconds
     */
    private static float[] transmission(double[] tones, double secondsPerTone, double seconds, Random random)
    {
        int length = (int)(RATE * seconds);
        float[] audio = new float[length];
        double audioPhase = 0, tonePhase = 0;

        for(int x = 0; x < length; x++)
        {
            double toneHertz = tones[(int)(x / RATE / secondsPerTone) % tones.length];
            double pitch = 500 + 1500 * (0.5 + 0.5 * Math.sin(2 * Math.PI * 1.3 * x / RATE));
            audioPhase += 2 * Math.PI * pitch / RATE;
            tonePhase += 2 * Math.PI * toneHertz / RATE;
            audio[x] = (float)(0.4 * Math.sin(audioPhase) + 0.15 * Math.sin(tonePhase) + 0.01 * random.nextGaussian());
        }

        return audio;
    }

    private static float[] transmission(double toneHertz, double seconds, Random random)
    {
        return transmission(new double[]{toneHertz}, seconds, seconds, random);
    }

    /**
     * Demodulated audio of a DCS code: the 23 bit code word, least significant bit first, at 134.4 bits per second
     */
    private static float[] code(DCSCode code, double seconds)
    {
        int length = (int)(RATE * seconds);
        float[] audio = new float[length];
        float level = 0;

        for(int x = 0; x < length; x++)
        {
            int bit = (int)(x * 134.4 / RATE) % 23;
            float target = ((code.getValue() >> (22 - bit)) & 1) == 1 ? 0.15f : -0.15f;
            //The transmitter low pass filters the code
            level += (target - level) * 0.15f;
            audio[x] = level;
        }

        return audio;
    }

    @Test
    public void reportsTheToneOfAnFmTransmissionOnce()
    {
        List<RadioReferenceTone> reported = run(transmission(123.0, 6, new Random(1)));
        assertEquals(1, reported.size(), reported.toString());
        assertEquals(RadioReferenceTone.Type.CTCSS, reported.get(0).type());
        assertEquals(CTCSSCode.fromFrequency(123.0f), reported.get(0).ctcssCode());
        assertEquals(RadioReferenceTone.parse("123.0 PL"), reported.get(0), "the same as the listing's tone");
    }

    @Test
    public void audioWithoutAToneHasNoTone()
    {
        Random random = new Random(2);
        float[] audio = new float[(int)(RATE * 30)];

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(0.3 * random.nextGaussian());
        }

        assertTrue(run(audio).isEmpty());
    }

    /**
     * A tone that a listing on the frequency has is reported as soon as it is detected, and any other tone only after
     * it has stayed the detected one for {@link SignalIdentifierProbe#UNLISTED_TONE_SECONDS}.
     */
    @Test
    public void aToneNoListingHasIsReportedLater()
    {
        RadioReferenceTone tone = RadioReferenceTone.parse("131.8 PL");
        List<Double> listed = new ArrayList<>();
        List<Double> unlisted = new ArrayList<>();
        assertEquals(List.of(tone), run(transmission(131.8, 6, new Random(3)), tone, listed));
        assertEquals(List.of(tone), run(transmission(131.8, 6, new Random(3)), null, unlisted));
        assertTrue(listed.get(0) < 0.5, "listed tone reported at " + listed.get(0) + " s");
        double later = unlisted.get(0) - listed.get(0);
        assertTrue(later >= SignalIdentifierProbe.UNLISTED_TONE_SECONDS - 0.1 &&
            later <= SignalIdentifierProbe.UNLISTED_TONE_SECONDS + 0.3, "later by " + later + " s");
    }

    /**
     * A signal tuned off its centre gives a tone that changes every 0.5 to 1.0 seconds between neighbouring tones.
     * None of those is reported; the tone it settles on is.
     */
    @Test
    public void aWanderingToneIsNotReportedUntilItSettles()
    {
        float[] wandering = transmission(new double[]{136.5, 131.8, 127.3, 131.8}, 0.75, 6, new Random(4));
        float[] settled = transmission(131.8, 4, new Random(5));
        float[] audio = new float[wandering.length + settled.length];
        System.arraycopy(wandering, 0, audio, 0, wandering.length);
        System.arraycopy(settled, 0, audio, wandering.length, settled.length);

        List<Double> seconds = new ArrayList<>();
        List<RadioReferenceTone> reported = run(audio, null, seconds);
        assertEquals(List.of(RadioReferenceTone.parse("131.8 PL")), reported, seconds.toString());
        assertTrue(seconds.get(0) > 6.0, "reported at " + seconds.get(0) + " s");
    }

    @Test
    public void reportsTheCodeOfAnFmTransmission()
    {
        RadioReferenceTone listed = new RadioReferenceTone(RadioReferenceTone.Type.DCS, null, DCSCode.N023, 0);
        List<Double> seconds = new ArrayList<>();
        assertEquals(List.of(listed), run(code(DCSCode.N023, 4), listed, seconds));
        assertTrue(seconds.get(0) < 1.0, "reported at " + seconds.get(0) + " s");
    }
}
