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
    private static final int MEMBERS_OCTET = 9;
    private static final int RADIO = 1;
    private static final int TALKGROUP = 2;
    private final List<Member> mMembers;

    TalkgroupSetBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
        List<Member> members = new ArrayList<>();
        int offset = MEMBERS_OCTET;
        for(int i = 0; i < message.getInt(MEMBER_COUNT); i++)
        {
            int type = getOctet(message, offset++);
            long value = 0;
            int length = type == RADIO ? 6 : 2;
            for(int n = 0; n < length; n++)
            {
                value = (value << 8) | getOctet(message, offset + (type == RADIO ? n : length - 1 - n));
            }
            members.add(new Member(type, value));
            offset += length;
        }
        mMembers = List.copyOf(members);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        int size = getOctets(message);
        int offset = MEMBERS_OCTET;
        if(size < offset)
        {
            return false;
        }
        for(int i = 0; i < message.getInt(MEMBER_COUNT); i++)
        {
            if(offset >= size)
            {
                return false;
            }
            switch(getOctet(message, offset))
            {
                case RADIO -> offset += 7;
                case TALKGROUP -> offset += 3;
                default -> { return false; }
            }
        }
        return offset == size;
    }

    /** Raw octet following the sequence and flags. */
    public int getAttributes()
    {
        return getOctet(getMessage(), 5);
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
        return mMembers;
    }

    public List<Radio> getRadios()
    {
        return mMembers.stream().filter(member -> member.type() == RADIO).map(member ->
            new Radio((int)(member.value() >>> 32), (int)(member.value() >>> 16) & 0xFFFF,
                (int)member.value() & 0xFFFF)).toList();
    }

    public List<Integer> getTalkgroups()
    {
        return mMembers.stream().filter(member -> member.type() == TALKGROUP)
            .map(member -> (int)member.value()).toList();
    }

    @Override
    public String toString()
    {
        List<Radio> radios = getRadios();
        return "TALKGROUP SET " + getGroup() + " TALKGROUPS " + getTalkgroups() +
            (radios.isEmpty() ? "" : " RADIOS " + radios);
    }
}
