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
import java.util.ArrayList;
import java.util.List;

/**
 * Message to a registered unit.  The sign off, after which the network disconnects the unit's data link, and the unit's
 * talkgroup sets are understood.
 */
public class ServiceMessage extends LinkMessage
{
    static final int OPCODE = 0x000B;
    static final int TAG_REGISTRATION = 0x67;
    static final int TAG_SERVICE = 0x68;
    /** Follows a registration accept */
    public static final int TYPE_REGISTERED = 0x9A;
    public static final int TYPE_SIGN_OFF = 0x9C;
    private static final int HEADER_OCTETS = 5;
    private static final IntField TAG = IntField.length8(16);
    private static final IntField LENGTH = IntField.length16(24);
    private static final IntField TYPE = IntField.length8(56);
    //Talkgroup sets, in the messages that have them
    private static final int TYPE_TALKGROUPS = 0x96;
    private static final IntField FORMAT = IntField.length8(48);
    private static final int FORMAT_TALKGROUP_SETS = 0x08;
    private static final IntField SET_COUNT = IntField.length8(128);
    private static final int SETS_OCTET = 17;
    private static final int SET_OCTETS = 10;
    private static final IntField SET_TAG = IntField.length16(0);
    private static final int TAG_SET = 0x8E0A;
    private static final IntField SET_GROUP = IntField.length16(16);
    private static final IntField SET_MEMBERS = IntField.range(48, 79);

    /**
     * Talkgroup set that a unit belongs to
     * @param group that identifies the set (see TalkgroupSetBroadcast)
     * @param members of the set, as a mask of positions in the unit's selected profile of up to 16 talkgroups, which isn't in the message
     */
    public record TalkgroupSet(int group, int members)
    {
    }

    ServiceMessage(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return message.size() > TYPE.end() && message.getInt(TAG) == TAG_SERVICE &&
            getOctets(message) == HEADER_OCTETS + message.getInt(LENGTH);
    }

    public int getType()
    {
        return getMessage().getInt(TYPE);
    }

    /**
     * Indicates that the network is ending the unit's registration
     */
    public boolean isSignOff()
    {
        return getType() == TYPE_SIGN_OFF;
    }

    /**
     * Talkgroup sets that have any of the unit's talkgroups, or an empty list
     */
    public List<TalkgroupSet> getTalkgroupSets()
    {
        List<TalkgroupSet> sets = new ArrayList<>();

        if(getType() == TYPE_TALKGROUPS && getMessage().getInt(FORMAT) == FORMAT_TALKGROUP_SETS &&
            getOctets(getMessage()) >= SETS_OCTET &&
            getOctets(getMessage()) == SETS_OCTET + SET_OCTETS * getMessage().getInt(SET_COUNT))
        {
            for(int octet = SETS_OCTET; octet < getOctets(getMessage()); octet += SET_OCTETS)
            {
                if(getMessage().getInt(SET_TAG, 8 * octet) == TAG_SET)
                {
                    sets.add(new TalkgroupSet(getMessage().getInt(SET_GROUP, 8 * octet),
                        getMessage().getInt(SET_MEMBERS, 8 * octet)));
                }
            }
        }

        return sets;
    }

    @Override
    public String toString()
    {
        if(isSignOff())
        {
            return "SIGN OFF";
        }

        List<TalkgroupSet> sets = getTalkgroupSets();
        return String.format("SERVICE MESSAGE TYPE:%02X", getType()) + (sets.isEmpty() ? "" :
            " TALKGROUP SETS " + sets.stream().map(TalkgroupSet::group).toList());
    }
}
