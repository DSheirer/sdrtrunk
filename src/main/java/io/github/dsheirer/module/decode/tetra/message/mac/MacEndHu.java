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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Uplink MAC-END-HU PDU: final fragment sent in a reserved subslot
 */
public class MacEndHu extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 1;
    private static final int CAPACITY_REQUEST = 2;
    private static final IntField LENGTH_OR_RESERVATION = IntField.range(3, 6);

    public MacEndHu(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    /**
     * Length indication, or -1 when a reservation requirement is sent instead
     */
    public int getLengthIndication()
    {
        return !getMessage().get(CAPACITY_REQUEST) ? getInt(LENGTH_OR_RESERVATION) : -1;
    }

    public int getReservationRequirement()
    {
        return getMessage().get(CAPACITY_REQUEST) ? getInt(LENGTH_OR_RESERVATION) : -1;
    }

    @Override
    public int getPduLength()
    {
        return getLengthIndication() > 0 ? Math.min(getLengthIndication() * 8, length()) : length();
    }

    @Override
    public int getTmSduStart()
    {
        return 7;
    }

    @Override
    public String getPduName()
    {
        return "MAC-END-HU";
    }
}
