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

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.HeuristicResult.Heuristic;
import io.github.dsheirer.module.analyze.SyntheticSignal.Type;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Signal heuristics with the power lines, on synthetic signals: 3 seconds at 4800 baud with a 137.3 Hz carrier offset
 * from the center
 */
public class SignalHeuristicsPowerLineTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final double OFFSET = 137.3;

    private record Analysis(List<HeuristicResult> results, double carrierOffset)
    {
        HeuristicResult get(Heuristic heuristic)
        {
            return results.stream().filter(result -> result.heuristic() == heuristic).findFirst().orElseThrow();
        }
    }

    private static Analysis analyze(Type type, double snr)
    {
        return analyze(type, snr, 4800.0);
    }

    private static Analysis analyze(Type type, double snr, double baudRate)
    {
        int samples = (int)(SAMPLE_RATE * 3.0);
        float[][] signal = SyntheticSignal.generate(type, SAMPLE_RATE, baudRate, OFFSET, snr, samples, 1);
        double bandwidth = type == Type.C4FM || type == Type.FSK2 ? 9000.0 : baudRate * 1.35;
        SignalHeuristics heuristics = new SignalHeuristics(SAMPLE_RATE,
            new SignalCenterer.Measurement(true, 0.0, bandwidth, snr - 1.3, SAMPLE_RATE));

        for(int start = 0; start + 2048 <= samples; start += 2048)
        {
            float[] i = new float[2048];
            float[] q = new float[2048];
            System.arraycopy(signal[0], start, i, 0, 2048);
            System.arraycopy(signal[1], start, q, 0, 2048);
            heuristics.receive(new ComplexSamples(i, q, 0));
        }

        List<HeuristicResult> results = heuristics.getResults();
        return new Analysis(results, heuristics.getCarrierOffset());
    }

    private static void assertPsk(Type type, double snr, String label)
    {
        Analysis analysis = analyze(type, snr);
        HeuristicResult psk = analysis.get(Heuristic.PSK);
        assertTrue(psk.score() >= 0.5, type + " PSK score " + psk.score());
        assertTrue(psk.value().startsWith(label), type + " PSK value " + psk.value());
        assertTrue(Math.abs(analysis.carrierOffset() - OFFSET) <= 1.0, type + " carrier " + analysis.carrierOffset());
    }

    @Test
    public void pskOrderAndCarrier()
    {
        assertPsk(Type.BPSK, 20.0, "BPSK");
        assertPsk(Type.QPSK, 20.0, "QPSK");
        assertPsk(Type.PSK8, 20.0, "8PSK");
        assertPsk(Type.PI4_DQPSK, 20.0, "π/4 DQPSK");
    }

    /**
     * The power lines find PSK that the differential coherence misses: QPSK at a low SNR, and offset QPSK, whose
     * envelope barely varies and whose phase changes aren't at the symbol instants
     */
    @Test
    public void pskWithoutCoherence()
    {
        assertPsk(Type.QPSK, 5.0, "QPSK");
        assertPsk(Type.OQPSK, 10.0, "QPSK");
    }

    /**
     * FSK signals aren't PSK, and their carrier is from their levels, unless C4FM's pi/4 QPSK pair is confirmed
     */
    @Test
    public void fskIsNotPsk()
    {
        for(Type type: new Type[]{Type.C4FM, Type.MSK, Type.GMSK, Type.FSK2})
        {
            Analysis analysis = analyze(type, 20.0);
            assertTrue(analysis.get(Heuristic.FSK).score() >= 0.5, type + " FSK");
            assertTrue(analysis.get(Heuristic.PSK).score() < 0.5, type + " PSK");
            assertTrue(Math.abs(analysis.carrierOffset() - OFFSET) <= 60.0, type + " carrier " +
                analysis.carrierOffset());
        }
    }

    /**
     * GMSK has DQPSK's phase changes and unclear levels, but its constant envelope and 2nd power line pair make it FSK,
     * and at 8000 baud it fingerprints as TETRAPOL
     */
    @Test
    public void gmskFingerprintsAsTetrapol()
    {
        Analysis analysis = analyze(Type.GMSK, 20.0, 8000.0);
        assertTrue(analysis.get(Heuristic.FSK).score() >= 0.5, "FSK " + analysis.get(Heuristic.FSK));
        assertTrue(analysis.get(Heuristic.PSK).score() < 0.5, "PSK " + analysis.get(Heuristic.PSK));
        HeuristicResult fingerprint = analysis.get(Heuristic.FINGERPRINT);
        assertTrue(fingerprint.value() != null && fingerprint.value().contains("Tetrapol"), fingerprint.toString());
        assertTrue(Math.abs(analysis.carrierOffset() - OFFSET) <= 5.0, "carrier " + analysis.carrierOffset());
    }

    @Test
    public void noiseIsNotPsk()
    {
        assertTrue(analyze(Type.NOISE, 0.0).get(Heuristic.PSK).score() == 0.0);
    }
}
