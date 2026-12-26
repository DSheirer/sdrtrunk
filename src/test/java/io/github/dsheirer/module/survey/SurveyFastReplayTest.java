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

import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import io.github.dsheirer.util.Dispatcher;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.sound.sampled.AudioFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the replay of a recording once as fast as possible, paced by the survey replay pacer.
 */
public class SurveyFastReplayTest
{
    private static final float SAMPLE_RATE = 50000;
    private static final int FRAMES = 200_000;
    private static final long START = 1_700_000_000_000L;

    @TempDir
    Path mFolder;

    /**
     * Writes a recording of the frames, with each frame's I value counting up so that order and gaps show
     */
    private Path writeRecording() throws Exception
    {
        Path file = mFolder.resolve("TUNER_100000000_baseband_20231114_221320.wav");
        WaveWriter writer = new WaveWriter(new AudioFormat(SAMPLE_RATE, 16, 2, true, false), file);
        float[] samples = new float[FRAMES * 2];

        for(int x = 0; x < FRAMES; x++)
        {
            //Half a step up, so that the conversion's truncation gives the value back
            samples[2 * x] = (x % 30000 + 0.5f) / Short.MAX_VALUE;
        }

        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();
        return file;
    }

    /**
     * Test: the replay sends every frame once, in order, with the recording's time on each buffer, only as far as the
     * gate permits, and tells the end listener at the end.
     */
    @Test
    void replaysEveryFramePacedByTheGate() throws Exception
    {
        Path file = writeRecording();
        ComplexWaveSource source = new ComplexWaveSource(file.toFile(), true);
        SurveyReplayPacer pacer = new SurveyReplayPacer();
        CountDownLatch ended = new CountDownLatch(1);
        AtomicLong frames = new AtomicLong();
        AtomicBoolean ordered = new AtomicBoolean(true);
        AtomicBoolean timed = new AtomicBoolean(true);
        AtomicBoolean lossless = new AtomicBoolean(true);
        List<Long> sentAtBuffers = new CopyOnWriteArrayList<>();

        source.setListener(buffer -> {
            long expectedTime = START + Math.round(frames.get() * 1000.0 / SAMPLE_RATE);

            if(buffer.getTimestamp() != expectedTime)
            {
                timed.set(false);
            }

            if(!Dispatcher.isLosslessThread())
            {
                lossless.set(false);
            }

            buffer.iterator().forEachRemaining(samples -> {
                for(float i: samples.i())
                {
                    long expected = frames.getAndIncrement() % 30000;

                    if(Math.round(i * Short.MAX_VALUE) != expected)
                    {
                        ordered.set(false);
                    }
                }
            });
            sentAtBuffers.add(frames.get());
        });
        source.setFastPlayOnce(ended::countDown, pacer, START);
        source.open();
        source.start();

        //Nothing is read until the gate permits it
        Thread.sleep(100);
        assertEquals(0, frames.get());

        assertTrue(pacer.advance(25000, 5000));
        assertEquals(25000, frames.get());
        assertEquals(25000, pacer.getFramesSent());

        assertTrue(pacer.advance(10000, 5000));
        assertEquals(35000, frames.get());

        //The rest, in steps, until the recording ends
        while(ended.getCount() > 0 && frames.get() < FRAMES)
        {
            pacer.advance(25000, 5000);
        }

        assertTrue(ended.await(5, TimeUnit.SECONDS), "The end listener wasn't told");
        source.stop();

        assertEquals(FRAMES, frames.get());
        assertTrue(ordered.get(), "Frames were out of order or missing");
        assertTrue(timed.get(), "Buffers didn't carry the recording's time");
        assertTrue(lossless.get(), "The replay thread isn't a lossless producer");
    }

    /**
     * Test: an open gate lets the replay run to the end without waiting.
     */
    @Test
    void openGateReplaysToTheEnd() throws Exception
    {
        Path file = writeRecording();
        ComplexWaveSource source = new ComplexWaveSource(file.toFile(), true);
        SurveyReplayPacer pacer = new SurveyReplayPacer();
        CountDownLatch ended = new CountDownLatch(1);
        AtomicLong frames = new AtomicLong();
        source.setListener(buffer -> frames.addAndGet(buffer.sampleCount()));
        source.setFastPlayOnce(ended::countDown, pacer, 0);
        source.open();
        source.start();
        pacer.open();

        assertTrue(ended.await(5, TimeUnit.SECONDS), "The end listener wasn't told");
        source.stop();
        assertEquals(FRAMES, frames.get());
    }

    /**
     * Test: stopping the replay while it waits at the gate ends its thread without telling the end listener.
     */
    @Test
    void stopWhileWaitingDoesNotEnd() throws Exception
    {
        Path file = writeRecording();
        ComplexWaveSource source = new ComplexWaveSource(file.toFile(), true);
        SurveyReplayPacer pacer = new SurveyReplayPacer();
        CountDownLatch ended = new CountDownLatch(1);
        source.setListener(buffer -> {});
        source.setFastPlayOnce(ended::countDown, pacer, 0);
        source.open();
        source.start();
        assertTrue(pacer.advance(10000, 5000));
        source.stop();

        assertEquals(1, ended.getCount(), "A stop isn't the end of the recording");
        assertTrue(Files.exists(file));
    }
}
