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
package io.github.dsheirer.dsp.afsk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Tests the soft decision AFSK 1200 decoder against synthetic FFSK audio: 1200 Hz mark, 1800 Hz space, phase
 * continuous, at 8 kHz.
 */
public class AFSK1200SoftDecoderTest
{
    private static final boolean[] SYNC = {true, false, true, false, true, true, false, false, false, true, false, false,
        true, true, false, true, false, true, true, true};

    /**
     * Random bits with the sync pattern every 128 bits.
     */
    private static boolean[] bits(int count)
    {
        Random random = new Random(1200);
        boolean[] bits = new boolean[count];

        for(int x = 0; x < count; x++)
        {
            bits[x] = (x % 128) < SYNC.length ? SYNC[x % 128] : random.nextBoolean();
        }

        return bits;
    }

    /**
     * FFSK modulates the bits as 8 kHz audio, with the continuous phase of the tones evaluated at each sample time, so
     * that the bit boundaries fall between the samples as they do in a received signal.
     * @param ppm symbol rate error in parts per million
     */
    private static float[] modulate(boolean[] bits, double ppm)
    {
        return modulate(bits, ppm, 0, 0);
    }

    /**
     * FFSK modulates the bits as 8 kHz audio, with a step in the tone phase (a carrier phase jump) from a bit on.
     * @param ppm symbol rate error in parts per million
     * @param jumpBit first bit after the phase jump
     * @param jump phase step in radians
     */
    private static float[] modulate(boolean[] bits, double ppm, int jumpBit, double jump)
    {
        double baud = 1200.0 * (1.0 + ppm / 1e6);
        int count = (int)(bits.length * 8000.0 / baud);
        float[] audio = new float[count];
        double bitStartPhase = 0;
        int bitStart = 0;

        for(int n = 0; n < count; n++)
        {
            double bitPosition = n * baud / 8000.0;
            int bit = (int)bitPosition;

            while(bitStart < bit)
            {
                bitStartPhase += 2.0 * Math.PI * (bits[bitStart] ? 1200.0 : 1800.0) / baud;
                bitStart++;
            }

            double tone = bits[bit] ? 1200.0 : 1800.0;
            double step = bit >= jumpBit ? jump : 0.0;
            audio[n] = (float)(0.5 * Math.sin(bitStartPhase + step + 2.0 * Math.PI * tone * (bitPosition - bit) / baud));
        }

        return audio;
    }

    private record Decoded(List<Boolean> bits, List<Float> softs) {}

    private static Decoded decode(float[] audio, boolean inverted)
    {
        Decoded decoded = new Decoded(new ArrayList<>(), new ArrayList<>());
        AFSK1200SoftDecoder decoder = new AFSK1200SoftDecoder(inverted);
        boolean[] pattern = new boolean[SYNC.length];

        for(int x = 0; x < SYNC.length; x++)
        {
            pattern[x] = SYNC[x] ^ inverted;
        }

        decoder.addSyncPattern(pattern);
        decoder.setListener((bit, soft) -> {
            decoded.bits().add(bit);
            decoded.softs().add(soft);
        });

        //Deliver in chunks, as the FM demodulator does
        for(int offset = 0; offset < audio.length; offset += 400)
        {
            float[] chunk = new float[Math.min(400, audio.length - offset)];
            System.arraycopy(audio, offset, chunk, 0, chunk.length);
            decoder.receive(chunk);
        }

        return decoded;
    }

    /**
     * Asserts that the decoded bits contain the transmitted bits, after the acquisition and filter delay, without bit
     * errors or slips.
     */
    private static void assertDecoded(boolean[] sent, Decoded decoded, boolean inverted)
    {
        assertDecoded(sent, decoded, inverted, -1, -1);
    }

    /**
     * Asserts the decoded bits, except the bits from skipStart (inclusive) to skipEnd (exclusive).
     */
    private static void assertDecoded(boolean[] sent, Decoded decoded, boolean inverted, int skipStart, int skipEnd)
    {
        int compareStart = 256;
        int compareEnd = sent.length - 64;
        int alignment = -1;

        for(int offset = 0; offset < 64 && alignment < 0; offset++)
        {
            boolean match = true;

            for(int x = compareStart; x < compareStart + 128 && match; x++)
            {
                match = (decoded.bits().get(x + offset) ^ inverted) == sent[x];
            }

            if(match)
            {
                alignment = offset;
            }
        }

        assertTrue(alignment >= 0, "Decoded bits align with the sent bits");

        for(int x = compareStart; x < compareEnd; x++)
        {
            if(x >= skipStart && x < skipEnd)
            {
                continue;
            }

            assertEquals(sent[x], decoded.bits().get(x + alignment) ^ inverted, "Bit " + x);
            float soft = decoded.softs().get(x + alignment);
            assertEquals(decoded.bits().get(x + alignment), soft > 0, "Soft value sign matches bit " + x);
            assertTrue(Math.abs(soft) > 0.3f, "Reliable soft value for a clean signal, bit " + x + ": " + soft);
        }
    }

    @Test
    public void clean()
    {
        boolean[] bits = bits(4000);
        assertDecoded(bits, decode(modulate(bits, 0), false), false);
    }

    @Test
    public void symbolRateOffset()
    {
        //+/- 1000 ppm is +/- 1.2 symbols over 1200 symbols: decoded without slips
        boolean[] bits = bits(6000);
        assertDecoded(bits, decode(modulate(bits, 1000), false), false);
        assertDecoded(bits, decode(modulate(bits, -1000), false), false);
    }

    @Test
    public void carrierPhaseJump()
    {
        //A 40 degree carrier phase jump at bit 2000: the slow carrier phase loop follows it over hundreds of symbols,
        //and the fast carrier phase lock at the next sync (bits 2048 .. 2067) measures it from the sync bits
        boolean[] bits = bits(4000);
        double jump = Math.toRadians(40);
        float[] audio = modulate(bits, 0, 2000, jump);
        AFSK1200SoftDecoder decoder = new AFSK1200SoftDecoder(false);
        decoder.addSyncPattern(SYNC);
        int beforeJump = (int)(1990 * AFSK1200SoftDecoder.SAMPLES_PER_SYMBOL);
        int afterSync = (int)(2075 * AFSK1200SoftDecoder.SAMPLES_PER_SYMBOL);
        decoder.receive(java.util.Arrays.copyOfRange(audio, 0, beforeJump));
        double before = decoder.getCarrierPhase();
        decoder.receive(java.util.Arrays.copyOfRange(audio, beforeJump, afterSync));
        double change = decoder.getCarrierPhase() - before;

        //The carrier phase is measured modulo 90 degrees
        change -= (Math.PI / 2.0) * Math.round(change / (Math.PI / 2.0));
        assertEquals(Math.toDegrees(jump), Math.toDegrees(change), 5.0, "Carrier phase follows the jump at the sync");

        //Decoded from the bit after the sync
        assertDecoded(bits, decode(audio, false), false, 2000, 2048 + SYNC.length);
    }

    @Test
    public void inverted()
    {
        boolean[] bits = bits(4000);
        assertDecoded(bits, decode(modulate(bits, 0), true), true);
    }

    @Test
    public void carrierOffset()
    {
        //A carrier offset is a DC offset in the demodulated audio: measured at each sync, one sync period (128 bits)
        //after the previous sync
        boolean[] bits = bits(4000);
        float[] audio = modulate(bits, 0);

        for(int x = 0; x < audio.length; x++)
        {
            audio[x] += 0.05f;
        }

        List<Float> measurements = new ArrayList<>();
        AFSK1200SoftDecoder decoder = new AFSK1200SoftDecoder(false);
        decoder.addSyncPattern(SYNC);
        decoder.setCarrierOffsetListener(measurements::add, 128);
        decoder.receive(audio);

        //31 syncs: the first has no previous sync and acquisition may take another
        assertTrue(measurements.size() >= 28, "Measured at each sync: " + measurements.size());

        for(float measurement : measurements)
        {
            assertEquals(0.05f, measurement, 0.005f, "Carrier offset measurement");
        }
    }
}
