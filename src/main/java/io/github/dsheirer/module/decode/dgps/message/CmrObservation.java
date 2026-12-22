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

package io.github.dsheirer.module.decode.dgps.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;

/** Type 0x93 CMR observation header. Satellite measurements remain in the binary message. */
public class CmrObservation extends CmrMessage
{
    private static final IntField VERSION = IntField.length3(32);
    private static final IntField STATION = IntField.length5(35);
    private static final IntField SUBTYPE = IntField.length3(40);
    private static final IntField SATELLITES = IntField.length5(43);

    CmrObservation(BinaryMessage message)
    {
        super(message);
    }

    public int getVersion()
    {
        return mMessage.getInt(VERSION);
    }

    public int getStation()
    {
        return mMessage.getInt(STATION);
    }

    public int getSubtype()
    {
        return mMessage.getInt(SUBTYPE);
    }

    public int getSatelliteCount()
    {
        return mMessage.getInt(SATELLITES);
    }
}
