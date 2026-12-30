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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class SurveyChunkAnalysisTest
{
    /**
     * Test: a capture centered between channels, e.g. on touching TETRA and narrowband carriers, is analyzed again on
     * the 6.25 kHz raster channels within 12.5 kHz, nearest first, skipping the channel at the center
     */
    @Test
    void shiftsAreTheNearbyRasterChannelsNearestFirst()
    {
        //422.679921 MHz: channels 422.68125 (at the center), 422.675, 422.6875, 422.66875
        assertEquals(List.of(-4921L, 7579L, -11171L), SurveyChunkAnalysis.getShifts(422_679_921));
    }

    /**
     * Test: a capture on a channel is analyzed again on the channels either side
     */
    @Test
    void shiftsOfACaptureOnAChannel()
    {
        assertEquals(List.of(-6250L, 6250L, -12500L, 12500L), SurveyChunkAnalysis.getShifts(423_262_500));
        //5 kHz steps below 300 MHz
        assertEquals(List.of(-5000L, 5000L, -10000L, 10000L), SurveyChunkAnalysis.getShifts(155_000_000));
    }

    private float[] tones(double... frequencies)
    {
        float[] samples = new float[512];

        for(double frequency: frequencies)
        {
            for(int x = 0; x < samples.length / 2; x++)
            {
                double angle = 2 * Math.PI * frequency * x / 50000;
                samples[2 * x] += (float)Math.cos(angle);
                samples[2 * x + 1] += (float)Math.sin(angle);
            }
        }

        return samples;
    }

    @Test
    void dominantOffsetMovesFirstWithoutDroppingFallbacks()
    {
        List<Long> shifts = SurveyChunkAnalysis.getShifts(423_262_500);
        SurveyChunkAnalysis.prioritizeShift(shifts, List.of(tones(12000)), 50000);
        assertEquals(List.of(12500L, -6250L, 6250L, -12500L), shifts);
        shifts = SurveyChunkAnalysis.getShifts(422_679_921);
        SurveyChunkAnalysis.prioritizeShift(shifts, List.of(tones(-11000)), 50000);
        assertEquals(List.of(-11171L, -4921L, 7579L), shifts);
    }

    @Test
    void silentOrAdjacentCarriersKeepRasterOrder()
    {
        List<Long> shifts = SurveyChunkAnalysis.getShifts(423_262_500);
        List<Long> expected = List.copyOf(shifts);
        SurveyChunkAnalysis.prioritizeShift(shifts, List.of(tones()), 50000);
        assertEquals(expected, shifts);
        SurveyChunkAnalysis.prioritizeShift(shifts, List.of(tones(6250, 12500)), 50000);
        assertEquals(expected, shifts);
    }

    private Path recording(Path folder, int frames) throws Exception
    {
        Path path = folder.resolve("recording.wav");
        byte[] bytes = new byte[frames * 4];
        bytes[bytes.length - 2] = 1;
        AudioFormat format = new AudioFormat(50000, 16, 2, true, false);

        try(AudioInputStream audio = new AudioInputStream(new ByteArrayInputStream(bytes), format, frames))
        {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, path.toFile());
        }

        return path;
    }

    @Test
    void replayRequiresCompleteReadAndPreservesLastFrame(@TempDir Path folder) throws Exception
    {
        SurveyChunkAnalysis.ChunkSamples chunk = new SurveyChunkAnalysis.ChunkSamples(recording(folder, 4097));
        float[] partial;
        float[] first;

        try(var input = chunk.open())
        {
            partial = input.next();
        }

        try(var input = chunk.open())
        {
            first = input.next();
            assertNotSame(partial, first);
            assertArrayEquals(new float[]{0, 1.0f / Short.MAX_VALUE}, input.next());
            assertNull(input.next());
        }

        try(var input = chunk.open())
        {
            assertSame(first, input.next());
            assertArrayEquals(new float[]{0, 1.0f / Short.MAX_VALUE}, input.next());
            assertNull(input.next());
        }
    }

    @Test
    void largeRecordingsStreamAgain(@TempDir Path folder) throws Exception
    {
        SurveyChunkAnalysis.ChunkSamples chunk = new SurveyChunkAnalysis.ChunkSamples(recording(folder, 524289));
        float[] first;

        try(var input = chunk.open())
        {
            first = input.next();
            while(input.next() != null)
            {
                //Read through EOF.
            }
        }

        try(var input = chunk.open())
        {
            float[] replay = input.next();
            assertNotSame(first, replay);
            assertArrayEquals(first, replay);
        }
    }

    /**
     * Test: a captured signal beside a stronger one 12.5 kHz away is measured itself when its search is limited, not
     * its neighbor
     */
    @Test
    void searchLimitKeepsAStrongerNeighborOut(@TempDir Path folder) throws Exception
    {
        Path file = adjacentSignals(folder, 0.004, 0.012);
        long frequency = 852_962_500;
        assertEquals(frequency + 12_500, analyze(file, frequency, 0.0).channelFrequency(), "no limit: the neighbor");
        assertEquals(frequency, analyze(file, frequency, 6250.0).channelFrequency());
    }

    /**
     * Test: with nothing at the center, the retries on nearby channels don't find the neighbor outside the limit either
     */
    @Test
    void searchLimitAppliesToTheRetries(@TempDir Path folder) throws Exception
    {
        AnalysisSnapshot snapshot = analyze(adjacentSignals(folder, 0.0, 0.012), 852_962_500, 6250.0);
        assertTrue(snapshot.channelFrequency() <= 852_962_500 + 6250, "found " + snapshot.channelFrequency());
    }

    private static AnalysisSnapshot analyze(Path file, long frequency, double searchLimit) throws Exception
    {
        return SurveyChunkAnalysis.analyze(file, frequency, 0.0, searchLimit, 0, null, () -> false, null);
    }

    /**
     * Two seconds of noise with two 9 kHz wide signals: one at the center, and one 12.5 kHz above
     */
    private static Path adjacentSignals(Path folder, double centerAmplitude, double neighborAmplitude) throws Exception
    {
        Random random = new Random(1);
        int frames = 100_000;
        double[] i = new double[frames];
        double[] q = new double[frames];

        for(int x = 0; x < frames; x++)
        {
            i[x] = random.nextGaussian() * 0.004;
            q[x] = random.nextGaussian() * 0.004;
        }

        for(double tone = -4500.0; tone <= 4500.0; tone += 50.0)
        {
            double centerPhase = random.nextDouble() * 2.0 * Math.PI;
            double neighborPhase = random.nextDouble() * 2.0 * Math.PI;

            for(int x = 0; x < frames; x++)
            {
                double center = centerPhase + 2.0 * Math.PI * tone / 50000.0 * x;
                double neighbor = neighborPhase + 2.0 * Math.PI * (tone + 12500.0) / 50000.0 * x;
                i[x] += centerAmplitude * Math.cos(center) + neighborAmplitude * Math.cos(neighbor);
                q[x] += centerAmplitude * Math.sin(center) + neighborAmplitude * Math.sin(neighbor);
            }
        }

        byte[] bytes = new byte[frames * 4];

        for(int x = 0; x < frames; x++)
        {
            short left = (short)Math.clamp(Math.round(i[x] * Short.MAX_VALUE), -32767, 32767);
            short right = (short)Math.clamp(Math.round(q[x] * Short.MAX_VALUE), -32767, 32767);
            bytes[4 * x] = (byte)left;
            bytes[4 * x + 1] = (byte)(left >> 8);
            bytes[4 * x + 2] = (byte)right;
            bytes[4 * x + 3] = (byte)(right >> 8);
        }

        Path path = folder.resolve("adjacent.wav");
        AudioFormat format = new AudioFormat(50000, 16, 2, true, false);

        try(AudioInputStream audio = new AudioInputStream(new ByteArrayInputStream(bytes), format, frames))
        {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, path.toFile());
        }

        return path;
    }
}
