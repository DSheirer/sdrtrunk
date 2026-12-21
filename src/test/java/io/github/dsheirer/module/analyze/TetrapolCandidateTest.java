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

import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class TetrapolCandidateTest
{
    private static final int FRAMES = 100; //2 seconds

    @Test
    void identifiesFrameSynchronization()
    {
        for(int sampleRate: new int[]{25000, 50000})
        {
            CandidateResult result = receive(frames(TetrapolCandidate.FRAME_LENGTH, true), sampleRate, false, 0.05);
            assertTrue(result.validMessages() >= 8, sampleRate + " " + result);
            assertTrue(result.score() >= 0.95, result.toString());
            assertEquals(TetrapolCandidate.NAME, result.name());
        }
    }

    @Test
    void identifiesInvertedSignal()
    {
        CandidateResult result = receive(frames(TetrapolCandidate.FRAME_LENGTH, true), 50000, true, 0.05);
        assertTrue(result.validMessages() >= 8, result.toString());
    }

    @Test
    void toleratesNoise()
    {
        //About 8 dB carrier to noise in the 50 kHz input, as in a weak recording
        CandidateResult result = receive(frames(TetrapolCandidate.FRAME_LENGTH, true), 50000, false, 0.9);
        assertTrue(result.validMessages() >= 4, result.toString());
    }

    @Test
    void rejectsGmskWithoutFrameSynchronization()
    {
        assertEquals(0, receive(frames(TetrapolCandidate.FRAME_LENGTH, false), 50000, false, 0.05).validMessages());
        //The sequence at another frame length
        assertEquals(0, receive(frames(150, true), 50000, false, 0.05).validMessages());
    }

    @Test
    void rejectsNoise()
    {
        assertEquals(0, receive(new boolean[FRAMES * TetrapolCandidate.FRAME_LENGTH], 50000, false, 100)
            .validMessages());
    }

    @Test
    void trackerRequiresARunOfSequences()
    {
        TetrapolCandidate.SyncTracker tracker = new TetrapolCandidate.SyncTracker();
        boolean[] bits = frames(TetrapolCandidate.FRAME_LENGTH, true);
        int matches = 0;

        for(int x = 0; x < bits.length; x++)
        {
            if(tracker.receive(bits[x]))
            {
                matches++;
                //The run ends with the latest frame's sequence: header bits 1 to 7
                assertEquals(7, x % TetrapolCandidate.FRAME_LENGTH);
            }
        }

        assertEquals(FRAMES - TetrapolCandidate.RUN_FRAMES + 1, matches);
    }

    /**
     * The TETRAPOL decoder that runs alongside the detector reports the channel type and scrambling code of the
     * recording of a traffic channel
     */
    @Test
    void reportsTrafficChannelDetails() throws Exception
    {
        java.io.File recording = new java.io.File("D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav");
        org.junit.jupiter.api.Assumptions.assumeTrue(recording.exists());
        TetrapolCandidate candidate = new TetrapolCandidate();

        try(io.github.dsheirer.source.wave.ComplexWaveSource source =
                new io.github.dsheirer.source.wave.ComplexWaveSource(recording, false))
        {
            source.setListener(buffer -> {
                java.util.Iterator<ComplexSamples> it = buffer.iterator();

                while(it.hasNext())
                {
                    candidate.receive(it.next());
                }
            });
            source.start();
            candidate.start(source.getSampleRate());

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(java.io.IOException ioe)
        {
            //End of recording
        }

        CandidateResult result = candidate.getResult();
        candidate.stop();
        assertEquals(TetrapolCandidate.TRAFFIC, result.detailValues().get(ProtocolDetails.CHANNEL_TYPE), result.toString());
        assertEquals("104", result.detailValues().get(TetrapolCandidate.SCRAMBLING_CODE), result.toString());
    }

    /**
     * Frames of scrambled (random) bits with the frame synchronization sequence in header bits 1 to 7
     */
    private static boolean[] frames(int frameLength, boolean sync)
    {
        Random random = new Random(3);
        boolean[] bits = new boolean[FRAMES * frameLength];

        for(int x = 0; x < bits.length; x++)
        {
            int position = x % frameLength;
            bits[x] = sync && position >= 1 && position <= 7 ? TetrapolCandidate.FRAME_SYNC[position - 1] :
                random.nextBoolean();
        }

        return bits;
    }

    /**
     * GMSK, BT=0.25 and h=0.5 (2 kHz deviation), with a 300 Hz carrier offset, fractional symbol timing, additive noise
     * and misaligned buffer boundaries
     * @param noise standard deviation of each of I and Q, with a carrier amplitude of 1
     */
    private static CandidateResult receive(boolean[] bits, int sampleRate, boolean inverted, double noise)
    {
        TetrapolCandidate candidate = new TetrapolCandidate();
        candidate.start(sampleRate);
        double baud = TetrapolCandidate.BIT_RATE;
        float[] i = new float[(int)(bits.length * sampleRate / baud)];
        float[] q = new float[i.length];
        Random random = new Random(17);
        double sigma = Math.sqrt(Math.log(2)) * sampleRate / (2 * Math.PI * 0.25 * baud);
        int span = (int)Math.ceil(3 * sigma);
        double carrier = 0;
        double amplitude = noise >= 100 ? 0 : 1;

        for(int x = 0; x < i.length; x++)
        {
            double frequency = 0;
            double weight = 0;

            for(int k = -span; k <= span; k++)
            {
                double g = Math.exp(-0.5 * k * k / (sigma * sigma));
                int bit = Math.clamp((int)((x + k + 0.37) * baud / sampleRate), 0, bits.length - 1);
                frequency += g * (bits[bit] != inverted ? 2000 : -2000);
                weight += g;
            }

            carrier += 2 * Math.PI * (300 + frequency / weight) / sampleRate;
            double scale = Math.min(noise, 1);
            i[x] = (float)(amplitude * Math.cos(carrier) + scale * random.nextGaussian());
            q[x] = (float)(amplitude * Math.sin(carrier) + scale * random.nextGaussian());
        }

        for(int start = 0; start < i.length; start += 137)
        {
            int end = Math.min(start + 137, i.length);
            candidate.receive(new ComplexSamples(Arrays.copyOfRange(i, start, end), Arrays.copyOfRange(q, start, end),
                0));
        }

        assertTrue(candidate.isRunning(), candidate.getResult().toString());
        return candidate.getResult();
    }
}
