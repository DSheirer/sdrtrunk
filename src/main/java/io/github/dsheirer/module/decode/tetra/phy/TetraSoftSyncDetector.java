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

package io.github.dsheirer.module.decode.tetra.phy;

/**
 * Soft decision sync detector for a TETRA training sequence.
 *
 * The detector correlates the unit magnitude differential symbols against the ideal differential symbols of the
 * training sequence: z = sum(d[k] * conj(reference[k])).  A carrier frequency offset rotates every differential symbol
 * by the same angle, so the magnitude of the correlation (the sync score) is independent of the carrier offset and the
 * angle of the correlation measures the offset (radians per symbol, unambiguous over +/- PI).
 */
public class TetraSoftSyncDetector
{
    private final TetraTrainingSequence mSequence;
    private float mCorrelationI;
    private float mCorrelationQ;

    public TetraSoftSyncDetector(TetraTrainingSequence sequence)
    {
        mSequence = sequence;
    }

    public TetraTrainingSequence getSequence()
    {
        return mSequence;
    }

    /**
     * Correlates the differential symbols against the training sequence
     * @param i inphase of the unit differential symbols, one per sequence symbol
     * @param q quadrature of the unit differential symbols
     * @return normalized score (0.0 - 1.0)
     */
    public float correlate(float[] i, float[] q)
    {
        float[] referenceI = mSequence.i();
        float[] referenceQ = mSequence.q();
        float sumI = 0;
        float sumQ = 0;

        for(int x = 0; x < referenceI.length; x++)
        {
            sumI += i[x] * referenceI[x] + q[x] * referenceQ[x];
            sumQ += q[x] * referenceI[x] - i[x] * referenceQ[x];
        }

        mCorrelationI = sumI;
        mCorrelationQ = sumQ;
        return (float)Math.sqrt(sumI * sumI + sumQ * sumQ) / referenceI.length;
    }

    /**
     * Carrier offset measured by the most recent correlation, in radians per symbol
     */
    public float getOffset()
    {
        return (float)Math.atan2(mCorrelationQ, mCorrelationI);
    }
}
