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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.HeuristicResult.Heuristic;
import io.github.dsheirer.module.decode.mpt1327.Sync;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

public class AFSKCandidateTest
{
    @Test
    void identifiesKeyedModemThroughSignalAnalyzer()
    {
        checkAnalyzer(AFSKMode.BELL_202);
        checkAnalyzer(AFSKMode.V23_MODE_2);
    }

    private static void checkAnalyzer(AFSKMode mode)
    {
        AnalysisSnapshot snapshot = analyze(modem(mode.mark, mode.space, mode.baud, 50000), true);
        assertEquals(mode.label, snapshot.getBestProtocol().name());
        assertTrue(snapshot.getBestProtocol().score() >= 0.8);
        assertTrue(snapshot.heuristics().stream().anyMatch(result -> result.heuristic() == Heuristic.VOICE &&
            result.score() == 0 && result.value() == null));
        assertTrue(snapshot.heuristics().stream().anyMatch(result -> result.heuristic() == Heuristic.BAUDED &&
            result.score() >= 0.8 && result.value().contains("1200 baud")));
    }

    @Test
    void prefersDecodedMpt1327ToGenericFfsk()
    {
        //Valid address codeword from MPT1327MessageFramerTest, repeated in 128-bit control slots.
        boolean[] sync = Sync.NORMAL.getControlSyncPattern().getPattern();
        long address = 0x8000040190005287L;
        float[] audio = new float[100000];
        double phase = 0;

        for(int x = 0; x < audio.length; x++)
        {
            int bit = (x * 1200 / 50000) % 128;
            boolean mark = bit < 20 ? sync[bit] : bit < 84 ? ((address >>> (83 - bit)) & 1) != 0 : bit % 3 == 0;
            phase += 2 * Math.PI * (mark ? 1200 : 1800) / 50000;
            audio[x] = (float)(0.5 * Math.sin(phase));
        }

        AnalysisSnapshot snapshot = analyze(audio, false);
        assertEquals("MPT-1327", snapshot.getBestProtocol().name(), snapshot.candidates().toString());
        assertTrue(snapshot.candidates().stream().anyMatch(result -> result.name().equals(AFSKMode.FFSK_1200.label)
            && result.validMessages() > 0 && result.score() < 0.5));
    }

    private static AnalysisSnapshot analyze(float[] audio, boolean keyed)
    {
        SignalAnalyzer analyzer = new SignalAnalyzer(50000, 25000);
        double phase = 0;

        for(int start = 0; start < audio.length; start += 2000)
        {
            float[] i = new float[2000];
            float[] q = new float[2000];
            double amplitude = !keyed || start % 12000 < 8000 ? 0.5 : 0.005;

            for(int x = 0; x < i.length; x++)
            {
                phase += 2 * Math.PI * 3000 * audio[start + x] / 50000;
                i[x] = (float)(amplitude * Math.cos(phase));
                q[x] = (float)(amplitude * Math.sin(phase));
            }

            analyzer.receive(new ComplexSamples(i, q, start / 50));
        }

        analyzer.complete();
        AnalysisSnapshot snapshot = analyzer.getSnapshot();
        assertEquals(AnalysisState.COMPLETE, snapshot.state(), snapshot.message());
        return snapshot;
    }

    @Test
    void detectsBurstsAcrossAudioBuffers()
    {
        AFSKCandidate candidate = new AFSKCandidate(AFSKMode.V23_MODE_2);
        candidate.start(50000);
        float[] data = modem(1300, 2100, 1200);

        for(int x = 0; x < 10; x++)
        {
            candidate.receiveAudio(new float[717]);
            candidate.receiveAudio(Arrays.copyOfRange(data, x * 400, x * 400 + 117));
            candidate.receiveAudio(Arrays.copyOfRange(data, x * 400 + 117, x * 400 + 400));
        }

        assertTrue(candidate.getScore() >= 0.8, candidate.getResult().toString());
        assertTrue(candidate.getResult().details().contains("1300/2100"));
    }

    @Test
    void distinguishesProfiles()
    {
        checkProfile(AFSKMode.BELL_202, 1200, 2200, 1200);
        checkProfile(AFSKMode.V23_MODE_1, 1300, 1700, 600);
        checkProfile(AFSKMode.V23_MODE_2, 1300, 2100, 1200);
        checkProfile(AFSKMode.V23_BACKWARD, 390, 450, 75);
        checkProfile(AFSKMode.FFSK_1200, 1200, 1800, 1200);
    }

    private static void checkProfile(AFSKMode expected, int mark, int space, int baud)
    {
        float[] audio = modem(mark, space, baud);

        for(AFSKMode mode: AFSKMode.values())
        {
            AFSKCandidate candidate = new AFSKCandidate(mode);
            candidate.start(50000);

            for(int x = 0; x < audio.length; x += 317)
            {
                candidate.receiveAudio(Arrays.copyOfRange(audio, x, Math.min(x + 317, audio.length)));
            }

            CandidateResult result = candidate.getResult();
            assertTrue(candidate.isRunning());

            if(mode == expected)
            {
                assertTrue(result.score() >= 0.95, result.toString());
                assertTrue(result.details().contains(baud + " baud, " + mark + "/" + space + " Hz"));
            }
            else
            {
                assertTrue(result.score() < 0.5, expected + " mistaken for " + result);
            }
        }
    }

    @Test
    void rejectsWrongClocksAndAliases()
    {
        reject(modem(1150, 1210, 75));
        reject(modem(1200, 2200, 600));
        reject(modem(1300, 2100, 300));
        reject(modem(1300, 2100, 600));
        reject(modem(1300, 2100, 2400));
    }

    @Test
    void rejectsNoiseAndSteadyTones()
    {
        reject(new float[8000]);
        reject(modem(1300, 1300, 1200));
        reject(modem(2100, 2100, 1200));
        float[] audio = new float[80000];
        Random random = new Random(23);

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)random.nextGaussian();
        }

        reject(audio);

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] = (float)(Math.sin(2 * Math.PI * 1300 * x / 8000) + Math.sin(2 * Math.PI * 2100 * x / 8000));
        }

        reject(audio);
    }

    private static void reject(float[] audio)
    {
        for(AFSKMode mode: AFSKMode.values())
        {
            AFSKCandidate candidate = new AFSKCandidate(mode);
            candidate.start(50000);
            candidate.receiveAudio(audio);
            assertTrue(candidate.isRunning());
            assertEquals(0, candidate.getResult().validMessages(), mode.label);
        }
    }

    private static float[] modem(int mark, int space, int baud)
    {
        return modem(mark, space, baud, 8000);
    }

    //Continuous phase FSK with a receiver offset, additive noise and fractional samples per symbol.
    private static float[] modem(int mark, int space, int baud, int sampleRate)
    {
        Random random = new Random(23);
        float[] audio = new float[80000];
        int previous = -1;
        int tone = 0;
        double phase = 0;

        for(int x = 0; x < audio.length; x++)
        {
            int symbol = x * baud / sampleRate;

            if(symbol != previous)
            {
                tone = random.nextBoolean() ? mark : space;
                previous = symbol;
            }

            phase += 2 * Math.PI * tone / sampleRate;
            audio[x] = (float)(0.3 + 0.5 * Math.sin(phase) + 0.02 * random.nextGaussian());
        }

        return audio;
    }
}
