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

import io.github.dsheirer.module.survey.SurveySchedule.Kind;
import io.github.dsheirer.module.survey.SurveySchedule.Visit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Order and length of the visits of a survey of several windows
 */
public class SurveyScheduleTest
{
    @TempDir
    Path mFolder;

    private static SurveyEntry createEntry(int attempts, double dutyCycle)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setAnalyses(attempts);
        entry.setObservedMillis(10_000);
        entry.setActiveMillis(Math.round(dutyCycle * 10_000));

        if(attempts > 0)
        {
            entry.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        }

        return entry;
    }

    private static List<List<SurveyEntry>> createWindows(int count)
    {
        List<List<SurveyEntry>> windows = new ArrayList<>();

        for(int x = 0; x < count; x++)
        {
            windows.add(new ArrayList<>());
        }

        return windows;
    }

    private static SurveySchedule createDiscovered(List<List<SurveyEntry>> windows)
    {
        SurveySchedule schedule = new SurveySchedule(windows.size(), 30_000, 600_000);

        for(int x = 0; x < windows.size(); x++)
        {
            Visit visit = schedule.next(windows);
            assertEquals(x, visit.window());
            assertEquals(Kind.DISCOVERY, visit.kind());
            assertEquals(5_000, visit.maximumMillis());
            assertEquals(x, schedule.getCovered());
            schedule.visited(visit, true);
        }

        return schedule;
    }

    /**
     * Test: every window is discovered first, even when the first has signals to identify, and then the signals on the
     * air that weren't analyzed come before the signals tried already
     */
    @Test
    void discoversEverythingThenIdentifies()
    {
        List<List<SurveyEntry>> windows = createWindows(5);
        windows.get(1).add(createEntry(1, 1.0));
        windows.get(3).add(createEntry(0, 1.0));
        SurveySchedule schedule = createDiscovered(windows);
        Visit visit = schedule.next(windows);
        assertEquals(3, visit.window());
        assertEquals(Kind.IDENTIFICATION, visit.kind());
        assertEquals(10_000, visit.minimumMillis());
        assertEquals(30_000, visit.maximumMillis());
        schedule.visited(visit, true);
        windows.get(3).clear();
        visit = schedule.next(windows);
        assertEquals(1, visit.window());
        assertEquals(Kind.REFINEMENT, visit.kind());
        assertEquals(60_000, visit.maximumMillis());
    }

    /**
     * Test: a few signals not tried yet come before more signals that were all tried, which take a longer visit
     */
    @Test
    void shortVisitsComeBeforeLongVisits()
    {
        List<List<SurveyEntry>> windows = createWindows(3);
        windows.get(0).add(createEntry(1, 1.0));
        windows.get(0).add(createEntry(1, 1.0));
        windows.get(1).add(createEntry(0, 1.0));
        SurveySchedule schedule = createDiscovered(windows);
        assertEquals(1, schedule.next(windows).window());
    }

    /**
     * Test: a window whose signal stays off the air doesn't hold up the others, and no window is left out for long
     */
    @Test
    void absentSignalsDontStarveOtherWindows()
    {
        List<List<SurveyEntry>> windows = createWindows(8);
        windows.get(2).add(createEntry(0, 0.05));
        windows.get(5).add(createEntry(0, 0.05));
        SurveySchedule schedule = createDiscovered(windows);
        int[] visits = new int[windows.size()];
        int last = -1;

        for(int x = 0; x < 80; x++)
        {
            Visit visit = schedule.next(windows);
            assertNotEquals(last, visit.window(), "Another window each time");
            last = visit.window();
            visits[last]++;
            schedule.visited(visit, false);
        }

        for(int x = 0; x < visits.length; x++)
        {
            assertTrue(visits[x] >= 5 && visits[x] <= 20, "Window " + x + " visited " + visits[x] + " times");
        }
    }

    /**
     * Test: with signals to identify that keep one part of the range busy, the quiet windows still get their visits
     */
    @Test
    void busyWindowsDontStarveQuietWindows()
    {
        List<List<SurveyEntry>> windows = createWindows(6);

        for(int x = 0; x < 20; x++)
        {
            windows.get(0).add(createEntry(0, 1.0));
            windows.get(1).add(createEntry(0, 1.0));
        }

        SurveySchedule schedule = createDiscovered(windows);
        Set<Integer> visited = new HashSet<>();

        for(int x = 0; x < 6 * SurveySchedule.COVERAGE_INTERVAL; x++)
        {
            Visit visit = schedule.next(windows);
            visited.add(visit.window());
            schedule.visited(visit, true);
        }

        assertEquals(6, visited.size());
    }

    /**
     * Test: the configured times limit the visits
     */
    @Test
    void visitsKeepToTheConfiguredTimes()
    {
        List<List<SurveyEntry>> windows = createWindows(2);
        windows.get(0).add(createEntry(1, 1.0));
        SurveySchedule schedule = new SurveySchedule(2, 3_000, 4_000);
        assertEquals(3_000, schedule.next(windows).maximumMillis());
        schedule.visited(schedule.next(windows), false);
        schedule.visited(schedule.next(windows), false);
        Visit visit = schedule.next(windows);
        assertEquals(Kind.REFINEMENT, visit.kind());
        assertEquals(3_000, visit.minimumMillis());
        assertEquals(4_000, visit.maximumMillis());
    }

    /**
     * Test: the setting survives saving, and a configuration from before it has it on
     */
    @Test
    void configurationKeepsTheSetting()
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        assertTrue(SurveyConfiguration.fromJson("{}").isMultiPass());
        configuration.setMultiPass(false);
        assertFalse(SurveyConfiguration.fromJson(configuration.toJson()).isMultiPass());
    }

    /**
     * Test: a survey of three windows, each with a carrier that a decoder doesn't identify, covers them all in the time
     * of three short visits, although none of the signals is accounted for.  The captures are analyzed after the tuner
     * moved on, and count for the signal at its own frequency.  A signal at the edge of the range doesn't move the tuner
     * off its window.
     */
    @Test
    void coversEveryWindowAndAnalyzesAfterLeaving() throws Exception
    {
        int rate = 400_000;
        long low = 460_000_000L;
        long[] carriers = {low + 10_000, low + 100_000, low + 500_000, low + 900_000};
        Set<Long> centers = ConcurrentHashMap.newKeySet();
        Random random = new Random(1);
        float[] noise = new float[1 << 20];

        for(int x = 0; x < noise.length; x++)
        {
            noise[x] = (float)(random.nextGaussian() * 0.002);
        }

        RetuningTuner tuner = new RetuningTuner(rate, low, (center, position, samples) -> {
            centers.add(center);

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = noise[(int)((2 * position + x) % noise.length)];
            }

            for(long carrier: carriers)
            {
                double offset = (double)(carrier - center) / rate;

                if(Math.abs(offset) < 0.48)
                {
                    for(int x = 0; x < samples.length / 2; x++)
                    {
                        //FM with a tone, so that the signal is as wide as a channel
                        double time = (double)(position + x) / rate;
                        double angle = 2.0 * Math.PI * (offset * (position + x) % 1.0) +
                            2.0 * Math.sin(2.0 * Math.PI * 1000 * time);
                        samples[2 * x] += (float)(0.05 * Math.cos(angle));
                        samples[2 * x + 1] += (float)(0.05 * Math.sin(angle));
                    }
                }
            }
        });

        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setRanges(List.of(new SurveyConfiguration.FrequencyRange(low, low + 1_000_000)));
        configuration.setAutoGain(false);
        configuration.setDwellSeconds(3);
        configuration.setKeepUnknownBaseband(true);
        SurveyModel model = SurveyModel.create(mFolder.resolve("survey"), configuration);
        SurveyEngine engine = new SurveyEngine(tuner, model);
        CountDownLatch done = new CountDownLatch(1);
        engine.addCompletionListener(e -> done.countDown());

        try
        {
            tuner.start();
            engine.start();
            long deadline = System.currentTimeMillis() + 60_000;

            while(System.currentTimeMillis() < deadline && !isAnalyzed(model, carriers))
            {
                Thread.sleep(100);
            }

            for(long carrier: carriers)
            {
                Integer id = model.findEntry(carrier);
                assertTrue(id != null, "Found " + carrier);
                SurveyEntry entry = model.getEntry(id);
                assertTrue(entry.getFirstSeen() > 0);
                assertTrue(SurveyEngine.getAttempts(entry) > 0, "Analyzed " + carrier);
            }

            assertEquals(carriers.length, model.getEntries(low, low + 1_000_000).size());
        }
        finally
        {
            engine.stopAndWait(10_000);
            tuner.stop();
        }

        assertEquals(0, done.getCount());
        assertFalse(tuner.isReserved());
        assertFalse(tuner.getTunerController().isFrequencyHeld());
        Set<Long> planned = new HashSet<>();
        planned.add(low);

        for(SurveyEngine.Window window: SurveyEngine.plan(configuration.getRanges(),
            tuner.getTunerController().getUsableBandwidth(), 0, Long.MAX_VALUE))
        {
            planned.add(window.center());
        }

        assertTrue(planned.containsAll(centers), "Tuned to " + centers + ", planned " + planned);

        for(SurveyEntry entry: model.getEntries(low, low + 1_000_000))
        {
            assertNotEquals(SurveyEntry.Status.ANALYZING, entry.getStatus());

            for(SurveyRecording recording: entry.getRecordings())
            {
                assertTrue(mFolder.resolve("survey").resolve(recording.path()).toFile().exists());
            }
        }
    }

    private static boolean isAnalyzed(SurveyModel model, long[] frequencies)
    {
        for(long frequency: frequencies)
        {
            Integer id = model.findEntry(frequency);

            if(id == null || SurveyEngine.getAttempts(model.getEntry(id)) == 0)
            {
                return false;
            }
        }

        return true;
    }
}
