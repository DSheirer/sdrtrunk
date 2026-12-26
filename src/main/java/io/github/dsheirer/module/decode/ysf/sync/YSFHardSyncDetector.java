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

import io.github.dsheirer.dsp.symbol.Dibit;

/**
 * Hard (dibit decision) sync detector for processing demodulated bit stream (.bits) recordings.
 */
public class YSFHardSyncDetector extends YSFSyncDetector
{
    private static final int MAXIMUM_BIT_ERRORS = 4;
    private long mValue;

    /**
     * Process the dibit
     * @return true if the most recent 20 dibits match the sync pattern within the bit error threshold.
     */
    public boolean process(Dibit dibit)
    {
        mValue = ((mValue << 2) & getMask()) + dibit.getValue();
        return Long.bitCount(mValue ^ getPattern()) <= MAXIMUM_BIT_ERRORS;
    }
}
