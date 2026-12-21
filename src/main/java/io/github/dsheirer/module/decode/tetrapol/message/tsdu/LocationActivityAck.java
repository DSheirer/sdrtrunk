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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * D_LOCATION_ACTIVITY_ACK: acknowledges a location activity (periodic presence) report with the radio status.
 */
public class LocationActivityAck extends Tsdu
{
    private static final IntField RT_STATUS = IntField.length8(8);

    /**
     * Constructs an instance
     */
    public LocationActivityAck(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    public int getRadioStatus()
    {
        return getIntSafe(RT_STATUS);
    }

    @Override
    public String toString()
    {
        return getTsduBuilder().append(" RT STATUS:").append(String.format("%02X", getRadioStatus())).toString();
    }
}
