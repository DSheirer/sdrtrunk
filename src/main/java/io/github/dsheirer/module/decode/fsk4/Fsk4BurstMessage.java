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

package io.github.dsheirer.module.decode.fsk4;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;

/**
 * Physical layer only. Store the four frequency levels in ascending order as 00, 01, 10, 11.
 * This representation does not assume a particular transmitted bit mapping or error correction code.
 */
public class Fsk4BurstMessage implements IMessage
{
    public static final String NAME = "4FSK 9600 (50-symbol blocks)";
    static final int SYMBOLS = 50;
    private static final IntField LEVEL = IntField.length2(0);
    private final BinaryMessage mLevels;
    private final long mTimestamp;
    private final int mMarkers;

    Fsk4BurstMessage(BinaryMessage levels, long timestamp)
    {
        mLevels = levels;
        mTimestamp = timestamp;
        int markers = 0;
        for(int block = 0; block < getBlockCount(); block++)
        {
            //The last symbol of each observed block has positive deviation.
            if(mLevels.get((block + 1) * SYMBOLS * 2 - 2))
            {
                markers++;
            }
        }
        mMarkers = markers;
    }

    public int getBlockCount()
    {
        return mLevels.size() / (SYMBOLS * 2);
    }

    public int getLevel(int symbol)
    {
        if(symbol < 0 || symbol >= mLevels.size() / 2)
        {
            throw new IndexOutOfBoundsException(symbol);
        }
        return mLevels.getInt(LEVEL, symbol * 2);
    }

    public BinaryMessage getLevels()
    {
        return mLevels;
    }

    /** Structural check only. No payload checksum or station fields have been established. */
    @Override
    public boolean isValid()
    {
        return getBlockCount() >= 40 && mMarkers * 4 >= getBlockCount() * 3;
    }

    @Override
    public long getTimestamp()
    {
        return mTimestamp;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.FSK4_9600;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of();
    }

    @Override
    public String toString()
    {
        return NAME + " " + getBlockCount() + " blocks, " + mMarkers + " markers, unverified payload";
    }
}
