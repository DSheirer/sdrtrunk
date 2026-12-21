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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.module.decode.tetrapol.coding.Interleaver;
import io.github.dsheirer.module.decode.tetrapol.coding.Scrambler;
import java.util.ArrayList;
import java.util.List;

/**
 * Test transmitter that builds TETRAPOL frames directly from the PAS 0001-2 frame building definitions (independently of
 * the decoder's implementation), differentially encodes them as the modulator does, and optionally produces a GMSK
 * baseband signal.
 */
public class TetrapolTestTransmitter
{
    public static final boolean[] SYNC = {false, true, true, false, false, false, true, false};
    private final Band mBand;
    private final int mScr;
    private boolean mPreviousFormattedBit;

    public TetrapolTestTransmitter(Band band, int scr)
    {
        mBand = band;
        mScr = scr;
    }

    /**
     * Polynomial division remainder: (bits followed by r zeros) mod generator, where generator coefficients are listed
     * from the highest power (x^r) down to x^0.
     */
    private static boolean[] remainder(boolean[] bits, int length, boolean[] generator)
    {
        int r = generator.length - 1;
        boolean[] work = new boolean[length + r];
        System.arraycopy(bits, 0, work, 0, length);

        for(int x = 0; x < length; x++)
        {
            if(work[x])
            {
                for(int g = 0; g < generator.length; g++)
                {
                    work[x + g] ^= generator[g];
                }
            }
        }

        boolean[] remainder = new boolean[r];
        System.arraycopy(work, length, remainder, 0, r);
        return remainder;
    }

    private static void convolve(boolean[] bits, boolean init2, boolean init1, boolean[] coded, int offset)
    {
        boolean previous2 = init2;
        boolean previous1 = init1;

        for(int j = 0; j < bits.length; j++)
        {
            coded[offset + 2 * j] = bits[j] ^ previous1 ^ previous2;
            coded[offset + 2 * j + 1] = bits[j] ^ previous2;
            previous2 = previous1;
            previous1 = bits[j];
        }
    }

    /**
     * Builds the 160 formatted bits of a data frame
     * @param payload 68 bits: FN0, FN1, 64 data bits, ASB X, ASB Y
     */
    public boolean[] formatData(boolean[] payload)
    {
        boolean[] d = new boolean[74];
        d[0] = true;
        System.arraycopy(payload, 0, d, 1, 68);
        //1 + D^2 + D^5 -> x^5 + x^2 + 1
        boolean[] crc = remainder(d, 69, new boolean[]{true, false, false, true, false, true});
        System.arraycopy(crc, 0, d, 69, 5);

        boolean[] block1 = new boolean[26];
        System.arraycopy(d, 0, block1, 0, 26);
        boolean[] block2 = new boolean[50];
        System.arraycopy(d, 26, block2, 0, 48);

        boolean[] c = new boolean[152];
        convolve(block1, d[24], d[25], c, 0);
        convolve(block2, false, false, c, 52);
        return format(c, false);
    }

    /**
     * Builds the 160 formatted bits of a voice frame
     * @param payload 122 bits: v0-v19, ASB X, ASB Y, v20-v119
     */
    public boolean[] formatVoice(boolean[] payload)
    {
        boolean[] b = new boolean[26];
        b[0] = false;
        System.arraycopy(payload, 0, b, 1, 22);
        //1 + D + D^3 -> x^3 + x + 1
        boolean[] crc = remainder(b, 23, new boolean[]{true, false, true, true});

        for(int x = 0; x < 3; x++)
        {
            b[23 + x] = !crc[x];
        }

        boolean[] c = new boolean[152];
        convolve(b, b[24], b[25], c, 0);

        for(int j = 52; j < 152; j++)
        {
            c[j] = payload[j - 30];
        }

        return format(c, true);
    }

    private boolean[] format(boolean[] c, boolean voice)
    {
        int[] table = Interleaver.getTable(mBand, voice);
        boolean[] e = new boolean[152];

        for(int j = 0; j < 152; j++)
        {
            e[table[j]] = c[j];
        }

        boolean[] ep = new boolean[152];

        if(mBand == Band.UHF)
        {
            ep[0] = e[0];

            for(int j = 1; j < 152; j++)
            {
                ep[j] = e[j] ^ ep[j - Interleaver.getPrecodingDistance(j)];
            }
        }
        else
        {
            System.arraycopy(e, 0, ep, 0, 152);
        }

        boolean[] f = new boolean[160];
        System.arraycopy(SYNC, 0, f, 0, 8);

        for(int k = 0; k < 152; k++)
        {
            f[8 + k] = ep[k] ^ (mScr != 0 && Scrambler.getBaseSequence(k + mScr));
        }

        return f;
    }

    /**
     * Differentially encodes formatted bits as the modulator does: M(k) = m(k) XOR m(k-1)
     */
    public boolean[] modulate(boolean[] formatted)
    {
        boolean[] modulated = new boolean[formatted.length];

        for(int k = 0; k < formatted.length; k++)
        {
            modulated[k] = formatted[k] ^ mPreviousFormattedBit;
            mPreviousFormattedBit = formatted[k];
        }

        return modulated;
    }

    /**
     * Converts modulated bits to ideal soft symbols (+1 for a 1)
     */
    public static float[] toSoft(boolean[] modulated)
    {
        float[] soft = new float[modulated.length];

        for(int x = 0; x < modulated.length; x++)
        {
            soft[x] = modulated[x] ? 1.0f : -1.0f;
        }

        return soft;
    }

    /**
     * Creates a GMSK (BT 0.25) baseband signal for the modulated bits, with the spectral inversion of the downlink.
     * @param modulated bits
     * @param samplesPerSymbol integer oversampling
     * @param inverted spectral inversion
     * @param frequencyOffset in cycles per sample
     * @return interleaved I/Q samples
     */
    public static float[][] gmsk(boolean[] modulated, int samplesPerSymbol, boolean inverted, double frequencyOffset)
    {
        //Gaussian frequency pulse convolved with a one-symbol rectangle
        double bt = 0.25;
        int span = 4;
        int length = span * samplesPerSymbol;
        double[] pulse = new double[length];
        double sigma = Math.sqrt(Math.log(2)) / (2 * Math.PI * bt);
        double sum = 0;

        for(int n = 0; n < length; n++)
        {
            double t = (n - (length - 1) / 2.0) / samplesPerSymbol;
            double value = 0;

            for(int m = 0; m < 16; m++)
            {
                double tau = t - 0.5 + (m + 0.5) / 16;
                value += Math.exp(-tau * tau / (2 * sigma * sigma));
            }

            pulse[n] = value;
            sum += value;
        }

        List<Double> frequency = new ArrayList<>();
        int total = modulated.length * samplesPerSymbol + length;
        double[] instantaneous = new double[total];

        for(int k = 0; k < modulated.length; k++)
        {
            double symbol = (modulated[k] ? -1.0 : 1.0) * (inverted ? -1 : 1);

            for(int n = 0; n < length; n++)
            {
                instantaneous[k * samplesPerSymbol + n] += symbol * pulse[n] / sum;
            }
        }

        //Modulation index 0.5: phase advances PI/2 per symbol
        float[] i = new float[total];
        float[] q = new float[total];
        double phase = 0;

        for(int n = 0; n < total; n++)
        {
            phase += instantaneous[n] * Math.PI / 2 + 2 * Math.PI * frequencyOffset;
            i[n] = (float)Math.cos(phase);
            q[n] = (float)Math.sin(phase);
        }

        frequency.clear();
        return new float[][]{i, q};
    }
}
