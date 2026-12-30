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

    /** Upper three bits of the control octet. Their meanings are unknown. */
    public record Flags(boolean bit7, boolean bit6, boolean bit5)
    {
    }

    public Flags getFlags()
    {
        int control = getControl();
        return new Flags((control & 0x80) != 0, (control & 0x40) != 0, (control & 0x20) != 0);
    }
}
