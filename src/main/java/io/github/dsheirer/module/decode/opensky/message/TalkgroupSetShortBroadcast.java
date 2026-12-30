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
 * Removal of a specific talkgroup set revision.  Confirmed with recordings of
 * Centerpoint Energy from December 2026: each removal had the group and sequence of a set that the site was sending, and
 * the site didn't send that set again.  Each channel sends the removal once.
 * A short message carries no member list and must never create a set.
 */
public final class TalkgroupSetShortBroadcast extends TalkgroupSetMessage
{
    TalkgroupSetShortBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) == 5;
    }

    /** Indicates that this removes the set: the group and the sequence number match, and the flags aren't compared. */
    public boolean matches(TalkgroupSetBroadcast set)
    {
        return set != null && set.getGroup() == getGroup() && set.getSequence() == getSequence();
    }

    @Override
    public String toString()
    {
        return String.format("TALKGROUP SET REMOVAL GROUP:%d SEQUENCE:%d CONTROL:%02X", getGroup(), getSequence(), getControl());
    }
}
