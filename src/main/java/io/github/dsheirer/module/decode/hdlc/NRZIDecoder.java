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

package io.github.dsheirer.module.decode.hdlc;

/**
 * Non-return-to-zero inverted (NRZI) line decoder, as used with HDLC: a change of level is a zero and no change is a
 * one, so the decoder doesn't depend on the polarity of the demodulated signal.
 */
public class NRZIDecoder
{
    private final int mDelay;
    private int mLevels;

    /**
     * Constructs an instance that compares consecutive symbols
     */
    public NRZIDecoder()
    {
        this(1);
    }

    /**
     * Constructs an instance
     * @param delay in symbols, 1 - 31, between the two levels that are compared
     */
    public NRZIDecoder(int delay)
    {
        if(delay < 1 || delay > 31)
        {
            throw new IllegalArgumentException("Delay must be 1 - 31 symbols: " + delay);
        }

        mDelay = delay;
    }

    /**
     * Decodes a symbol
     * @param level of the symbol
     * @return decoded bit
     */
    public boolean decode(boolean level)
    {
        boolean previous = ((mLevels >>> (mDelay - 1)) & 1) == 1;
        mLevels = (mLevels << 1) | (level ? 1 : 0);
        return level == previous;
    }

    /**
     * Clears the previous levels
     */
    public void reset()
    {
        mLevels = 0;
    }
}
