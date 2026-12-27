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

import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static io.github.dsheirer.module.analyze.HeuristicResult.Heuristic.BAUDED;
import static io.github.dsheirer.module.analyze.HeuristicResult.Heuristic.FSK;
import static io.github.dsheirer.module.analyze.HeuristicResult.Heuristic.PSK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignalAnalyzerStageTest
{
    private Set<String> select(double rate, double strength, double fsk, double psk)
    {
        return SignalAnalyzer.firstStage(rate, List.of(new HeuristicResult(BAUDED, strength, null),
            new HeuristicResult(FSK, fsk, null), new HeuristicResult(PSK, psk, null)));
    }

    @Test
    void selection()
    {
        assertEquals(Set.of("DMR"), select(4800, 0.4, 1, 0));
        assertEquals(Set.of("DMR"), select(4800, 1, 0.9, 0.8));
        assertEquals(Set.of("DMR"), select(1200, 1, 1, 0));
        assertEquals(Set.of("DMR"), select(0, 0, 0, 0));
        assertTrue(select(2400, 1, 1, 0).contains("NXDN48"));
        assertTrue(select(18000, 1, 0, 1).contains("TETRA"));
        Set<String> phases = select(6000, 1, 0, 1);
        assertEquals(Set.of("P25 Phase 1 C4FM", "P25 Phase 1 LSM", "P25 Phase 2"), phases);
        assertTrue(select(4800, 1, 1, 0).containsAll(phases));
        assertTrue(select(4800, 1, 1, 0).contains("DMR"));
    }

    private CandidateResult dmr(double score, int count, String code)
    {
        return new CandidateResult("DMR", CandidateGroup.PROTOCOL, score, count, 0, null, null,
            code == null ? Map.of() : Map.of("DCC", code));
    }

    @Test
    void lateConfirmationNeedsStableColorCodeAndNewEvidence()
    {
        CandidateResult first = dmr(0.96, 22, "DCC:1");
        assertTrue(SignalAnalyzer.confirmed(first, dmr(0.98, 29, "DCC:1")));
        assertFalse(SignalAnalyzer.confirmed(first, first));
        assertFalse(SignalAnalyzer.confirmed(first, dmr(0.98, 29, "DCC:2")));
        assertFalse(SignalAnalyzer.confirmed(first, dmr(0.98, 29, null)));
        assertFalse(SignalAnalyzer.confirmed(first, dmr(0.8, 29, "DCC:1")));
        assertFalse(SignalAnalyzer.confirmed(null, first));
    }

    private CandidateResult observation(String protocol, int count, Map<String,String> details)
    {
        return new CandidateResult(protocol, CandidateGroup.PROTOCOL, 0.98, count, 0, null, null, details);
    }

    @Test
    void confirmationChecksProtocolIdentifiers()
    {
        CandidateResult p25 = observation("P25 Phase 1 LSM", 25, Map.of("NAC", "123", "System", "1"));
        assertTrue(SignalAnalyzer.confirmed(p25, observation(p25.name(), 30, p25.detailValues())));
        assertFalse(SignalAnalyzer.confirmed(p25, observation(p25.name(), 30, Map.of("NAC", "123", "System", "2"))));
        assertFalse(SignalAnalyzer.confirmed(p25, observation("P25 Phase 2", 30, p25.detailValues())));
        CandidateResult tetra = observation("TETRA", 30, Map.of("MCC", "123", "MNC", "5"));
        assertTrue(SignalAnalyzer.confirmed(tetra, observation("TETRA", 32, tetra.detailValues())));
        assertFalse(SignalAnalyzer.confirmed(tetra, observation("TETRA", 32, Map.of("MCC", "123"))));
        CandidateResult nxdn = observation("NXDN96", 20, Map.of("RAN", "1"));
        assertTrue(SignalAnalyzer.confirmed(nxdn, observation("NXDN96", 24, nxdn.detailValues())));
        assertFalse(SignalAnalyzer.confirmed(nxdn, observation("NXDN96", 24, Map.of("RAN", "2"))));
    }

    @Test
    void previousProtocolOnlyAugmentsAnUncertainSelection()
    {
        Set<String> uncertain = select(0, 0, 0, 0);
        assertEquals(Set.of("DMR", "NXDN48"), SignalAnalyzer.prioritize(uncertain, "NXDN48"));
        assertEquals(uncertain, SignalAnalyzer.prioritize(uncertain, "Analog FM"));
        assertTrue(SignalAnalyzer.prioritize(uncertain, "P25 Phase 2").containsAll(select(6000, 1, 0, 1)));
        Set<String> tetra = select(18000, 1, 0, 1);
        assertEquals(tetra, SignalAnalyzer.prioritize(tetra, "NXDN48"));
    }

    @Test
    void unconfirmedSymbolsFallBackToExhaustiveAnalysis()
    {
        int rate = 48000;
        int length = 5 * rate;
        float[][] iq = SyntheticSignal.generate(SyntheticSignal.Type.C4FM, rate, 4800, 2200, 30, length, 17);
        SignalAnalyzer exhaustive = new SignalAnalyzer(rate, 40000);
        SignalAnalyzer staged = new SignalAnalyzer(rate, 40000, true);

        SignalAnalyzer recorded = new SignalAnalyzer(rate, 40000, true, SignalAnalyzer.SnapshotMode.FINAL_ONLY);
        List<AnalysisSnapshot> updates = new ArrayList<>();
        recorded.setSnapshotListener(updates::add);

        for(SignalAnalyzer analyzer: List.of(exhaustive, staged, recorded))
        {
            for(int i = 0; i < length; i += 2400)
            {
                analyzer.receive(new ComplexSamples(Arrays.copyOfRange(iq[0], i, i + 2400),
                    Arrays.copyOfRange(iq[1], i, i + 2400), i / 48));
            }
            analyzer.complete();
        }

        assertEquals(AnalysisState.COMPLETE, staged.getState(), staged.getSnapshot().message());
        assertTrue(staged.getSnapshot().occupiedBandwidth() > 0);
        assertTrue(SignalAnalyzer.firstStage(4800, staged.getSnapshot().heuristics()).contains("DMR"));
        assertEquals(exhaustive.getSnapshot(), staged.getSnapshot());
        assertEquals(List.of(staged.getSnapshot()), updates);
    }
}
