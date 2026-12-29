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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.List;

/**
 * Talkgroup set: a group that calls can be addressed to, and the talkgroups that receive those calls.  Sites with sets send
 * one of them every five seconds.  The set of DART has talkgroups 2101 and 2113, and Centerpoint Energy addresses its calls
 * to sets.
 */
public class TalkgroupSetBroadcast extends Broadcast
{
    static final int OPCODE = 0x28;
    private static final FragmentedIntField GROUP = littleEndian16(16);
    //Octets 4 to 7 have an index for the set, that is also in the service message, and constants
    private static final IntField TALKGROUP_COUNT = IntField.length8(64);
    private static final int TALKGROUPS_OCTET = 9;
    //Each talkgroup has a type octet, which is always 2, and then the value
    private static final int TALKGROUP_OCTETS = 3;
    private static final FragmentedIntField TALKGROUP = littleEndian16(80);

    TalkgroupSetBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) >= TALKGROUPS_OCTET &&
            getOctets(message) == TALKGROUPS_OCTET + TALKGROUP_OCTETS * message.getInt(TALKGROUP_COUNT);
    }

    /**
     * Group that identifies the set, as in a call header
     */
    public int getGroup()
    {
        return getMessage().getInt(GROUP);
    }

    /**
     * Talkgroups in the set
     */
    public List<Integer> getTalkgroups()
    {
        List<Integer> talkgroups = new ArrayList<>();

        for(int x = 0; x < getMessage().getInt(TALKGROUP_COUNT); x++)
        {
            talkgroups.add(getMessage().getInt(TALKGROUP, 8 * TALKGROUP_OCTETS * x));
        }

        return talkgroups;
    }

    @Override
    public String toString()
    {
        return "TALKGROUP SET " + getGroup() + " TALKGROUPS " + getTalkgroups();
    }
}
