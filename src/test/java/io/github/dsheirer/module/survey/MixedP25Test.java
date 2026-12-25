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

package io.github.dsheirer.module.survey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.MixedP25;
import io.github.dsheirer.module.analyze.ProtocolDetails;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

class MixedP25Test
{
    private static final long FREQUENCY = 851_825_000L;
    private static final String LSM = "P25 Phase 1 LSM";
    private static final String NAC = "945/x3B1";
    private static final CandidateResult ONE = result(LSM, 1, NAC, "Voice");
    private static final CandidateResult TWO = result("P25 Phase 2", 0.95, NAC, "Traffic");

    private static CandidateResult result(String name, double score, String nac, String type)
    {
        return new CandidateResult(name, CandidateGroup.PROTOCOL, score, 30, 0, null, null,
            Map.of("NAC", nac, ProtocolDetails.CHANNEL_TYPE, type));
    }

    private static AnalysisSnapshot snapshot(CandidateResult... results)
    {
        return new AnalysisSnapshot(AnalysisState.COMPLETE, 10000, 0, 9000, 15, List.of(results),
            List.of(), null, FREQUENCY);
    }

    @Test
    void combinesConfirmedPhasesOnly()
    {
        CandidateResult mixed = snapshot(ONE, TWO).getBestProtocol();
        assertEquals(MixedP25.NAME, mixed.name());
        assertEquals(0.95, mixed.score());
        assertEquals(60, mixed.validMessages());
        assertEquals(NAC, mixed.detailValues().get("NAC"));
        assertTrue(CandidateFactory.createDecodeConfiguration(mixed.name()) instanceof DecodeConfigP25Phase2);
        assertEquals(ONE, snapshot(ONE, result("P25 Phase 1 C4FM", 1, NAC, "Voice")).getBestProtocol());
        assertEquals(ONE, snapshot(ONE, result(TWO.name(), 0.7, NAC, "Traffic")).getBestProtocol());
        assertEquals(ONE, snapshot(ONE, result(TWO.name(), 1, "1/x001", "Traffic")).getBestProtocol());
        assertEquals(LSM, snapshot(result(LSM, 1, NAC, "Control"), TWO).getBestProtocol().name());
    }

    @Test
    void surveyCombinesEitherOrderAndStops()
    {
        for(boolean first: new boolean[]{true, false})
        {
            SurveyEntry entry = new SurveyEntry();
            SurveyFingerprint.apply(entry, snapshot(first ? ONE : TWO), 1);
            assertTrue(SurveyEngine.needsAnalysis(entry));
            SurveyFingerprint.apply(entry, snapshot(first ? TWO : ONE), 2);
            assertEquals(MixedP25.NAME, entry.getProtocol());
            assertFalse(SurveyEngine.needsAnalysis(entry));
            assertEquals("Traffic", entry.getChannelType());
            assertEquals(12500, entry.getBandwidth());
            assertTrue(SurveySummary.isTrunkedProtocol(entry.getProtocol()));
            SurveyFingerprint.apply(entry, snapshot(ONE), 3);
            assertEquals(MixedP25.NAME, entry.getProtocol());
            SurveyFingerprint.reapply(entry, snapshot(TWO), 4);
            assertEquals(TWO.name(), entry.getProtocol());
        }
    }

    @Test
    void surveyLimitsFollowupAndKeepsUnrelatedChannelsSeparate()
    {
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(ONE), 1);
        entry.setFrequency(FREQUENCY + 12500);
        SurveyFingerprint.apply(entry, snapshot(TWO), 2);
        assertEquals(TWO.name(), entry.getProtocol());
        SurveyFingerprint.apply(entry, snapshot(TWO), 3);
        assertFalse(SurveyEngine.needsAnalysis(entry));
        SurveyEntry control = new SurveyEntry();
        SurveyFingerprint.apply(control, snapshot(result(LSM, 1, NAC, "Control")), 1);
        assertFalse(SurveyEngine.needsAnalysis(control));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "SDRTRUNK_ROCKWALL_WAV", matches = ".+")
    void rockwallRecording() throws Exception
    {
        AnalysisSnapshot snapshot = SurveyChunkAnalysis.analyze(Path.of(System.getenv("SDRTRUNK_ROCKWALL_WAV")),
            FREQUENCY, 0, null, () -> false);
        assertEquals(MixedP25.NAME, snapshot.getBestProtocol().name());
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot, 1);
        assertEquals(MixedP25.NAME, entry.getProtocol());
        assertEquals(NAC, entry.getDetails().get("NAC"));
        assertEquals("1/x01", entry.getDetails().get("Site"));
        assertEquals("954/x3BA", entry.getDetails().get("System"));
    }
}
