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

package io.github.dsheirer.module.decode.ysf.sync;

import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.VectorOperators;
import jdk.incubator.vector.VectorSpecies;

/**
 * SIMD 512-bit soft sync detector.  The pattern is zero padded to 32 symbols so that the final load covers the
 * remaining pattern symbols.
 */
public class YSFSoftSyncDetectorVector512 extends YSFSoftSyncDetector
{
    private static final VectorSpecies<Float> VECTOR_SPECIES = FloatVector.SPECIES_512;
    private final float[] mPattern = getPaddedPatternSymbols(32);

    @Override
    public float calculate()
    {
        FloatVector accumulator = FloatVector.zero(VECTOR_SPECIES);

        for(int x = 0; x < 32; x += 16)
        {
            accumulator = FloatVector.fromArray(VECTOR_SPECIES, mPattern, x)
                .fma(FloatVector.fromArray(VECTOR_SPECIES, mSymbols, mSymbolPointer + x), accumulator);
        }

        return accumulator.reduceLanes(VectorOperators.ADD);
    }
}
