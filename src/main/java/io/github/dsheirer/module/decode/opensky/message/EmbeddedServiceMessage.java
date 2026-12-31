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

/**
 * Service message inside another message, such as the network acknowledge in some registration accepts.  It extends to the
 * end of the message that contains it.
 */
public final class EmbeddedServiceMessage extends ServicePayload
{
    private static final int MINIMUM_OCTETS = 4;

    /**
     * Constructs an instance
     * @param message that contains the service message
     * @param offset to the first bit of the 49 service octet
     */
    EmbeddedServiceMessage(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    boolean isValid()
    {
        return getServiceOctets() >= MINIMUM_OCTETS && getServiceType() != ServiceType.UNKNOWN;
    }

    @Override
    public String toString()
    {
        return getServiceType() + (getProfilePositions() >= 0 ? " POSITIONS:%04X".formatted(getProfilePositions()) : "") +
            describeService();
    }
}
