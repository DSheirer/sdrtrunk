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

package io.github.dsheirer.module.decode.tetrapol.message.link;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;

/**
 * HDLC stuffing frame (PAS 0001-3-3 7.4.1.9): a UI frame addressed to no station with a 40-bit pseudo-random stuffing
 * pattern in place of the information and FCS.
 */
public class StuffingFrame extends HdlcFrame
{
    private final int mPatternIndex;

    /**
     * Constructs an instance
     * @param patternIndex of the stuffing pattern
     */
    public StuffingFrame(CorrectedBinaryMessage message, long timestamp, int patternIndex)
    {
        super(message, timestamp, true);
        mPatternIndex = patternIndex;
    }

    /**
     * Index (rotation) of the stuffing pattern
     */
    public int getPatternIndex()
    {
        return mPatternIndex;
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.STUFFING;
    }

    @Override
    public String toString()
    {
        return getChannelLabel() + "STUFFING PATTERN:" + mPatternIndex;
    }
}
