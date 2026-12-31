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

/**
 * Tags of the records in a presence message.  The types are candidates, since this message hasn't been observed in
 * recordings.  The purpose of the records that are named by their tag is unknown.
 */
public enum PresenceRecordType
{
    PROFILE_DEFINITION(0x02),
    TAG_05(0x05),
    POSITIONS(0x06),
    GROUP_DEFINITION(0x07),
    TAG_08(0x08),
    PROFILE_TABLE(0x09),
    PARAMETERS(0x0A),
    TEXT_LIST(0x0B),
    ADDRESSED_GROUP_DEFINITION(0x0D),
    TAG_0E(0x0E),
    UNKNOWN(-1);

    private final int mTag;

    PresenceRecordType(int tag)
    {
        mTag = tag;
    }

    public static PresenceRecordType fromValue(int tag)
    {
        for(PresenceRecordType type: values())
        {
            if(type.mTag == tag && type != UNKNOWN)
            {
                return type;
            }
        }

        return UNKNOWN;
    }
}
