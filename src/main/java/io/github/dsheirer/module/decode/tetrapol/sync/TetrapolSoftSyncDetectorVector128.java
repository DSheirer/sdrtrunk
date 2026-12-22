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

package io.github.dsheirer.module.decode.tetrapol.sync;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

/**
 * 4-lane SIMD vector implementation of the TETRAPOL soft sync detector.
 */
public class TetrapolSoftSyncDetectorVector128 extends TetrapolSoftSyncDetector
{
    private static final VectorSpecies<Float> VECTOR_SPECIES = FloatVector.SPECIES_128;
    private static final int VECTORS_PER_FRAME = 2;
    private static final FloatVector[] WEIGHTS = new FloatVector[VECTORS_PER_FRAME];

    static
    {
        for(int x = 0; x < VECTORS_PER_FRAME; x++)
        {
            WEIGHTS[x] = FloatVector.fromArray(VECTOR_SPECIES, SYNC_WEIGHTS, x * 4);
        }
    }

    @Override
    public float calculate()
    {
        FloatVector accumulator = FloatVector.zero(VECTOR_SPECIES);

        for(int frame = 0; frame < FRAME_COUNT; frame++)
        {
            int offset = mSymbolPointer + frame * FRAME_LENGTH;

            for(int x = 0; x < VECTORS_PER_FRAME; x++)
            {
                accumulator = FloatVector.fromArray(VECTOR_SPECIES, mSymbols, offset + x * 4)
                    .fma(WEIGHTS[x], accumulator);
            }
        }

        return accumulator.reduceLanes(VectorOperators.ADD);
    }
}
