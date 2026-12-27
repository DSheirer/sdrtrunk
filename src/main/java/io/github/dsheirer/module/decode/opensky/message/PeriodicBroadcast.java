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
import io.github.dsheirer.bits.IntField;

/**
 * Broadcast that sites sent every five seconds in 2024 and 2025, and not in 2020.  Its content is the same on all sites
 * in each year's recordings, and the fields aren't known.
 */
public class PeriodicBroadcast extends OpenSkyBroadcast
{
    static final int OPCODE = 0x28;
    private static final int OCTETS = 15;
    //Differs between 2024 (472BB380) and 2025 (562BBE80)
    private static final IntField VALUE = IntField.range(16, 47);

    PeriodicBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) == OCTETS;
    }

    /**
     * Only field that has changed, in hexadecimal
     */
    public String getValue()
    {
        return getMessage().getHex(VALUE);
    }

    @Override
    public String toString()
    {
        return "PERIODIC BROADCAST " + getValue();
    }
}
