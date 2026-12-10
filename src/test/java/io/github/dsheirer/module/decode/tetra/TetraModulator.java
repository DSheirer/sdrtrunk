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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.module.decode.tetra.coding.TetraBlockCode;
import io.github.dsheirer.module.decode.tetra.coding.TetraConvolutionalCode;
import io.github.dsheirer.module.decode.tetra.coding.TetraInterleaver;
import io.github.dsheirer.module.decode.tetra.coding.TetraReedMuller;
import io.github.dsheirer.module.decode.tetra.coding.TetraScrambler;
import io.github.dsheirer.module.decode.tetra.phy.TetraTrainingSequence;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Test signal generator: builds TETRA bursts with the channel coding of EN 300 392-2 and EN 300 396-2, modulates them
 * as pi/4-DQPSK with root raised cosine shaping and produces 50 kHz complex sample buffers, or samples at any rate.
 */
public class TetraModulator
{
    private static final int BUILD_RATE = 900_000; //50 samples per symbol
    private static final int SAMPLE_RATE = 50_000;
    private static final String TRAINING_3 = "1011011100000110101101";

    private final StringBuilder mBits = new StringBuilder();

    /**
     * Appends the information bits with the block code, tail bits, convolutional code, interleaving and scrambling
     */
    static boolean[] encode(String information, int interleaver, int scramblingCode)
    {
        int length = information.length();
        boolean[] type2 = new boolean[length + 20];

        for(int x = 0; x < length; x++)
        {
            type2[x] = information.charAt(x) == '1';
        }

        int parity = TetraBlockCode.parity(type2, length);

        for(int x = 0; x < 16; x++)
        {
            type2[length + x] = ((parity >> (15 - x)) & 1) == 1;
        }

        boolean[] interleaved = TetraInterleaver.interleave(TetraConvolutionalCode.encode(type2), interleaver);
        boolean[] sequence = TetraScrambler.sequence(scramblingCode, interleaved.length);

        for(int x = 0; x < interleaved.length; x++)
        {
            interleaved[x] ^= sequence[x];
        }

        return interleaved;
    }

    static boolean[] accessAssign(int value, int scramblingCode)
    {
        int codeword = TetraReedMuller.encode(value);
        boolean[] sequence = TetraScrambler.sequence(scramblingCode, 30);
        boolean[] bits = new boolean[30];

        for(int x = 0; x < 30; x++)
        {
            bits[x] = (((codeword >> (29 - x)) & 1) == 1) ^ sequence[x];
        }

        return bits;
    }

    private static void append(StringBuilder sb, boolean[] bits, int start, int length)
    {
        for(int x = start; x < start + length; x++)
        {
            sb.append(bits[x] ? '1' : '0');
        }
    }

    private static String toString(boolean[] bits)
    {
        StringBuilder sb = new StringBuilder();
        append(sb, bits, 0, bits.length);
        return sb.toString();
    }

    /**
     * Synchronization continuous downlink burst
     */
    public void synchronizationBurst(String bsch, String block2, int accessAssign, int scramblingCode)
    {
        mBits.append(TRAINING_3, 10, 22).append("00");
        mBits.append("1".repeat(8)).append("0".repeat(64)).append("1".repeat(8));
        mBits.append(toString(encode(bsch, 11, 0)));
        mBits.append(toString(TetraTrainingSequence.SYNCHRONIZATION.getBits()));
        mBits.append(toString(accessAssign(accessAssign, scramblingCode)));
        mBits.append(toString(encode(block2, 101, scramblingCode)));
        mBits.append("00").append(TRAINING_3, 0, 10);
    }

    /**
     * Normal continuous downlink burst with one full slot (SCH/F)
     */
    public void normalBurst(String fullSlot, int accessAssign, int scramblingCode)
    {
        boolean[] block = encode(fullSlot, 103, scramblingCode);
        normalBurst(block, 0, block, 216, TetraTrainingSequence.NORMAL_1, accessAssign, scramblingCode);
    }

    /**
     * Normal continuous downlink burst with two half slots
     */
    public void normalBurst(String half1, String half2, int accessAssign, int scramblingCode)
    {
        normalBurst(encode(half1, 101, scramblingCode), 0, encode(half2, 101, scramblingCode), 0,
            TetraTrainingSequence.NORMAL_2, accessAssign, scramblingCode);
    }

    private void normalBurst(boolean[] block1, int offset1, boolean[] block2, int offset2,
                             TetraTrainingSequence training, int accessAssign, int scramblingCode)
    {
        boolean[] broadcast = accessAssign(accessAssign, scramblingCode);
        mBits.append(TRAINING_3, 10, 22).append("00");
        append(mBits, block1, offset1, 216);
        append(mBits, broadcast, 0, 14);
        mBits.append(toString(training.getBits()));
        append(mBits, broadcast, 14, 16);
        append(mBits, block2, offset2, 216);
        mBits.append("00").append(TRAINING_3, 0, 10);
    }

    /**
     * Normal continuous downlink burst with a full traffic slot (TCH)
     * @param type4 432 type-4 bits of blocks 1 and 2, which are scrambled for transmission
     */
    public void trafficBurst(boolean[] type4, int accessAssign, int scramblingCode)
    {
        boolean[] block = scramble(type4, scramblingCode);
        normalBurst(block, 0, block, 216, TetraTrainingSequence.NORMAL_1, accessAssign, scramblingCode);
    }

    /**
     * Normal continuous downlink burst where block 1 is stolen for signalling (STCH) and block 2 carries traffic
     * @param stch half slot signalling information bits for block 1
     * @param type4 216 type-4 traffic bits of block 2, which are scrambled for transmission
     */
    public void stolenTrafficBurst(String stch, boolean[] type4, int accessAssign, int scramblingCode)
    {
        normalBurst(encode(stch, 101, scramblingCode), 0, scramble(type4, scramblingCode), 0,
            TetraTrainingSequence.NORMAL_2, accessAssign, scramblingCode);
    }

    private static boolean[] scramble(boolean[] bits, int scramblingCode)
    {
        boolean[] sequence = TetraScrambler.sequence(scramblingCode, bits.length);
        boolean[] scrambled = new boolean[bits.length];

        for(int x = 0; x < bits.length; x++)
        {
            scrambled[x] = bits[x] ^ sequence[x];
        }

        return scrambled;
    }

    /**
     * DM synchronization burst preceded and followed by the guard and ramping period (no transmission)
     */
    public void directSynchronizationBurst(String schS, String schH)
    {
        mBits.append("000101000111").append("00");
        mBits.append("1".repeat(8)).append("0".repeat(64)).append("1".repeat(8));
        mBits.append(toString(encode(schS, 11, 0)));
        mBits.append(toString(TetraTrainingSequence.SYNCHRONIZATION.getBits()));
        mBits.append(toString(encode(schH, 101, 0)));
        mBits.append("00").append("x".repeat(40));
    }

    /**
     * DM normal burst with one full slot
     */
    public void directNormalBurst(String fullSlot, int colourCode)
    {
        boolean[] block = encode(fullSlot, 103, colourCode);
        mBits.append("001100100011").append("00");
        append(mBits, block, 0, 216);
        mBits.append(toString(TetraTrainingSequence.NORMAL_1.getBits()));
        append(mBits, block, 216, 216);
        mBits.append("00").append("x".repeat(40));
    }

    /**
     * Timeslots without a transmission
     */
    public void silence(int slots)
    {
        mBits.append("x".repeat(510 * slots));
    }

    /**
     * Modulates the accumulated bursts
     * @param carrierOffset in Hertz
     * @param esNo symbol energy to noise density ratio in dB, or a large value for no noise
     * @param seed for the noise
     * @return 50 kHz sample buffers
     */
    public List<ComplexSamples> modulate(double carrierOffset, double esNo, long seed)
    {
        int symbols = mBits.length() / 2;
        int length = (symbols + 40) * 50;
        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0;

        for(int x = 0; x < symbols; x++)
        {
            if(mBits.charAt(2 * x) != 'x')
            {
                phase += TetraTrainingSequence.phase(mBits.charAt(2 * x) == '1', mBits.charAt(2 * x + 1) == '1');
                i[(x + 20) * 50] = (float)Math.cos(phase) * 50;
                q[(x + 20) * 50] = (float)Math.sin(phase) * 50;
            }
        }

        float[] taps = FilterFactory.getRootRaisedCosineFilter(BUILD_RATE, 18000, 0.35, 12);
        int decimation = BUILD_RATE / SAMPLE_RATE;
        int outputLength = (length - taps.length) / decimation;
        float[] outputI = new float[outputLength];
        float[] outputQ = new float[outputLength];

        for(int x = 0; x < outputLength; x++)
        {
            float sumI = 0;
            float sumQ = 0;

            for(int t = 0; t < taps.length; t++)
            {
                sumI += taps[t] * i[x * decimation + t];
                sumQ += taps[t] * q[x * decimation + t];
            }

            outputI[x] = sumI;
            outputQ[x] = sumQ;
        }

        //Noise: the signal power is scaled to the symbol energy so that the noise density follows from Es/N0
        double power = 0;
        int active = 0;

        for(int x = 0; x < outputLength; x++)
        {
            double p = outputI[x] * outputI[x] + outputQ[x] * outputQ[x];

            if(p > 0.05)
            {
                power += p;
                active++;
            }
        }

        double noise = Math.sqrt(power / active * SAMPLE_RATE / 18000.0 / Math.pow(10, esNo / 10) / 2.0);
        Random random = new Random(seed);
        List<ComplexSamples> buffers = new ArrayList<>();

        for(int start = 0; start + 2048 <= outputLength; start += 2048)
        {
            float[] bufferI = new float[2048];
            float[] bufferQ = new float[2048];

            for(int x = 0; x < 2048; x++)
            {
                double angle = 2.0 * Math.PI * carrierOffset * (start + x) / SAMPLE_RATE;
                float cos = (float)Math.cos(angle);
                float sin = (float)Math.sin(angle);
                float si = outputI[start + x];
                float sq = outputQ[start + x];
                bufferI[x] = (float)(si * cos - sq * sin + noise * random.nextGaussian());
                bufferQ[x] = (float)(sq * cos + si * sin + noise * random.nextGaussian());
            }

            buffers.add(new ComplexSamples(bufferI, bufferQ, start * 1000L / SAMPLE_RATE));
        }

        return buffers;
    }

    /**
     * Modulates the accumulated bursts at any sample rate, without carrier offset or noise, with root raised cosine
     * pulses evaluated at each sample instant
     * @param sampleRate of the samples
     * @return i and q samples
     */
    public float[][] modulate(double sampleRate)
    {
        int symbols = mBits.length() / 2;
        double[] symbolI = new double[symbols];
        double[] symbolQ = new double[symbols];
        double phase = 0;

        for(int x = 0; x < symbols; x++)
        {
            if(mBits.charAt(2 * x) != 'x')
            {
                phase += TetraTrainingSequence.phase(mBits.charAt(2 * x) == '1', mBits.charAt(2 * x + 1) == '1');
                symbolI[x] = Math.cos(phase);
                symbolQ[x] = Math.sin(phase);
            }
        }

        double samplesPerSymbol = sampleRate / 18000;
        int length = (int)((symbols + 40) * samplesPerSymbol);
        float[] i = new float[length];
        float[] q = new float[length];

        for(int n = 0; n < length; n++)
        {
            //Time in symbol periods, with a lead in of 20 symbols
            double t = n / samplesPerSymbol - 20;
            double sumI = 0;
            double sumQ = 0;

            for(int k = Math.max(0, (int)Math.ceil(t - 6)); k <= t + 6 && k < symbols; k++)
            {
                double pulse = rootRaisedCosine(t - k, 0.35);
                sumI += symbolI[k] * pulse;
                sumQ += symbolQ[k] * pulse;
            }

            i[n] = (float)sumI;
            q[n] = (float)sumQ;
        }

        return new float[][]{i, q};
    }

    /**
     * Root raised cosine pulse with unit area
     * @param t time in symbol periods
     * @param alpha roll-off
     */
    private static double rootRaisedCosine(double t, double alpha)
    {
        if(Math.abs(t) < 1e-9)
        {
            return 1.0 - alpha + 4.0 * alpha / Math.PI;
        }

        if(Math.abs(Math.abs(t) - 1.0 / (4.0 * alpha)) < 1e-9)
        {
            return alpha / Math.sqrt(2.0) * ((1.0 + 2.0 / Math.PI) * Math.sin(Math.PI / (4.0 * alpha)) +
                (1.0 - 2.0 / Math.PI) * Math.cos(Math.PI / (4.0 * alpha)));
        }

        return (Math.sin(Math.PI * t * (1.0 - alpha)) + 4.0 * alpha * t * Math.cos(Math.PI * t * (1.0 + alpha))) /
            (Math.PI * t * (1.0 - Math.pow(4.0 * alpha * t, 2.0)));
    }
}
