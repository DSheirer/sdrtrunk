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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyRadioIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkerAliasIdentifier;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyTalkgroupIdentifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Call header: a main packet with raw prefix 1110, sent in a call's timeslot before the voice packets, and repeated
 * after them.  Octets, as observed on the DART system:
 * <pre>
 *   0-1    group, most significant octet first (inferred: takes few values, eg 2101, shared by many units)
 *   2      zero
 *   3-9    unit alias, eight 7-bit characters, least significant bit first, padded with zeros
 *   10-14  unit ID, ten BCD digits
 *   15     0xF0
 * </pre>
 * @param group that is called
 * @param unitId ten digits
 * @param alias of the unit, or an empty string
 */
public record OpenSkyCallHeader(int group, String unitId, String alias)
{
    private static final int PREFIX = 0xE0;
    private static final int LENGTH = 16;
    private static final int ALIAS_OFFSET = 3;
    private static final int ALIAS_LENGTH = 8;
    private static final int UNIT_OFFSET = 10;
    private static final int UNIT_OCTETS = 5;
    private static final int TERMINATOR = 0xF0;

    /**
     * Parses a call header.
     * @param packet to parse, or null
     * @return call header, or null if the packet isn't one
     */
    static OpenSkyCallHeader parse(OpenSkyPacketCode.Result packet)
    {
        if(packet == null || !packet.valid() || (packet.packed()[0] & 0xF0) != PREFIX || packet.isAlternate())
        {
            return null;
        }

        byte[] data = OpenSkyScrambler.unmask(packet.packed(), LENGTH);

        if((data[LENGTH - 1] & 0xFF) != TERMINATOR)
        {
            return null;
        }

        StringBuilder unit = new StringBuilder();

        for(int x = UNIT_OFFSET; x < UNIT_OFFSET + UNIT_OCTETS; x++)
        {
            int high = (data[x] >>> 4) & 0xF;
            int low = data[x] & 0xF;

            if(high > 9 || low > 9)
            {
                return null;
            }

            unit.append(high).append(low);
        }

        return new OpenSkyCallHeader((data[0] & 0xFF) << 8 | (data[1] & 0xFF), unit.toString(), alias(data));
    }

    private static String alias(byte[] data)
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < ALIAS_LENGTH; x++)
        {
            int character = 0;

            for(int y = 0; y < 7; y++)
            {
                int bit = 7 * x + y;
                character |= ((data[ALIAS_OFFSET + bit / 8] >>> (bit % 8)) & 1) << y;
            }

            if(character == 0)
            {
                break;
            }

            if(character < 0x20 || character == 0x7F)
            {
                return "";
            }

            sb.append((char)character);
        }

        return sb.toString().trim();
    }

    /** Calling radio */
    public OpenSkyRadioIdentifier radio()
    {
        return OpenSkyRadioIdentifier.createFrom(unitId);
    }

    /** Unit ID in the region-agency-unit form, eg 214-200-0376. */
    public String formattedUnitId()
    {
        return radio().toString();
    }

    /** Called group, calling unit, and the unit's alias when there is one. */
    public List<Identifier> identifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();
        identifiers.add(new OpenSkyTalkgroupIdentifier(group));
        identifiers.add(radio());

        if(!alias.isEmpty())
        {
            identifiers.add(new OpenSkyTalkerAliasIdentifier(alias));
        }

        return identifiers;
    }

    @Override
    public String toString()
    {
        return "CALL TO:" + group + " FROM:" + formattedUnitId() + (alias.isEmpty() ? "" : " " + alias);
    }
}
