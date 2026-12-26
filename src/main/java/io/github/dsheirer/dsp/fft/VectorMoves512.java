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

import static jdk.incubator.vector.VectorOperators.ADD;
import static jdk.incubator.vector.VectorOperators.MUL;
import static jdk.incubator.vector.VectorOperators.NEG;
import static jdk.incubator.vector.VectorOperators.SUB;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorSpecies;

/**
 * Vector (SIMD) data movement for the vector FFT: splitting interleaved complex samples into inphase and quadrature
 * arrays and back, and matrix transposes.  Every method gives the same result as the obvious scalar loop, bit for bit.
 *
 * The lane moves are two-vector selects (selectFrom): zip (interleave the lower or upper halves of two vectors) and
 * unzip (the even or odd lanes of two vectors).  They are written as selectFrom calls rather than small helper
 * methods: the JIT can leave a helper out of a large method (NodeCountInliningCutoff), which boxes its vectors.  A
 * transpose of a 16 x 16 block (512-bit vectors, see VectorComplexFFT512) is 4 rounds of zips, written out.
 *
 * The arithmetic is lanewise() rather than add(), sub(), mul() and neg(), for the reason given in ColumnFFT512.
 */
final class VectorMoves512
{
    private static final VectorSpecies<Float> SPECIES = FloatVector.SPECIES_512;
    private static final int LANES = SPECIES.length();
    private static final FloatVector ZIP_LO;
    private static final FloatVector ZIP_HI;
    private static final FloatVector UNZIP_EVEN;
    private static final FloatVector UNZIP_ODD;
    private static final FloatVector REVERSE;

    static
    {
        //Zip lo / hi: a0, b0, a1, b1 ... from the lower / upper halves.  Unzip: the even / odd lanes of a then b.
        int[] zipLo = new int[LANES];
        int[] zipHi = new int[LANES];
        int[] even = new int[LANES];
        int[] odd = new int[LANES];

        for(int x = 0; x < LANES; x++)
        {
            zipLo[x] = (x % 2 == 0 ? 0 : LANES) + x / 2;
            zipHi[x] = (x % 2 == 0 ? 0 : LANES) + LANES / 2 + x / 2;
            even[x] = 2 * x;
            odd[x] = 2 * x + 1;
        }

        ZIP_LO = indexes(zipLo);
        ZIP_HI = indexes(zipHi);
        UNZIP_EVEN = indexes(even);
        UNZIP_ODD = indexes(odd);
        int[] reverse = new int[LANES];

        for(int x = 0; x < LANES; x++)
        {
            reverse[x] = LANES - 1 - x;
        }

        REVERSE = indexes(reverse);
    }

    private VectorMoves512()
    {
    }

    /**
     * Index vector for a two-vector selectFrom: index s selects lane s of the first vector for s < LANES, and lane
     * s - LANES of the second.
     */
    private static FloatVector indexes(int[] indexes)
    {
        float[] values = new float[indexes.length];

        for(int x = 0; x < indexes.length; x++)
        {
            values[x] = indexes[x];
        }

        return FloatVector.fromArray(SPECIES, values, 0);
    }

    /**
     * Splits interleaved complex samples: i[base + x] = samples[offset + 2x], q[base + x] = samples[offset + 2x + 1].
     */
    static void deinterleave(float[] samples, int offset, float[] i, float[] q, int base, int count)
    {
        int x = 0;

        for(; x <= count - LANES; x += LANES)
        {
            int s = offset + 2 * x;
            FloatVector a = FloatVector.fromArray(SPECIES, samples, s);
            FloatVector b = FloatVector.fromArray(SPECIES, samples, s + LANES);
            UNZIP_EVEN.selectFrom(a, b).intoArray(i, base + x);
            UNZIP_ODD.selectFrom(a, b).intoArray(q, base + x);
        }

        for(; x < count; x++)
        {
            i[base + x] = samples[offset + 2 * x];
            q[base + x] = samples[offset + 2 * x + 1];
        }
    }

    /**
     * Interleaves complex samples with a gain: samples[offset + 2x] = i[base + x] * gain, samples[offset + 2x + 1] =
     * q[base + x] * gain.
     */
    static void interleave(float[] i, float[] q, int base, float gain, float[] samples, int offset, int count)
    {
        int x = 0;
        FloatVector gainVector = FloatVector.broadcast(SPECIES, gain);

        for(; x <= count - LANES; x += LANES)
        {
            int s = offset + 2 * x;
            FloatVector a = FloatVector.fromArray(SPECIES, i, base + x).lanewise(MUL, gainVector);
            FloatVector b = FloatVector.fromArray(SPECIES, q, base + x).lanewise(MUL, gainVector);
            ZIP_LO.selectFrom(a, b).intoArray(samples, s);
            ZIP_HI.selectFrom(a, b).intoArray(samples, s + LANES);
        }

        for(; x < count; x++)
        {
            samples[offset + 2 * x] = i[base + x] * gain;
            samples[offset + 2 * x + 1] = q[base + x] * gain;
        }
    }

    /**
     * Transpose: d[dBase + c * dStride + r] = s[sBase + r * sStride + c] for r < rows and c < columns.
     */
    static void transpose(float[] s, int sBase, int sStride, float[] d, int dBase, int dStride, int rows,
                          int columns)
    {
        int fullRows = rows - rows % LANES;
        int fullColumns = columns - columns % LANES;

        for(int r = 0; r < fullRows; r += LANES)
        {
            for(int c = 0; c < fullColumns; c += LANES)
            {
                transpose16(s, sBase + r * sStride + c, sStride, d, dBase + c * dStride + r, dStride);
            }

            //Columns that are not a whole block
            for(int c = fullColumns; c < columns; c++)
            {
                for(int x = r; x < r + LANES; x++)
                {
                    d[dBase + c * dStride + x] = s[sBase + x * sStride + c];
                }
            }
        }

        //Rows that are not a whole block
        for(int c = 0; c < columns; c++)
        {
            for(int r = fullRows; r < rows; r++)
            {
                d[dBase + c * dStride + r] = s[sBase + r * sStride + c];
            }
        }
    }

    /**
     * Transposes a 16 x 16 block: d[d0 + c * ds + r] = s[s0 + r * ss + c].
     */
    private static void transpose16(float[] s, int s0, int ss, float[] d, int d0, int ds)
    {
        FloatVector a0 = FloatVector.fromArray(SPECIES, s, s0);
        FloatVector a1 = FloatVector.fromArray(SPECIES, s, s0 + ss);
        FloatVector a2 = FloatVector.fromArray(SPECIES, s, s0 + 2 * ss);
        FloatVector a3 = FloatVector.fromArray(SPECIES, s, s0 + 3 * ss);
        FloatVector a4 = FloatVector.fromArray(SPECIES, s, s0 + 4 * ss);
        FloatVector a5 = FloatVector.fromArray(SPECIES, s, s0 + 5 * ss);
        FloatVector a6 = FloatVector.fromArray(SPECIES, s, s0 + 6 * ss);
        FloatVector a7 = FloatVector.fromArray(SPECIES, s, s0 + 7 * ss);
        FloatVector a8 = FloatVector.fromArray(SPECIES, s, s0 + 8 * ss);
        FloatVector a9 = FloatVector.fromArray(SPECIES, s, s0 + 9 * ss);
        FloatVector a10 = FloatVector.fromArray(SPECIES, s, s0 + 10 * ss);
        FloatVector a11 = FloatVector.fromArray(SPECIES, s, s0 + 11 * ss);
        FloatVector a12 = FloatVector.fromArray(SPECIES, s, s0 + 12 * ss);
        FloatVector a13 = FloatVector.fromArray(SPECIES, s, s0 + 13 * ss);
        FloatVector a14 = FloatVector.fromArray(SPECIES, s, s0 + 14 * ss);
        FloatVector a15 = FloatVector.fromArray(SPECIES, s, s0 + 15 * ss);
        FloatVector b0 = ZIP_LO.selectFrom(a0, a8);
        FloatVector b1 = ZIP_HI.selectFrom(a0, a8);
        FloatVector b2 = ZIP_LO.selectFrom(a1, a9);
        FloatVector b3 = ZIP_HI.selectFrom(a1, a9);
        FloatVector b4 = ZIP_LO.selectFrom(a2, a10);
        FloatVector b5 = ZIP_HI.selectFrom(a2, a10);
        FloatVector b6 = ZIP_LO.selectFrom(a3, a11);
        FloatVector b7 = ZIP_HI.selectFrom(a3, a11);
        FloatVector b8 = ZIP_LO.selectFrom(a4, a12);
        FloatVector b9 = ZIP_HI.selectFrom(a4, a12);
        FloatVector b10 = ZIP_LO.selectFrom(a5, a13);
        FloatVector b11 = ZIP_HI.selectFrom(a5, a13);
        FloatVector b12 = ZIP_LO.selectFrom(a6, a14);
        FloatVector b13 = ZIP_HI.selectFrom(a6, a14);
        FloatVector b14 = ZIP_LO.selectFrom(a7, a15);
        FloatVector b15 = ZIP_HI.selectFrom(a7, a15);
        FloatVector c0 = ZIP_LO.selectFrom(b0, b8);
        FloatVector c1 = ZIP_HI.selectFrom(b0, b8);
        FloatVector c2 = ZIP_LO.selectFrom(b1, b9);
        FloatVector c3 = ZIP_HI.selectFrom(b1, b9);
        FloatVector c4 = ZIP_LO.selectFrom(b2, b10);
        FloatVector c5 = ZIP_HI.selectFrom(b2, b10);
        FloatVector c6 = ZIP_LO.selectFrom(b3, b11);
        FloatVector c7 = ZIP_HI.selectFrom(b3, b11);
        FloatVector c8 = ZIP_LO.selectFrom(b4, b12);
        FloatVector c9 = ZIP_HI.selectFrom(b4, b12);
        FloatVector c10 = ZIP_LO.selectFrom(b5, b13);
        FloatVector c11 = ZIP_HI.selectFrom(b5, b13);
        FloatVector c12 = ZIP_LO.selectFrom(b6, b14);
        FloatVector c13 = ZIP_HI.selectFrom(b6, b14);
        FloatVector c14 = ZIP_LO.selectFrom(b7, b15);
        FloatVector c15 = ZIP_HI.selectFrom(b7, b15);
        FloatVector e0 = ZIP_LO.selectFrom(c0, c8);
        FloatVector e1 = ZIP_HI.selectFrom(c0, c8);
        FloatVector e2 = ZIP_LO.selectFrom(c1, c9);
        FloatVector e3 = ZIP_HI.selectFrom(c1, c9);
        FloatVector e4 = ZIP_LO.selectFrom(c2, c10);
        FloatVector e5 = ZIP_HI.selectFrom(c2, c10);
        FloatVector e6 = ZIP_LO.selectFrom(c3, c11);
        FloatVector e7 = ZIP_HI.selectFrom(c3, c11);
        FloatVector e8 = ZIP_LO.selectFrom(c4, c12);
        FloatVector e9 = ZIP_HI.selectFrom(c4, c12);
        FloatVector e10 = ZIP_LO.selectFrom(c5, c13);
        FloatVector e11 = ZIP_HI.selectFrom(c5, c13);
        FloatVector e12 = ZIP_LO.selectFrom(c6, c14);
        FloatVector e13 = ZIP_HI.selectFrom(c6, c14);
        FloatVector e14 = ZIP_LO.selectFrom(c7, c15);
        FloatVector e15 = ZIP_HI.selectFrom(c7, c15);
        ZIP_LO.selectFrom(e0, e8).intoArray(d, d0);
        ZIP_HI.selectFrom(e0, e8).intoArray(d, d0 + ds);
        ZIP_LO.selectFrom(e1, e9).intoArray(d, d0 + 2 * ds);
        ZIP_HI.selectFrom(e1, e9).intoArray(d, d0 + 3 * ds);
        ZIP_LO.selectFrom(e2, e10).intoArray(d, d0 + 4 * ds);
        ZIP_HI.selectFrom(e2, e10).intoArray(d, d0 + 5 * ds);
        ZIP_LO.selectFrom(e3, e11).intoArray(d, d0 + 6 * ds);
        ZIP_HI.selectFrom(e3, e11).intoArray(d, d0 + 7 * ds);
        ZIP_LO.selectFrom(e4, e12).intoArray(d, d0 + 8 * ds);
        ZIP_HI.selectFrom(e4, e12).intoArray(d, d0 + 9 * ds);
        ZIP_LO.selectFrom(e5, e13).intoArray(d, d0 + 10 * ds);
        ZIP_HI.selectFrom(e5, e13).intoArray(d, d0 + 11 * ds);
        ZIP_LO.selectFrom(e6, e14).intoArray(d, d0 + 12 * ds);
        ZIP_HI.selectFrom(e6, e14).intoArray(d, d0 + 13 * ds);
        ZIP_LO.selectFrom(e7, e15).intoArray(d, d0 + 14 * ds);
        ZIP_HI.selectFrom(e7, e15).intoArray(d, d0 + 15 * ds);
    }

    /**
     * The vector part of the RealFFT split step (see RealFFT.forward(float[], float[])), for k = 1, 1 + LANES ...
     * while the vector of bins k and the mirrored vector of bins half - k don't overlap.  Each bin is calculated with
     * the same operations, in the same order, as the scalar loop.
     * @return the first k that is left for the scalar loop
     */
    static int realSplit(float[] even, float[] odd, float[] cos, float[] sin, int half)
    {
        int k = 1;

        FloatVector plusHalf = FloatVector.broadcast(SPECIES, 0.5f);
        FloatVector minusHalf = FloatVector.broadcast(SPECIES, -0.5f);

        //Bins k to k + LANES - 1 and the mirrored bins m = half - k - LANES + 1 to half - k
        for(; half - k - LANES + 1 > k + LANES - 1; k += LANES)
        {
            int m = half - k - LANES + 1;
            FloatVector zki = FloatVector.fromArray(SPECIES, even, k);
            FloatVector zkq = FloatVector.fromArray(SPECIES, odd, k);
            FloatVector zmi = REVERSE.selectFrom(FloatVector.fromArray(SPECIES, even, m));
            FloatVector zmq = REVERSE.selectFrom(FloatVector.fromArray(SPECIES, odd, m));
            FloatVector ei = zki.lanewise(ADD, zmi).lanewise(MUL, plusHalf);
            FloatVector eq = zkq.lanewise(SUB, zmq).lanewise(MUL, plusHalf);
            FloatVector oi = zkq.lanewise(ADD, zmq).lanewise(MUL, plusHalf);
            FloatVector oq = zki.lanewise(SUB, zmi).lanewise(MUL, minusHalf);
            FloatVector wi = FloatVector.fromArray(SPECIES, cos, k);
            FloatVector wq = FloatVector.fromArray(SPECIES, sin, k).lanewise(NEG);
            FloatVector woi = oi.lanewise(MUL, wi).lanewise(SUB, oq.lanewise(MUL, wq));
            FloatVector woq = oi.lanewise(MUL, wq).lanewise(ADD, oq.lanewise(MUL, wi));
            ei.lanewise(ADD, woi).intoArray(even, k);
            eq.lanewise(ADD, woq).intoArray(odd, k);
            REVERSE.selectFrom(ei.lanewise(SUB, woi)).intoArray(even, m);
            REVERSE.selectFrom(woq.lanewise(SUB, eq)).intoArray(odd, m);
        }

        return k;
    }
}
