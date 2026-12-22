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

import io.github.dsheirer.module.analyze.DataCandidate.Mode;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.pager.PagerSignalGenerator;
import io.github.dsheirer.module.decode.pager.flex.FlexMode;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class AdditionalCandidateTest
{
    @Test
    void identifiesPocsagRatesAndAudioTones()
    {
        List<Integer> bits = PagerSignalGenerator.pocsagTransmission(
            List.of(PagerSignalGenerator.pocsagAlphaPage(123456, 3, "TEST")), List.of(123456));

        for(int rate: new int[]{512, 1200, 2400})
        {
            float[] samples = new PagerSignalGenerator().silence(0.3)
                .symbols(PagerSignalGenerator.bitsLowIsOne(bits), rate).silence(0.3).getSamples();
            CandidateResult result = audio(new PagingCandidate(), samples);
            assertEquals("POCSAG " + rate, result.name());
            assertTrue(result.details().contains("2FSK"));
            assertEquals((bits.size() - 576) / 544, result.validMessages());
        }

        float[] afsk = new PagerSignalGenerator().silence(0.3).afsk(bits, 512, 2200, 1200).silence(0.3).getSamples();
        assertTrue(audio(new PagingCandidate(), afsk).details().contains("AFSK"));
    }

    @Test
    void identifiesEachFlexModeEvenWithoutPages()
    {
        for(FlexMode mode: FlexMode.values())
        {
            PagerSignalGenerator generator = new PagerSignalGenerator().silence(0.3);
            generator.flexFrame(mode, 5, 64, new int[mode.getPhaseCount()][]);
            generator.flexFrame(mode, 5, 65, new int[mode.getPhaseCount()][]);
            CandidateResult result = audio(new PagingCandidate(), generator.silence(0.3).getSamples());
            assertEquals("FLEX " + mode, result.name());
            assertEquals(2, result.validMessages());
            assertTrue(result.details().contains(mode.getSymbolRate() + " baud"));
            AnalysisSnapshot snapshot = new AnalysisSnapshot(AnalysisState.COMPLETE, 5000, 0, 15000, 25,
                List.of(result), List.of(), null, 929000000);
            assertTrue(AnalysisChannel.create(snapshot).getAuxDecodeConfiguration().getAuxDecoders()
                .contains(DecoderType.PAGER));
        }
    }

    @Test
    void railroadRequiresBothSyncAndBch()
    {
        String bits = "10".repeat(32) + "10101011100010010" +
            "001101001001110000001100101110111100001001011" + "110110001011100110";
        assertEquals(1, rail(bits, false).validMessages());
        assertEquals(1, rail(bits, true).validMessages());
        assertEquals(0, rail(bits.substring(0, bits.length() - 1) + "1", false).validMessages());
        assertEquals(0, rail(bits.replace("10101011100010010", "10101011100010011"), false).validMessages());
    }

    private static CandidateResult rail(String bits, boolean invert)
    {
        List<Integer> data = (bits + "101010").chars().map(c -> c - '0').boxed().toList();
        float[] samples = new PagerSignalGenerator().noise(0.01)
            .afsk(data, 1200, invert ? 1800 : 1200, invert ? 1200 : 1800).getSamples();
        return audio(new DataCandidate(Mode.RAIL), samples);
    }

    private static CandidateResult audio(ProtocolCandidate candidate, float[] samples)
    {
        candidate.start(50000);
        for(int x = 0; x < samples.length; x += 173)
        {
            candidate.receiveAudio(Arrays.copyOfRange(samples, x, Math.min(x + 173, samples.length)));
        }
        candidate.stop();
        return candidate.getResult();
    }

    @Test
    void dStarRequiresCorrectSuperframeSpacing()
    {
        int[] symbols = new Random(31).ints(4500, 0, 2).map(v -> v == 0 ? -1200 : 1200).toArray();
        for(int x = 0; x < 24; x++)
        {
            int value = (0xAAB468 & (1 << (23 - x))) == 0 ? -1200 : 1200;
            symbols[200 + x] = symbols[2216 + x] = symbols[4232 + x] = value;
        }
        for(int rate: new int[]{25000, 50000})
        {
            assertEquals(2, direct(Mode.DSTAR, symbols, rate).validMessages());
            assertEquals(0, direct(Mode.M17, symbols, rate).validMessages());
        }
        Arrays.fill(symbols, 2216, 2240, 1200);
        assertEquals(0, direct(Mode.DSTAR, symbols, 50000).validMessages());
    }

    @Test
    void m17RequiresRepeatedFourLevelFrames()
    {
        int[] symbols = new Random(17).ints(1800, 0, 4).map(v -> 1600 * v - 2400).toArray();
        int[] sync = {-2400, -2400, -2400, -2400, 2400, 2400, -2400, 2400};
        for(int x = 200; x < symbols.length - 8; x += 192)
        {
            System.arraycopy(sync, 0, symbols, x, 8);
        }
        for(int rate: new int[]{25000, 50000})
        {
            assertTrue(direct(Mode.M17, symbols, rate).score() > 0.9);
            assertEquals(0, direct(Mode.DSTAR, symbols, rate).validMessages());
        }
        Arrays.setAll(symbols, x -> symbols[x] > 0 ? 2400 : -2400);
        assertEquals(0, direct(Mode.M17, symbols, 50000).validMessages());
    }

    @Test
    void shortRecordingWithNoCarrierPeakStillReachesDecoders()
    {
        SignalAnalyzer analyzer = new SignalAnalyzer(25000, 20000);
        //Flat zero input keeps the center search open beyond the one second minimum.
        for(int x = 0; x < 14; x++)
        {
            analyzer.receive(new ComplexSamples(new float[2048], new float[2048], 0));
        }
        assertEquals(AnalysisState.ACQUIRING, analyzer.getState());
        analyzer.complete();
        assertEquals(AnalysisState.COMPLETE, analyzer.getState(), analyzer.getSnapshot().message());
        assertTrue(analyzer.getSnapshot().candidates().stream().anyMatch(c -> c.name().equals("M17")));
    }

    //Continuous phase frequency modulation with offset, noise and fractional sample timing.
    private static CandidateResult direct(Mode mode, int[] symbols, int rate)
    {
        DataCandidate candidate = new DataCandidate(mode);
        candidate.start(rate);
        Random noise = new Random(151);
        double phase = 0;
        int length = symbols.length * rate / 4800;
        for(int start = 0; start < length; start += 257)
        {
            float[] i = new float[Math.min(length - start, 257)];
            float[] q = new float[i.length];
            for(int x = 0; x < i.length; x++)
            {
                phase += 2 * Math.PI * (310 + symbols[(start + x) * 4800 / rate]) / rate;
                i[x] = (float)(Math.cos(phase) + 0.01 * noise.nextGaussian());
                q[x] = (float)(Math.sin(phase) + 0.01 * noise.nextGaussian());
            }
            candidate.receive(new ComplexSamples(i, q, 0));
        }
        assertTrue(candidate.isRunning());
        return candidate.getResult();
    }
}
