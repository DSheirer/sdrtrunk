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

package io.github.dsheirer.module.decode.aprs.sync;

/**
 * Scalar soft sync detector
 */
public class APRSSoftSyncDetectorScalar extends APRSSoftSyncDetector
{
    private static final float[] PATTERN = getPattern(SYNC_LENGTH);

    @Override
    public float calculate()
    {
        float score = 0;

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            score += PATTERN[x] * mSymbols[mSymbolPointer + x];
        }

        return score;
    }
}
