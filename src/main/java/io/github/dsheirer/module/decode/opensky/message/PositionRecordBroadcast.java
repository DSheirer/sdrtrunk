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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/** Candidate position record, in broadcast 0x22. */
public final class PositionRecordBroadcast extends Broadcast
{
    private final PositionRecord mRecord;

    PositionRecordBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
        mRecord = new PositionRecord(message.getBytes(), 2);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) == 2 + PositionRecord.LENGTH;
    }

    public PositionRecord getPositionRecord()
    {
        return mRecord;
    }

    @Override
    public String toString()
    {
        return "POSITION RECORD" + mRecord.describe(true, false) + " RAW:" + getMessage().toHexString();
    }
}
