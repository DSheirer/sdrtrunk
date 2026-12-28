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

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Evidence of a signal's protocol from several analyses
 */
public class SurveyEvidenceTest
{
    private static final long FREQUENCY = 453_000_000;
    private static final long TIME = 1_700_000_000_000L;
    private static final long LENGTH = 10_000;

    private static CandidateResult result(String protocol, double score, int valid, int invalid, String... details)
    {
        return new CandidateResult(protocol, CandidateGroup.PROTOCOL, score, valid, invalid, null, null,
            details.length == 0 ? Map.of() : Map.of(details[0], details[1]));
    }

    private static AnalysisSnapshot snapshot(long frequency, CandidateResult... results)
    {
        return new AnalysisSnapshot(AnalysisState.COMPLETE, LENGTH, 0, 9_000, 10, List.of(results), List.of(), null,
            frequency);
    }

    /**
     * Applies an analysis as the survey does
     */
    private static void analyze(SurveyEntry entry, long time, long frequency, CandidateResult... results)
    {
        SurveyFingerprint.apply(entry, SurveyEvidence.accumulate(entry, snapshot(frequency, results), time, LENGTH),
            time);
    }

    private static SurveyEntry createEntry()
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setFrequency(FREQUENCY);
        return entry;
    }

    /**
     * Score of a protocol with a confidence count of 10, as the signal analyzer computes it
     */
    private static double score(int valid)
    {
        return 1.0 - Math.exp(-0.3 * valid);
    }

    /**
     * Test: analyses that each decode too little identify the signal together, with the score of one analysis of all
     * the messages, and the details of all of them
     */
    @Test
    void attemptsAddUp()
    {
        SurveyEntry entry = createEntry();
        analyze(entry, TIME, FREQUENCY, result("DMR", score(2), 2, 0, "DCC", "7"));
        assertEquals(SurveyFingerprint.UNKNOWN, entry.getProtocol());
        assertTrue(SurveyEvidence.isPromising(entry));
        analyze(entry, TIME + LENGTH, FREQUENCY, result("DMR", score(2), 2, 0, "Site", "3"));
        assertEquals("DMR", entry.getProtocol());
        assertEquals(SurveyEntry.Status.POSSIBLE, entry.getStatus());
        assertEquals(score(4), entry.getConfidence(), 1E-9);
        analyze(entry, TIME + 2 * LENGTH, FREQUENCY, result("DMR", score(2), 2, 0));
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals(score(6), entry.getConfidence(), 1E-9);
        assertEquals("7", entry.getDetails().get("DCC"));
        assertEquals("3", entry.getDetails().get("Site"));
    }

    /**
     * Test: messages that mostly fail their checks keep the score low, however many analyses find them
     */
    @Test
    void invalidMessagesKeepTheScoreLow()
    {
        SurveyEntry entry = createEntry();

        for(int x = 0; x < 6; x++)
        {
            analyze(entry, TIME + x * LENGTH, FREQUENCY, result("DMR", score(3) * 0.4, 3, 12));
        }

        assertEquals(SurveyFingerprint.UNKNOWN, entry.getProtocol());
        assertTrue(SurveyEvidence.getBest(entry).getScore() <= 0.4);
    }

    /**
     * Test: evidence of another system, another frequency or another protocol doesn't add up, nor do stray messages, or
     * the same samples twice
     */
    @Test
    void unrelatedEvidenceDoesNotAddUp()
    {
        SurveyEntry identity = createEntry();
        analyze(identity, TIME, FREQUENCY, result("P25 Phase 1 C4FM", 0.45, 2, 0, "NAC", "293"));
        analyze(identity, TIME + LENGTH, FREQUENCY, result("P25 Phase 1 C4FM", 0.45, 2, 0, "NAC", "5D2"));
        assertEquals(SurveyFingerprint.UNKNOWN, identity.getProtocol());
        assertEquals("5D2", SurveyEvidence.getBest(identity).getDetails().get("NAC"));

        SurveyEntry frequency = createEntry();
        analyze(frequency, TIME, FREQUENCY, result("DMR", 0.45, 2, 0));
        analyze(frequency, TIME + LENGTH, FREQUENCY + 6_250, result("DMR", 0.45, 2, 0));
        assertEquals(SurveyFingerprint.UNKNOWN, frequency.getProtocol());

        SurveyEntry protocol = createEntry();
        analyze(protocol, TIME, FREQUENCY, result("DMR", 0.45, 2, 0));
        analyze(protocol, TIME + LENGTH, FREQUENCY, result("NXDN96", 0.45, 2, 0));
        assertEquals(SurveyFingerprint.UNKNOWN, protocol.getProtocol());
        assertEquals(2, protocol.getEvidence().size());

        SurveyEntry stray = createEntry();

        for(int x = 0; x < 20; x++)
        {
            analyze(stray, TIME + x * LENGTH, FREQUENCY, result("LJ1200", 0.09, 1, 0));
        }

        assertEquals(SurveyFingerprint.UNKNOWN, stray.getProtocol());

        //Voice passes the weak checks of data on FM audio now and then
        for(String weak: List.of("LTR", "LTR-Net", "Passport", "MPT-1327", "Bell 202 Modem"))
        {
            SurveyEntry voice = createEntry();
            analyze(voice, TIME, FREQUENCY, result(weak, 0.4, 3, 0));
            analyze(voice, TIME + LENGTH, FREQUENCY, result(weak, 0.4, 3, 0));
            assertEquals(SurveyFingerprint.UNKNOWN, voice.getProtocol(), weak);
        }

        SurveyEntry same = createEntry();
        analyze(same, TIME, FREQUENCY, result("DMR", 0.45, 2, 0));
        analyze(same, TIME + LENGTH / 2, FREQUENCY, result("DMR", 0.45, 2, 0));
        assertEquals(SurveyFingerprint.UNKNOWN, same.getProtocol());
    }

    /**
     * Test: old evidence counts for less
     */
    @Test
    void evidenceAges()
    {
        SurveyEntry entry = createEntry();
        analyze(entry, TIME, FREQUENCY, result("DMR", 0.4, 2, 0));
        analyze(entry, TIME + LENGTH + SurveyEvidence.HALF_LIFE_MILLIS, FREQUENCY, result("DMR", 0.4, 2, 0));
        assertEquals(1.0 - 0.6 * Math.sqrt(0.6), entry.getConfidence(), 1E-9);

        SurveyEntry old = createEntry();
        analyze(old, TIME, FREQUENCY, result("DMR", 0.45, 2, 0));
        analyze(old, TIME + 20 * SurveyEvidence.HALF_LIFE_MILLIS, FREQUENCY, result("DMR", 0.45, 2, 0));
        assertEquals(SurveyFingerprint.UNKNOWN, old.getProtocol());
    }

    /**
     * Test: evidence doesn't change the analyses of a signal that is identified
     */
    @Test
    void identifiedSignalIsLeftAlone()
    {
        SurveyEntry entry = createEntry();
        analyze(entry, TIME, FREQUENCY, result("DMR", 0.95, 20, 0));
        AnalysisSnapshot snapshot = snapshot(FREQUENCY, result("NXDN96", 0.4, 2, 0));
        assertSame(snapshot, SurveyEvidence.accumulate(entry, snapshot, TIME + LENGTH, LENGTH));
    }

    /**
     * Test: a signal with evidence gets more analyses than one without, but not without end
     */
    @Test
    void promisingSignalGetsMoreAnalyses()
    {
        SurveyEntry entry = createEntry();
        entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        entry.setAnalyses(3);
        assertFalse(SurveyEngine.needsAnalysis(entry));
        SurveyEvidence.accumulate(entry, snapshot(FREQUENCY, result("DMR", 0.3, 2, 0)), TIME, LENGTH);
        assertTrue(SurveyEngine.needsAnalysis(entry));
        entry.setAnalyses(6);
        assertFalse(SurveyEngine.needsAnalysis(entry));
    }

    /**
     * Test: two rows of the same signal put their evidence together, except evidence from the same time
     */
    @Test
    void mergedRowsMergeTheirEvidence()
    {
        SurveyEntry first = createEntry();
        SurveyEntry second = createEntry();
        SurveyEvidence.accumulate(first, snapshot(FREQUENCY, result("DMR", 0.4, 2, 0)), TIME, LENGTH);
        SurveyEvidence.accumulate(second, snapshot(FREQUENCY, result("DMR", 0.4, 2, 0)), TIME + LENGTH, LENGTH);
        SurveyEvidence.merge(first, second);
        assertEquals(0.64, SurveyEvidence.getBest(first).getScore(), 1E-9);
        assertEquals(0.4, SurveyEvidence.getBest(second).getScore(), 1E-9);

        SurveyEntry same = createEntry();
        SurveyEvidence.accumulate(same, snapshot(FREQUENCY, result("DMR", 0.3, 2, 0)), TIME, LENGTH);
        SurveyEvidence.merge(second, same);
        SurveyEvidence.merge(same, second);
        assertEquals(1, same.getEvidence().size());
    }

    /**
     * Test: a quiet moment doesn't erase what an earlier analysis measured of an unidentified signal
     */
    @Test
    void quietMomentKeepsTheDescription()
    {
        SurveyEntry entry = createEntry();
        SurveyFingerprint.apply(entry, new AnalysisSnapshot(AnalysisState.COMPLETE, LENGTH, 0, 9_000, 20, List.of(),
            List.of(new HeuristicResult(HeuristicResult.Heuristic.FSK, 0.9, "4-level 4800")), null, FREQUENCY), TIME);
        Map<String,String> details = Map.copyOf(entry.getDetails());
        assertFalse(details.isEmpty());
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        analyze(entry, TIME + LENGTH, FREQUENCY);
        assertEquals(details, entry.getDetails());
        assertEquals(SurveyEntry.Status.UNIDENTIFIED, entry.getStatus());
        assertEquals(2, entry.getAnalyses());
    }

    /**
     * Test: a wideband signal or a carrier stays unidentified when another analysis starts and doesn't change it
     */
    @Test
    void descriptionIsNotAnIdentification()
    {
        for(String description: List.of(SurveyFingerprint.WIDEBAND, SurveyFingerprint.CARRIER))
        {
            SurveyEntry entry = createEntry();
            entry.setProtocol(description);
            entry.setConfidence(1.0);
            entry.setStatus(SurveyEntry.Status.ANALYZING);
            SurveyFingerprint.restoreStatus(entry);
            assertEquals(SurveyEntry.Status.UNIDENTIFIED, entry.getStatus());
            SurveyEvidence.accumulate(entry, snapshot(FREQUENCY, result("DMR", 0.4, 2, 0)), TIME, LENGTH);
            assertTrue(SurveyEvidence.isPromising(entry));
        }
    }

    /**
     * Test: the evidence is saved with the survey
     */
    @Test
    void evidenceIsSaved(@TempDir Path folder) throws Exception
    {
        SurveyModel model = SurveyModel.create(folder.resolve("survey"), new SurveyConfiguration());
        int id = model.addSignal(FREQUENCY, 12_500, TIME, entry -> SurveyEvidence.accumulate(entry,
            snapshot(FREQUENCY, result("DMR", 0.4, 2, 1, "DCC", "7")), TIME, LENGTH)).id();
        model.save();
        SurveyEvidence evidence = SurveyEvidence.getBest(SurveyModel.open(folder.resolve("survey")).getEntry(id));
        assertEquals(0.4, evidence.getScore(), 1E-9);
        assertEquals("7", evidence.getDetails().get("DCC"));
        assertEquals(TIME + LENGTH, evidence.getEnd());
        assertEquals("DMR 40% from 1 analysis", evidence.toString());
    }
}
