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

package io.github.dsheirer.module.decode.dstar;

/**
 * D-STAR 24-bit sync patterns, in transmitted bit order.  A receiver can demodulate either polarity, so each pattern is
 * also matched inverted.
 */
public enum DSTARSyncPattern
{
    /**
     * End of the bit sync (dotting) followed by the 15-bit frame sync.  The radio header follows it.
     */
    FRAME(0x557650),

    /**
     * Data sync, sent in place of the slow data of the first voice frame and each 21st voice frame after it.
     */
    DATA(0xAAB468);

    public static final int LENGTH = 24;
    private static final int MASK = 0xFFFFFF;
    private final int mPattern;

    DSTARSyncPattern(int pattern)
    {
        mPattern = pattern;
    }

    /**
     * Pattern value
     */
    public int getPattern()
    {
        return mPattern;
    }

    /**
     * Counts the bit errors between the most recent 24 bits and this pattern.
     * @param bits with the most recent bit in the least significant position
     * @param inverted to match the inverted pattern
     * @return bit error count
     */
    public int getBitErrors(long bits, boolean inverted)
    {
        int errors = Integer.bitCount(((int)bits ^ mPattern) & MASK);
        return inverted ? LENGTH - errors : errors;
    }
}
