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
package io.github.dsheirer.dsp.fft;

import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The vector data moves (VectorMoves64 ... VectorMoves512) match the scalar loops bit for bit, including the partial
 * vectors and blocks at the ends.  Every width runs wherever the 128-bit vector FFT is supported: a width wider than
 * the CPU's is emulated, which is slow but exact.
 */
public class VectorMovesTest
{
    private static final int[] WIDTHS = {64, 128, 256, 512};

    private static void deinterleave(int width, float[] samples, int offset, float[] i, float[] q, int base, int count)
    {
        switch(width)
        {
            case 64 -> VectorMoves64.deinterleave(samples, offset, i, q, base, count);
            case 128 -> VectorMoves128.deinterleave(samples, offset, i, q, base, count);
            case 256 -> VectorMoves256.deinterleave(samples, offset, i, q, base, count);
            case 512 -> VectorMoves512.deinterleave(samples, offset, i, q, base, count);
            default -> throw new IllegalArgumentException("width " + width);
        }
    }

    private static void interleave(int width, float[] i, float[] q, int base, float gain, float[] samples, int offset,
                                   int count)
    {
        switch(width)
        {
            case 64 -> VectorMoves64.interleave(i, q, base, gain, samples, offset, count);
            case 128 -> VectorMoves128.interleave(i, q, base, gain, samples, offset, count);
            case 256 -> VectorMoves256.interleave(i, q, base, gain, samples, offset, count);
            case 512 -> VectorMoves512.interleave(i, q, base, gain, samples, offset, count);
            default -> throw new IllegalArgumentException("width " + width);
        }
    }

    private static void transpose(int width, float[] s, int sBase, int sStride, float[] d, int dBase, int dStride,
                                  int rows, int columns)
    {
        switch(width)
        {
            case 64 -> VectorMoves64.transpose(s, sBase, sStride, d, dBase, dStride, rows, columns);
            case 128 -> VectorMoves128.transpose(s, sBase, sStride, d, dBase, dStride, rows, columns);
            case 256 -> VectorMoves256.transpose(s, sBase, sStride, d, dBase, dStride, rows, columns);
            case 512 -> VectorMoves512.transpose(s, sBase, sStride, d, dBase, dStride, rows, columns);
            default -> throw new IllegalArgumentException("width " + width);
        }
    }

    private static float[] random(int length, Random random)
    {
        float[] values = new float[length];

        for(int x = 0; x < length; x++)
        {
            values[x] = random.nextFloat() * 2.0f - 1.0f;
        }

        return values;
    }

    @Test
    void interleaveMatchesScalar()
    {
        assumeTrue(VectorComplexFFT128.isVectorSupported());
        Random random = new Random(1);

        for(int width : WIDTHS)
        {
            checkInterleave(width, random);
        }
    }

    private static void checkInterleave(int width, Random random)
    {
        for(int count : new int[]{0, 1, 3, 4, 7, 8, 9, 15, 16, 17, 31, 32, 33, 96, 100, 2187})
        {
            for(int offset : new int[]{0, 1, 5})
            {
                float[] samples = random(offset + 2 * count + 3, random);
                int base = 2;
                float[] i = new float[base + count + 1];
                float[] q = new float[base + count + 1];
                float[] expectedI = i.clone();
                float[] expectedQ = q.clone();

                for(int x = 0; x < count; x++)
                {
                    expectedI[base + x] = samples[offset + 2 * x];
                    expectedQ[base + x] = samples[offset + 2 * x + 1];
                }

                deinterleave(width, samples, offset, i, q, base, count);
                assertArrayEquals(expectedI, i, width + " deinterleave inphase count " + count);
                assertArrayEquals(expectedQ, q, width + " deinterleave quadrature count " + count);

                float gain = 0.37f;
                float[] expected = random(samples.length, random);
                float[] actual = expected.clone();

                for(int x = 0; x < count; x++)
                {
                    expected[offset + 2 * x] = i[base + x] * gain;
                    expected[offset + 2 * x + 1] = q[base + x] * gain;
                }

                interleave(width, i, q, base, gain, actual, offset, count);
                assertArrayEquals(expected, actual, width + " interleave count " + count);
            }
        }
    }

    @Test
    void transposeMatchesScalar()
    {
        assumeTrue(VectorComplexFFT128.isVectorSupported());
        Random random = new Random(2);

        for(int width : WIDTHS)
        {
            checkTranspose(width, random);
        }
    }

    private static void checkTranspose(int width, Random random)
    {
        for(int rows : new int[]{1, 2, 3, 4, 5, 8, 12, 16, 17, 33, 64, 96})
        {
            for(int columns : new int[]{1, 4, 7, 8, 9, 15, 16, 33, 100})
            {
                int sStride = columns + 3;
                int dStride = rows + 5;
                int sBase = 2;
                int dBase = 7;
                float[] s = random(sBase + rows * sStride, random);
                float[] expected = random(dBase + columns * dStride, random);
                float[] actual = expected.clone();

                for(int r = 0; r < rows; r++)
                {
                    for(int c = 0; c < columns; c++)
                    {
                        expected[dBase + c * dStride + r] = s[sBase + r * sStride + c];
                    }
                }

                transpose(width, s, sBase, sStride, actual, dBase, dStride, rows, columns);
                assertArrayEquals(expected, actual, width + " transpose rows " + rows + " columns " + columns);
            }
        }
    }
}
