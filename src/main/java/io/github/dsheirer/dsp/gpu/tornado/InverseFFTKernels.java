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

package io.github.dsheirer.dsp.gpu.tornado;

import uk.ac.manchester.tornado.api.annotations.Parallel;
import uk.ac.manchester.tornado.api.types.arrays.FloatArray;

/**
 * TornadoVM kernels for one stage of a batched mixed radix (2, 3, 4, 5) Stockham inverse FFT.
 *
 * Each stage reads interleaved complex samples from one buffer and writes them to the other.  With N the FFT size,
 * R the stage radix and Ns the product of the radices of the stages before it, each work item takes the R inputs
 * j + r * N/R of one block, applies the twiddle factors W^(r * (j mod Ns) * N/(Ns * R)), computes a radix R inverse
 * butterfly and writes output r to (j / Ns) * Ns * R + (j mod Ns) + r * Ns.  The Stockham ordering leaves the
 * output of the last stage in natural order without a bit reversal pass.
 *
 * The twiddle table holds W^k = exp(+j * 2 * PI * k / N) for k in [0, N), interleaved.  Every output is multiplied by
 * the scale argument, which is 1/N on the last stage when the caller asks for a scaled transform and 1 otherwise.
 *
 * These methods are compiled to device code by TornadoVM: keep them to primitive arithmetic and array access.
 */
public class InverseFFTKernels
{
    private static final float SIN_60 = 0.8660254037844386f;
    private static final float COS_72 = 0.30901699437494745f;
    private static final float SIN_72 = 0.9510565162951535f;
    private static final float COS_144 = -0.8090169943749475f;
    private static final float SIN_144 = 0.5877852522924731f;

    private InverseFFTKernels()
    {
    }

    /**
     * Radix 2 stage.
     */
    public static void radix2(FloatArray in, FloatArray out, FloatArray w, int n, int blocks, int ns, float scale)
    {
        int q = n / 2;

        for(@Parallel int g = 0; g < blocks * q; g++)
        {
            int block = g / q;
            int j = g - block * q;
            int jm = j % ns;
            int base = block * n;
            int tw = jm * (n / (ns * 2));
            int i0 = 2 * (base + j);
            int i1 = i0 + 2 * q;
            float wr = w.get(2 * tw);
            float wi = w.get(2 * tw + 1);
            float ar = in.get(i0);
            float ai = in.get(i0 + 1);
            float x = in.get(i1);
            float y = in.get(i1 + 1);
            float br = x * wr - y * wi;
            float bi = x * wi + y * wr;
            int d = 2 * (base + (j / ns) * ns * 2 + jm);
            out.set(d, (ar + br) * scale);
            out.set(d + 1, (ai + bi) * scale);
            out.set(d + 2 * ns, (ar - br) * scale);
            out.set(d + 2 * ns + 1, (ai - bi) * scale);
        }
    }

    /**
     * Radix 3 stage.
     */
    public static void radix3(FloatArray in, FloatArray out, FloatArray w, int n, int blocks, int ns, float scale)
    {
        int q = n / 3;

        for(@Parallel int g = 0; g < blocks * q; g++)
        {
            int block = g / q;
            int j = g - block * q;
            int jm = j % ns;
            int base = block * n;
            int tw = jm * (n / (ns * 3));
            int i0 = 2 * (base + j);
            float ar = in.get(i0);
            float ai = in.get(i0 + 1);
            float x = in.get(i0 + 2 * q);
            float y = in.get(i0 + 2 * q + 1);
            float wr = w.get(2 * tw);
            float wi = w.get(2 * tw + 1);
            float br = x * wr - y * wi;
            float bi = x * wi + y * wr;
            x = in.get(i0 + 4 * q);
            y = in.get(i0 + 4 * q + 1);
            wr = w.get(4 * tw);
            wi = w.get(4 * tw + 1);
            float cr = x * wr - y * wi;
            float ci = x * wi + y * wr;
            float sr = br + cr;
            float si = bi + ci;
            float dr = br - cr;
            float di = bi - ci;
            float mr = ar - 0.5f * sr;
            float mi = ai - 0.5f * si;
            int d = 2 * (base + (j / ns) * ns * 3 + jm);
            out.set(d, (ar + sr) * scale);
            out.set(d + 1, (ai + si) * scale);
            out.set(d + 2 * ns, (mr - SIN_60 * di) * scale);
            out.set(d + 2 * ns + 1, (mi + SIN_60 * dr) * scale);
            out.set(d + 4 * ns, (mr + SIN_60 * di) * scale);
            out.set(d + 4 * ns + 1, (mi - SIN_60 * dr) * scale);
        }
    }

    /**
     * Radix 4 stage.
     */
    public static void radix4(FloatArray in, FloatArray out, FloatArray w, int n, int blocks, int ns, float scale)
    {
        int q = n / 4;

        for(@Parallel int g = 0; g < blocks * q; g++)
        {
            int block = g / q;
            int j = g - block * q;
            int jm = j % ns;
            int base = block * n;
            int tw = jm * (n / (ns * 4));
            int i0 = 2 * (base + j);
            float ar = in.get(i0);
            float ai = in.get(i0 + 1);
            float x = in.get(i0 + 2 * q);
            float y = in.get(i0 + 2 * q + 1);
            float wr = w.get(2 * tw);
            float wi = w.get(2 * tw + 1);
            float br = x * wr - y * wi;
            float bi = x * wi + y * wr;
            x = in.get(i0 + 4 * q);
            y = in.get(i0 + 4 * q + 1);
            wr = w.get(4 * tw);
            wi = w.get(4 * tw + 1);
            float cr = x * wr - y * wi;
            float ci = x * wi + y * wr;
            x = in.get(i0 + 6 * q);
            y = in.get(i0 + 6 * q + 1);
            wr = w.get(6 * tw);
            wi = w.get(6 * tw + 1);
            float er = x * wr - y * wi;
            float ei = x * wi + y * wr;
            float t0r = ar + cr;
            float t0i = ai + ci;
            float t1r = ar - cr;
            float t1i = ai - ci;
            float t2r = br + er;
            float t2i = bi + ei;
            float t3r = br - er;
            float t3i = bi - ei;
            int d = 2 * (base + (j / ns) * ns * 4 + jm);
            out.set(d, (t0r + t2r) * scale);
            out.set(d + 1, (t0i + t2i) * scale);
            out.set(d + 2 * ns, (t1r - t3i) * scale);
            out.set(d + 2 * ns + 1, (t1i + t3r) * scale);
            out.set(d + 4 * ns, (t0r - t2r) * scale);
            out.set(d + 4 * ns + 1, (t0i - t2i) * scale);
            out.set(d + 6 * ns, (t1r + t3i) * scale);
            out.set(d + 6 * ns + 1, (t1i - t3r) * scale);
        }
    }

    /**
     * Radix 5 stage.
     */
    public static void radix5(FloatArray in, FloatArray out, FloatArray w, int n, int blocks, int ns, float scale)
    {
        int q = n / 5;

        for(@Parallel int g = 0; g < blocks * q; g++)
        {
            int block = g / q;
            int j = g - block * q;
            int jm = j % ns;
            int base = block * n;
            int tw = jm * (n / (ns * 5));
            int i0 = 2 * (base + j);
            float ar = in.get(i0);
            float ai = in.get(i0 + 1);
            float x = in.get(i0 + 2 * q);
            float y = in.get(i0 + 2 * q + 1);
            float wr = w.get(2 * tw);
            float wi = w.get(2 * tw + 1);
            float br = x * wr - y * wi;
            float bi = x * wi + y * wr;
            x = in.get(i0 + 4 * q);
            y = in.get(i0 + 4 * q + 1);
            wr = w.get(4 * tw);
            wi = w.get(4 * tw + 1);
            float cr = x * wr - y * wi;
            float ci = x * wi + y * wr;
            x = in.get(i0 + 6 * q);
            y = in.get(i0 + 6 * q + 1);
            wr = w.get(6 * tw);
            wi = w.get(6 * tw + 1);
            float dr = x * wr - y * wi;
            float di = x * wi + y * wr;
            x = in.get(i0 + 8 * q);
            y = in.get(i0 + 8 * q + 1);
            wr = w.get(8 * tw);
            wi = w.get(8 * tw + 1);
            float er = x * wr - y * wi;
            float ei = x * wi + y * wr;
            float s1r = br + er;
            float s1i = bi + ei;
            float d1r = br - er;
            float d1i = bi - ei;
            float s2r = cr + dr;
            float s2i = ci + di;
            float d2r = cr - dr;
            float d2i = ci - di;
            float m1r = ar + COS_72 * s1r + COS_144 * s2r;
            float m1i = ai + COS_72 * s1i + COS_144 * s2i;
            float m2r = ar + COS_144 * s1r + COS_72 * s2r;
            float m2i = ai + COS_144 * s1i + COS_72 * s2i;
            float n1r = SIN_72 * d1r + SIN_144 * d2r;
            float n1i = SIN_72 * d1i + SIN_144 * d2i;
            float n2r = SIN_144 * d1r - SIN_72 * d2r;
            float n2i = SIN_144 * d1i - SIN_72 * d2i;
            int d = 2 * (base + (j / ns) * ns * 5 + jm);
            out.set(d, (ar + s1r + s2r) * scale);
            out.set(d + 1, (ai + s1i + s2i) * scale);
            out.set(d + 2 * ns, (m1r - n1i) * scale);
            out.set(d + 2 * ns + 1, (m1i + n1r) * scale);
            out.set(d + 4 * ns, (m2r - n2i) * scale);
            out.set(d + 4 * ns + 1, (m2i + n2r) * scale);
            out.set(d + 6 * ns, (m2r + n2i) * scale);
            out.set(d + 6 * ns + 1, (m2i - n2r) * scale);
            out.set(d + 8 * ns, (m1r + n1i) * scale);
            out.set(d + 8 * ns + 1, (m1i - n1r) * scale);
        }
    }
}
