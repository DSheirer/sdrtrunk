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
import java.util.Optional;

/**
 * Assigns a temporary equipment identifier (TEI) to a unit.  The unit then acknowledges with a UA frame that has the TEI.
 */
public class TeiAssignment extends LinkMessage
{
    //48-bit equipment identifier, as in CDPD.  All DART units have the prefix A401.
    private static final IntField EQUIPMENT_PREFIX = IntField.length16(16);
    private static final IntField EQUIPMENT_ID = IntField.range(32, 63);
    private static final int TEI_OCTET = 8;

    TeiAssignment(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getTeiLength(message, TEI_OCTET) > 0;
    }

    /**
     * Permanent identifier of the unit's radio, 12 hexadecimal digits
     */
    public String getEquipmentId()
    {
        return getMessage().getHex(EQUIPMENT_PREFIX) + getMessage().getHex(EQUIPMENT_ID);
    }

    public int getTei()
    {
        return getTei(getMessage(), TEI_OCTET);
    }

    /**
     * Raw parameters following the TEI, including fields with unknown meanings.
     */
    public String getParameters()
    {
        int start = TEI_OCTET + getTeiLength(getMessage(), TEI_OCTET);
        return start < getOctets(getMessage()) ? getMessage().getSubMessage(8 * start, getMessage().size()).toHexString() : "";
    }

    /** Raw values of the data link timers (T) and counters (N), with their names in the data link protocol. */
    public record LinkParameters(int t200, int n200, int t203, int n204, int t205)
    {
    }

    /** The first three octets after the variable-length TEI precede the five named fields. */
    public Optional<LinkParameters> getLinkParameters()
    {
        int start = TEI_OCTET + getTeiLength(getMessage(), TEI_OCTET);
        if(getOctets(getMessage()) < start + 10)
        {
            return Optional.empty();
        }

        int t200 = (getOctet(getMessage(), start + 3) << 8) | getOctet(getMessage(), start + 4);
        int t203 = (getOctet(getMessage(), start + 6) << 8) | getOctet(getMessage(), start + 7);
        return Optional.of(new LinkParameters(t200, getOctet(getMessage(), start + 5), t203,
            getOctet(getMessage(), start + 8), getOctet(getMessage(), start + 9)));
    }

    @Override
    public String toString()
    {
        return "ASSIGN TEI:" + getTei() + " EQUIPMENT:" + getEquipmentId();
    }
}
