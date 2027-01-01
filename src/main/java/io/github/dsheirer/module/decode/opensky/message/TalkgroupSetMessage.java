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

/** Group and control octet of the talkgroup set messages. */
public abstract class TalkgroupSetMessage extends Broadcast
{
    private static final FragmentedIntField GROUP = littleEndian16(16);

    protected TalkgroupSetMessage(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /** Identifies the set, as in the call header. */
    public int getGroup()
    {
        return getMessage().getInt(GROUP);
    }

    /** Complete control octet: the flags and the sequence number. */
    public int getControl()
    {
        return getOctet(getMessage(), 4);
    }

    /** Sequence number of the set, 0 to 31. */
    public int getSequence()
    {
        return getControl() & 0x1F;
    }

    /**
     * Upper three bits of the control octet.  The names are inferred.
     * @param type of set, which may be a patch or a simulselect.  It's set on DART, and clear on Centerpoint Energy.
     * @param unitType hasn't been observed in recordings.  It probably depends on the type of the set's members.
     * @param s is set in every set that has been observed, and its meaning is unknown
     */
    public record Flags(boolean type, boolean unitType, boolean s)
    {
    }

    public Flags getFlags()
    {
        int control = getControl();
        return new Flags((control & 0x80) != 0, (control & 0x40) != 0, (control & 0x20) != 0);
    }
}
