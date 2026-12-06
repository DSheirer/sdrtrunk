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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.module.decode.moto.type.NoiseReduction;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Background noise reduction on Motorola Type II analog voice channels.
 */
public class BackgroundNoiseReducerTest
{
    private static final int RATE = BackgroundNoiseReducer.SAMPLE_RATE;
    private long mNow;

    /**
     * Steady background: hiss plus tones at 360 and 480 Hz, the same character from call to call.
     */
    private static float[] background(int samples, long seed)
    {
        Random random = new Random(seed);
        float[] audio = new float[samples];

        for(int x = 0; x < samples; x++)
        {
            audio[x] = (float)(0.004 * random.nextGaussian() + 0.01 * Math.sin(2 * Math.PI * 360.0 * x / RATE) +
                0.008 * Math.sin(2 * Math.PI * 480.0 * x / RATE));
        }

        return audio;
    }

    /**
     * A transmission: background throughout, a voice-like tone complex for voiceSeconds, then the bare background.
     */
    private static float[] transmission(double voiceSeconds, double endingSeconds, long seed)
    {
        int voice = (int)(voiceSeconds * RATE);
        float[] audio = background(voice + (int)(endingSeconds * RATE), seed);

        for(int x = 0; x < voice; x++)
        {
            double syllable = 0.5 + 0.5 * Math.sin(2 * Math.PI * 3.0 * x / RATE);
            audio[x] += (float)(syllable * (0.2 * Math.sin(2 * Math.PI * 700.0 * x / RATE) +
                0.15 * Math.sin(2 * Math.PI * 1300.0 * x / RATE) + 0.1 * Math.sin(2 * Math.PI * 2100.0 * x / RATE)));
        }

        return audio;
    }

    private float[] run(BackgroundNoiseReducer reducer, float[] audio, int bufferLength)
    {
        float[] output = new float[audio.length];

        for(int offset = 0; offset < audio.length; offset += bufferLength)
        {
            int length = Math.min(bufferLength, audio.length - offset);
            float[] buffer = new float[length];
            System.arraycopy(audio, offset, buffer, 0, length);
            float[] filtered = reducer.filter(buffer);
            assertEquals(length, filtered.length, "A buffer comes back the length it went in");
            System.arraycopy(filtered, 0, output, offset, length);
            mNow += length * 1_000_000_000L / RATE;
        }

        return output;
    }

    private static double power(float[] audio, int start, int end)
    {
        double sum = 0.0;

        for(int x = start; x < end; x++)
        {
            sum += audio[x] * audio[x];
        }

        return sum / (end - start);
    }

    private static double decibels(double ratio)
    {
        return 10.0 * Math.log10(ratio);
    }

    private BackgroundNoiseReducer reducer(BackgroundNoiseProfile profile)
    {
        return new BackgroundNoiseReducer(profile, NoiseReduction.STRONG.getLimit(), () -> mNow);
    }

    @Test
    void audioIsUnchangedApartFromTheDelayUntilTheBackgroundIsLearned()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        float[] audio = transmission(2.0, 0.0, 1);
        float[] output = run(reducer(profile), audio, 160);
        int delay = BackgroundNoiseReducer.DELAY;

        for(int x = delay; x < audio.length; x++)
        {
            assertEquals(audio[x - delay], output[x], 1.0e-4, "sample " + x);
        }

        for(int x = 0; x < delay; x++)
        {
            assertEquals(0.0f, output[x], 1.0e-6);
        }

        assertNull(profile.getPower());
    }

    @Test
    void theBackgroundIsLearnedFromEndingsAndThenTurnedDownWhileTheVoiceIsKept()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");

        for(int call = 0; call < 3; call++)
        {
            BackgroundNoiseReducer reducer = reducer(profile);
            run(reducer, transmission(3.0, 1.5, 10 + call), 160);
            reducer.transmissionEnded();
        }

        assertEquals(3, profile.getEndings());
        assertNotNull(profile.getPower());

        float[] audio = transmission(3.0, 1.5, 99);
        float[] output = run(reducer(profile), audio, 160);
        int delay = BackgroundNoiseReducer.DELAY;

        //The ending, clear of the voice and of the time the reduction takes to settle
        double endingChange = decibels(power(output, (int)(3.6 * RATE) + delay, (int)(4.4 * RATE) + delay) /
            power(audio, (int)(3.6 * RATE), (int)(4.4 * RATE)));
        double voiceChange = decibels(power(output, RATE + delay, 2 * RATE + delay) / power(audio, RATE, 2 * RATE));

        assertTrue(endingChange < -10.0, "Background turned down by more than 10 dB, was " + endingChange);
        assertTrue(endingChange > -18.5, "Never more than 18 dB, was " + endingChange);
        assertTrue(Math.abs(voiceChange) < 0.5, "Voice level kept within 0.5 dB, was " + voiceChange);
    }

    @Test
    void anEndingIsNotLearnedWhenTheVoiceRunsToTheEnd()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        BackgroundNoiseReducer reducer = reducer(profile);
        run(reducer, transmission(3.0, 0.2, 5), 160);
        reducer.transmissionEnded();
        assertEquals(0, profile.getEndings());
    }

    @Test
    void aGapInTheAudioEndsTheTransmissionAndItsEndingIsLearned()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        BackgroundNoiseReducer reducer = reducer(profile);
        run(reducer, transmission(3.0, 1.5, 6), 160);
        assertEquals(0, profile.getEndings());
        mNow += 2_000_000_000L;
        run(reducer, transmission(3.0, 1.5, 7), 160);
        assertEquals(1, profile.getEndings());
    }

    @Test
    void theResultDoesNotDependOnTheBufferLength()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");

        for(int call = 0; call < 2; call++)
        {
            BackgroundNoiseReducer reducer = reducer(profile);
            run(reducer, transmission(3.0, 1.5, 20 + call), 160);
            reducer.transmissionEnded();
        }

        float[] audio = transmission(3.0, 1.5, 30);
        float[] small = run(reducer(profile), audio, 37);
        float[] large = run(reducer(profile), audio, 2048);

        for(int x = 0; x < audio.length; x++)
        {
            assertEquals(small[x], large[x], 1.0e-6, "sample " + x);
        }
    }

    @Test
    void theProfileWaitsForTwoEndingsAndRefusesOneAtAnotherLevel()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        float[] ending = new float[BackgroundNoiseReducer.BIN_COUNT];
        java.util.Arrays.fill(ending, 1.0f);
        float[] loud = new float[BackgroundNoiseReducer.BIN_COUNT];
        java.util.Arrays.fill(loud, 10.0f);

        assertTrue(profile.learn(ending));
        assertNull(profile.getPower(), "One ending is not enough");
        assertFalse(profile.learn(loud), "10 dB louder is not the background");
        assertTrue(profile.learn(ending));
        assertNotNull(profile.getPower());
        assertEquals(1.0f, profile.getPower()[10], 1.0e-6);
    }

    @Test
    void theProfileStartsAgainWhenTheBackgroundHasChanged()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        float[] ending = new float[BackgroundNoiseReducer.BIN_COUNT];
        java.util.Arrays.fill(ending, 1.0f);
        float[] loud = new float[BackgroundNoiseReducer.BIN_COUNT];
        java.util.Arrays.fill(loud, 10.0f);
        profile.learn(ending);
        profile.learn(ending);

        for(int x = 1; x < BackgroundNoiseProfile.REFUSALS_BEFORE_RESTART; x++)
        {
            assertFalse(profile.learn(loud));
        }

        assertTrue(profile.learn(loud), "The fifth in a row starts the profile again");
        assertNull(profile.getPower(), "and it is not used until a second ending agrees");
        assertTrue(profile.learn(loud));
        assertEquals(10.0f, profile.getPower()[10], 1.0e-5);
    }

    @Test
    void theSettingIsOffByDefault()
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        assertEquals(NoiseReduction.OFF, config.getNoiseReduction());
        config.setNoiseReduction(null);
        assertEquals(NoiseReduction.OFF, config.getNoiseReduction());
    }

    @Test
    void gentleTurnsTheBackgroundDownByNoMoreThanNineDecibels()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");

        for(int call = 0; call < 3; call++)
        {
            BackgroundNoiseReducer reducer = reducer(profile);
            run(reducer, transmission(3.0, 1.5, 40 + call), 160);
            reducer.transmissionEnded();
        }

        float[] audio = transmission(3.0, 1.5, 77);
        float[] output = run(new BackgroundNoiseReducer(profile, NoiseReduction.GENTLE.getLimit(), () -> mNow), audio,
            160);
        int delay = BackgroundNoiseReducer.DELAY;
        double endingChange = decibels(power(output, (int)(3.6 * RATE) + delay, (int)(4.4 * RATE) + delay) /
            power(audio, (int)(3.6 * RATE), (int)(4.4 * RATE)));
        double voiceChange = decibels(power(output, RATE + delay, 2 * RATE + delay) / power(audio, RATE, 2 * RATE));

        assertTrue(endingChange < -6.0 && endingChange > -9.5, "Between 6 and 9.5 dB down, was " + endingChange);
        assertTrue(Math.abs(voiceChange) < 0.5, "Voice level kept within 0.5 dB, was " + voiceChange);
    }

    @Test
    void thePlaylistSavesTheStrength() throws Exception
    {
        com.fasterxml.jackson.dataformat.xml.XmlMapper mapper = new com.fasterxml.jackson.dataformat.xml.XmlMapper();
        mapper.configure(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        config.setNoiseReduction(NoiseReduction.GENTLE);
        String xml = mapper.writeValueAsString(config);
        assertEquals(NoiseReduction.GENTLE,
            mapper.readValue(xml, DecodeConfigMotorolaTypeII.class).getNoiseReduction());

        //A playlist saved before the setting existed
        String before = xml.replace("<noise_reduction>GENTLE</noise_reduction>", "");
        assertFalse(before.contains("noise_reduction"), before);
        assertEquals(NoiseReduction.OFF,
            mapper.readValue(before, DecodeConfigMotorolaTypeII.class).getNoiseReduction());
    }

    @Test
    void theAudioModuleTeachesTheProfileWhenTheTransmissionEnds()
    {
        BackgroundNoiseProfile profile = new BackgroundNoiseProfile("test");
        BackgroundNoiseReducer reducer = reducer(profile);
        MotorolaTypeIIAudioModule module = new MotorolaTypeIIAudioModule(new io.github.dsheirer.alias.AliasList("test"),
            java.util.List.of(reducer), reducer);
        module.getSquelchStateListener().receive(io.github.dsheirer.audio.squelch.SquelchStateEvent.create(
            io.github.dsheirer.audio.squelch.SquelchState.UNSQUELCH));
        float[] audio = transmission(3.0, 1.5, 5);

        for(int x = 0; x + 160 <= audio.length; x += 160)
        {
            module.receive(java.util.Arrays.copyOfRange(audio, x, x + 160));
        }

        assertEquals(0, profile.getEndings());
        module.getSquelchStateListener().receive(io.github.dsheirer.audio.squelch.SquelchStateEvent.create(
            io.github.dsheirer.audio.squelch.SquelchState.SQUELCH));
        assertEquals(1, profile.getEndings());

        //Stopping the channel without audio since then does not learn the same ending again
        module.stop();
        assertEquals(1, profile.getEndings());
    }
}
