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
 * Presence records 05, 08 and 0E, where only the length is identified
 */
public final class UnidentifiedPresenceRecord extends PresenceRecord
{
    private static final IntField PREFIX = IntField.length16(8);
    private static final int SHORT_OCTETS = 3;
    //Record 0E has the same body as record 08, after the prefix
    private static final int BODY_OCTET = 1;
    private static final int PREFIX_BODY_OCTET = 3;
    private static final int BODY_HEADER_OCTETS = 5;
    private static final IntField BODY_NUMBER = IntField.length16(0);
    private static final IntField BODY_LENGTH = IntField.length16(24);

    UnidentifiedPresenceRecord(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return (!hasPrefix() || getAvailableOctets() >= SHORT_OCTETS) &&
            (!hasBody() || getAvailableOctets() >= getBodyOctet() + BODY_HEADER_OCTETS) &&
            getAvailableOctets() >= getOctets();
    }

    private boolean hasPrefix()
    {
        return PresenceRecordType.fromValue(getTag()) != PresenceRecordType.TAG_08;
    }

    private boolean hasBody()
    {
        return switch(PresenceRecordType.fromValue(getTag()))
        {
            case TAG_08 -> true;
            case TAG_0E -> getInt(PREFIX) != 0;
            default -> false;
        };
    }

    private int getBodyOctet()
    {
        return hasPrefix() ? PREFIX_BODY_OCTET : BODY_OCTET;
    }

    @Override
    int getOctets()
    {
        if(!hasBody())
        {
            return SHORT_OCTETS;
        }

        int offset = 8 * getBodyOctet();
        return getBodyOctet() + BODY_HEADER_OCTETS +
            (getInt(BODY_NUMBER, offset) == 0 ? 0 : getInt(BODY_LENGTH, offset));
    }
}
