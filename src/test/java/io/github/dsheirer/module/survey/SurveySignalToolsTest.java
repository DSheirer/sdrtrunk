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

import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.tuner.Tuner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.sound.sampled.AudioFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Re-evaluation of a signal from a recording
 */
public class SurveySignalToolsTest
{
    private static final long CENTER = 460_000_000L;
    private static final float SAMPLE_RATE = 250_000;
    //Four seconds
    private static final int FRAMES = 1_000_000;
    private static final long CHANNEL = CENTER + 50_000;
    //Start time in the recording's file name
    private static final String RECORDING_TIME = "20231114_221320";

    @TempDir
    Path mFolder;

    /**
     * Test: the window starts a moment before the signal was first seen, or at the recording's start when the
     * recording's start isn't known or the signal was first seen before it
     */
    @Test
    void windowStartsBeforeTheSignalWasFirstSeen()
    {
        long start = 1_700_000_000_000L;
        assertEquals(10_000 - SurveySignalTools.REEVALUATION_LEAD_MILLIS,
            SurveySignalTools.getReevaluationSkip(start, start + 10_000));
        assertEquals(0, SurveySignalTools.getReevaluationSkip(start, start + 500));
        assertEquals(0, SurveySignalTools.getReevaluationSkip(0, start + 10_000));
        assertEquals(0, SurveySignalTools.getReevaluationSkip(start, start - 10_000));
        assertEquals(0, SurveySignalTools.getReevaluationSkip(start, 0));
    }

    /**
     * Test: a re-evaluation extracts the signal's channel from where it was first seen to the recording's end, in the
     * survey's baseband folder, analyzes it, and finds the signal.  A signal first seen past the recording's end, e.g.
     * in another recording of a folder survey, is re-evaluated from the recording's start.
     */
    @Test
    void reevaluatesTheSignalFromTheRecording() throws Exception
    {
        Path recording = writeRecording();
        long recordingStart = SurveyRecordings.getStartTime(recording);
        assertTrue(recordingStart > 0);
        SurveyManager manager = new SurveyManager(null, new Settings(), null);
        SurveySignalTools tools = new SurveySignalTools(null, path -> manager.createPlaybackTuner(path, null));
        Path surveyFolder = mFolder.resolve("survey");

        SurveyEntry entry = new SurveyEntry();
        entry.setId(3);
        entry.setFrequency(CHANNEL);
        entry.setFirstSeen(recordingStart + 2_000);

        SurveySignalTools.ReevaluationResult result = reevaluate(tools, recording, entry, surveyFolder);
        assertNull(result.error(), "Error: " + result.error());
        assertNotNull(result.file());
        assertTrue(Files.isRegularFile(result.file()));
        assertTrue(result.file().startsWith(surveyFolder.resolve(SurveyChannelCapture.FOLDER)));
        //From a second before it was first seen, to the end: 3 seconds of the 4
        assertEquals(recordingStart + 1_000, result.start());
        assertEquals(3_000, result.durationMillis(), 100);
        assertTrue(result.bytes() > 0);
        assertNotNull(result.snapshot());
        assertEquals(AnalysisState.COMPLETE, result.snapshot().state());
        assertTrue(SurveyFingerprint.hasSignal(result.snapshot()), "The tone is found");
        assertNull(tools.getReevaluationPhase(entry.getId()), "Done");

        //First seen past the recording's end
        entry.setFirstSeen(recordingStart + 60_000);
        SurveySignalTools.ReevaluationResult fromStart = reevaluate(tools, recording, entry, surveyFolder);
        assertNull(fromStart.error(), "Error: " + fromStart.error());
        assertEquals(recordingStart, fromStart.start());
        assertEquals(4_000, fromStart.durationMillis(), 100);
    }

    /**
     * Test: the tuner moving listeners, e.g. the survey display's signal analysis, are told before the survey moves a
     * tuner, and a listener's error doesn't keep the others from being told
     */
    @Test
    void tunerMovingListenersAreTold()
    {
        SurveySignalTools tools = new SurveySignalTools(null, path -> null);
        List<Tuner> told = new ArrayList<>();
        Consumer<Tuner> failing = tuner -> {
            throw new IllegalStateException("Test");
        };
        Consumer<Tuner> listener = told::add;
        tools.addTunerMovingListener(failing);
        tools.addTunerMovingListener(listener);

        tools.tunerMoving(null);
        assertEquals(1, told.size());

        tools.removeTunerMovingListener(listener);
        tools.tunerMoving(null);
        assertEquals(1, told.size(), "Removed");
    }

    private static SurveySignalTools.ReevaluationResult reevaluate(SurveySignalTools tools, Path recording,
                                                                   SurveyEntry entry, Path surveyFolder)
        throws Exception
    {
        CompletableFuture<SurveySignalTools.ReevaluationResult> done = new CompletableFuture<>();
        assertNull(tools.reevaluateRecording(recording, entry, surveyFolder, 30_000, done::complete));
        return done.get(60, TimeUnit.SECONDS);
    }

    /**
     * Recording with a strong tone 1 kHz above the channel
     */
    private Path writeRecording() throws Exception
    {
        Path file = mFolder.resolve("TUNER_" + CENTER + "_baseband_" + RECORDING_TIME + ".wav");
        WaveWriter writer = new WaveWriter(new AudioFormat(SAMPLE_RATE, 16, 2, true, false), file);
        float[] samples = new float[FRAMES * 2];
        double step = 2 * Math.PI * (CHANNEL - CENTER + 1_000) / SAMPLE_RATE;

        for(int x = 0; x < FRAMES; x++)
        {
            samples[2 * x] = (float)(0.5 * Math.cos(step * x));
            samples[2 * x + 1] = (float)(0.5 * Math.sin(step * x));
        }

        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();
        return file;
    }
}
