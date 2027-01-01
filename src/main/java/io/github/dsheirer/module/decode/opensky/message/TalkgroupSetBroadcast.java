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
import io.github.dsheirer.bits.LongField;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Talkgroup set: a group that calls can be addressed to, and the talkgroups that receive those calls.  Sites with sets send
 * one of them every five seconds.  The set of DART has talkgroups 2101 and 2113, and Centerpoint Energy addresses its calls
 * to sets.
 */
public class TalkgroupSetBroadcast extends TalkgroupSetMessage
{
    private static final FragmentedIntField PARAMETER = littleEndian16(48);
    private static final IntField MEMBER_COUNT = IntField.length8(64);
    private static final IntField ATTRIBUTES = IntField.length8(40);
    private static final int MEMBERS_OCTET = 9;
    private static final int RADIO = 1;
    private static final int TALKGROUP = 2;
    private static final int RADIO_OCTETS = 7;
    private static final int TALKGROUP_OCTETS = 3;
    //Relative to the member
    private static final IntField MEMBER_TYPE = IntField.length8(0);
    private static final LongField MEMBER_RADIO = LongField.range(8, 55);
    private static final FragmentedIntField MEMBER_TALKGROUP = littleEndian16(8);

    TalkgroupSetBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int size = getOctets(message);
        int octet = MEMBERS_OCTET;

        if(size < octet)
        {
            return false;
        }

        for(int x = 0; x < message.getInt(MEMBER_COUNT); x++)
        {
            if(octet >= size)
            {
                return false;
            }

            int type = message.getInt(MEMBER_TYPE, 8 * octet);

            if(type != RADIO && type != TALKGROUP)
            {
                return false;
            }

            octet += getMemberOctets(type);
        }

        return octet == size;
    }

    private static int getMemberOctets(int type)
    {
        return type == RADIO ? RADIO_OCTETS : TALKGROUP_OCTETS;
    }

    /** Raw octet following the sequence and flags. */
    public int getAttributes()
    {
        return getMessage().getInt(ATTRIBUTES);
    }

    /** Little-endian word preceding the member count. Its meaning is unresolved. */
    public int getRawParameter()
    {
        return getMessage().getInt(PARAMETER);
    }

    /** Type 1 has three big-endian unit ID components. Type 2 has a little-endian talkgroup. */
    public record Member(int type, long value)
    {
    }

    public record Radio(int region, int agency, int unit)
    {
        @Override
        public String toString()
        {
            return String.format(Locale.ROOT, "%03d-%03d-%04d", region, agency, unit);
        }
    }

    public List<Member> getMembers()
    {
        List<Member> members = new ArrayList<>();
        int offset = 8 * MEMBERS_OCTET;

        for(int x = 0; x < getMessage().getInt(MEMBER_COUNT); x++)
        {
            int type = getMessage().getInt(MEMBER_TYPE, offset);
            members.add(new Member(type, type == RADIO ? getMessage().getLong(MEMBER_RADIO, offset) :
                getMessage().getInt(MEMBER_TALKGROUP, offset)));
            offset += 8 * getMemberOctets(type);
        }

        return members;
    }

    public List<Radio> getRadios()
    {
        return getMembers().stream().filter(member -> member.type() == RADIO).map(member ->
            new Radio((int)(member.value() >>> 32), (int)(member.value() >>> 16) & 0xFFFF,
                (int)member.value() & 0xFFFF)).toList();
    }

    public List<Integer> getTalkgroups()
    {
        return getMembers().stream().filter(member -> member.type() == TALKGROUP)
            .map(member -> (int)member.value()).toList();
    }

    @Override
    public String toString()
    {
        List<Radio> radios = getRadios();
        Flags flags = getFlags();
        return "TALKGROUP SET " + getGroup() + " SEQUENCE:" + getSequence() + " TYPE:" + (flags.type() ? 1 : 0) +
            (flags.unitType() ? " UNIT TYPE:1" : "") + " TALKGROUPS " + getTalkgroups() +
            (radios.isEmpty() ? "" : " RADIOS " + radios);
    }
}
