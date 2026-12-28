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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

public class SurveyEngineCaptureTest
{
    private static SurveyEntry entry(int id, long frequency, int analyses, int missed, long firstSeen)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(id);
        entry.setFrequency(frequency);
        entry.setAnalyses(analyses);
        entry.setMissedAnalyses(missed);
        entry.setFirstSeen(firstSeen);
        return entry;
    }

    @Test
    void onlyRecentEvidenceOnTheSameSignalIsEligible()
    {
        SurveyEntry signal = entry(1, 451_000_000, 1, 0, 1000);
        signal.setLastAnalyzed(2000);
        signal.setProtocol("NXDN96");
        signal.setConfidence(0.7);
        signal.setBandwidth(12500);
        assertEquals("NXDN96", SurveyEngine.previousProtocol(signal, signal.getFrequency(), 3000));
        assertNull(SurveyEngine.previousProtocol(signal, signal.getFrequency(), 2000));
        assertNull(SurveyEngine.previousProtocol(signal, signal.getFrequency(), 123000));
        assertNull(SurveyEngine.previousProtocol(signal, signal.getFrequency() + 6250, 3000));
        signal.setBandwidth(50000);
        assertNull(SurveyEngine.previousProtocol(signal, signal.getFrequency(), 3000));
        signal.setBandwidth(12500);
        signal.setMissedAnalyses(1);
        assertNull(SurveyEngine.previousProtocol(signal, signal.getFrequency(), 3000));
    }

    @Test
    void queuedChunksRemainBoundedAndCancelledWorkReleasesCapacity() throws Exception
    {
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try(SurveyAnalysisPool pool = new SurveyAnalysisPool(1, 2, Executors.defaultThreadFactory()))
        {
            try
            {
                pool.submit(() -> {
                    running.countDown();
                    return release.await(5, TimeUnit.SECONDS);
                });
                assertTrue(running.await(5, TimeUnit.SECONDS));
                var cancelled = pool.submit(() -> 1);
                var pending = pool.submit(() -> 2);
                assertEquals(0, pool.getQueue().remainingCapacity());
                assertTrue(cancelled.cancel(true));
                pool.purge();
                assertEquals(1, pool.getQueue().remainingCapacity());
                release.countDown();
                assertEquals(2, pending.get(5, TimeUnit.SECONDS));
            }
            finally
            {
                release.countDown();
            }
        }
    }

    @Test
    void backgroundWorkersRespondGraduallyToLoadAndWaitForDemand()
    {
        assertEquals(7, SurveyAnalysisPool.target(8, 8, 2, 0.3, 500, false));
        assertEquals(4, SurveyAnalysisPool.target(4, 8, 8, 0.3, 500, false));
        assertEquals(5, SurveyAnalysisPool.target(4, 8, 8, 0.3, 1500, false));
        assertEquals(8, SurveyAnalysisPool.target(8, 8, 8, 0.3, 0, false));
        assertEquals(3, SurveyAnalysisPool.target(4, 8, 8, 0.3, 1500, true));
        assertEquals(5, SurveyAnalysisPool.target(6, 8, 0, 0.95, 500, false));
        assertEquals(4, SurveyAnalysisPool.target(5, 8, 0, 0.3, 500, true));
        assertEquals(4, SurveyAnalysisPool.target(4, 8, 0, 0.3, 50, false));
        assertEquals(5, SurveyAnalysisPool.target(4, 8, 0, 0.3, 500, false));
        assertEquals(1, SurveyAnalysisPool.target(1, 8, 8, 1, 500, true));
        assertEquals(8, SurveyAnalysisPool.target(8, 8, 0, 0.3, 500, false));
    }

    /**
     * Test: waiting signals get captures by how often they were tried, the untried first, then by how long they've
     * waited, whatever their frequency
     */
    @Test
    void untriedSignalsAreCapturedFirst()
    {
        List<SurveyEntry> waiting = new ArrayList<>(List.of(
            entry(1, 419_000_000, 2, 0, 1000),
            entry(2, 420_000_000, 0, 1, 1000),
            entry(3, 424_999_000, 0, 0, 3000),
            entry(4, 423_487_500, 0, 0, 2000),
            entry(5, 417_000_000, 1, 2, 500)));

        waiting.sort(SurveyEngine.CAPTURE_ORDER);

        assertEquals(List.of(4, 3, 2, 1, 5), waiting.stream().map(SurveyEntry::getId).collect(Collectors.toList()));
    }

    /**
     * Test: the live capture limit defaults to 32 and is kept within its range
     */
    @Test
    void captureLimitIsConfigurable()
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        assertEquals(32, configuration.getMaxConcurrentCaptures());

        configuration.setMaxConcurrentCaptures(64);
        assertEquals(64, configuration.copy().getMaxConcurrentCaptures());

        configuration.setMaxConcurrentCaptures(0);
        assertEquals(1, configuration.getMaxConcurrentCaptures());

        configuration.setMaxConcurrentCaptures(100_000);
        assertEquals(SurveyConfiguration.MAXIMUM_CONCURRENT_CAPTURES, configuration.getMaxConcurrentCaptures());
    }

    /**
     * Test: an identified TETRA carrier occupies its nominal width, and a narrowband signal between two of them is
     * searched only within the gap
     */
    @Test
    void residualSearchStaysBetweenKnownSignals()
    {
        SurveyEntry tetra = new SurveyEntry();
        tetra.setFrequency(423_287_500);
        tetra.setBandwidth(SurveyFingerprint.getNominalBandwidth("TETRA"));
        tetra.setStatus(SurveyEntry.Status.IDENTIFIED);
        tetra.setProtocol("TETRA");
        long[] range = SurveyEngine.getKnownRange(tetra);
        assertEquals(423_278_500, range[0]);
        assertEquals(423_296_500, range[1]);

        //Shown as wide as its 25 kHz channel, it still occupies its nominal width, leaving the gap between carriers
        tetra.setBandwidth(SurveyFingerprint.getChannelBandwidth("TETRA"));
        assertEquals(25_000.0, tetra.getBandwidth());
        assertEquals(423_278_500, SurveyEngine.getKnownRange(tetra)[0]);
        assertEquals(423_296_500, SurveyEngine.getKnownRange(tetra)[1]);

        tetra.setStatus(SurveyEntry.Status.DETECTED);
        assertEquals(null, SurveyEngine.getKnownRange(tetra), "Not identified");

        List<long[]> known = List.of(range, new long[]{423_303_500, 423_321_500});
        assertEquals(7000, SurveyEngine.getResidualSearchBandwidth(423_300_000, known));
        assertEquals(5000, SurveyEngine.getResidualSearchBandwidth(423_297_500, known), "At least the minimum");
        assertEquals(0, SurveyEngine.getResidualSearchBandwidth(423_400_000, known), "Far from the known signals");
    }

    /**
     * Test: an unanalyzed signal beside an identified TETRA carrier, widened by the detection that spans both, merges
     * into the carrier unless it's kept to the gap it was found in
     */
    @Test
    void residualDoesNotMergeIntoItsNeighbor()
    {
        SurveyEntry tetra = new SurveyEntry();
        tetra.setId(1);
        tetra.setFrequency(423_287_500);
        tetra.setBandwidth(18_000);
        tetra.setStatus(SurveyEntry.Status.IDENTIFIED);
        tetra.setProtocol("TETRA");

        SurveyEntry residual = new SurveyEntry();
        residual.setId(2);
        residual.setFrequency(423_299_900);
        residual.setBandwidth(47_600);
        residual.setStatus(SurveyEntry.Status.DETECTED);
        assertEquals(true, SurveyModel.isSameSignal(tetra, residual), "An unanalyzed sighting within tolerance");

        residual.setSearchBandwidth(7000);
        assertEquals(false, SurveyModel.isSameSignal(tetra, residual));
        assertEquals(false, SurveyModel.isSameSignal(residual, tetra));

        //The same with the carrier shown as wide as its channel
        tetra.setBandwidth(SurveyFingerprint.getChannelBandwidth("TETRA"));
        assertEquals(false, SurveyModel.isSameSignal(tetra, residual));
        assertEquals(false, SurveyModel.isSameSignal(residual, tetra));
    }
}
