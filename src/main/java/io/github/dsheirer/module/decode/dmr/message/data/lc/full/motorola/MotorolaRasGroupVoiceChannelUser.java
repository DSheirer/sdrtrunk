/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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

package io.github.dsheirer.module.decode.dmr.message.data.lc.full.motorola;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Motorola RAS Group Voice Channel User (FLCO 32 / 0x20).  This is the group voice channel user (FLCO 0) with the 0x20
 * opcode bit set, in the same layout: 24-bit talkgroup and 24-bit source radio.  The bit marks an embedded link control
 * from a site with restricted access (RAS) enabled, whose checksum is calculated with the site's private data.  In the
 * call observed, the voice header carried FLCO 0 with the same IDs.  Capacity Max more often uses the 0x10 bit
 * (FLCO 16).
 *
 * See issue #2895 and Motorola patent US20130288643A1.
 */
public class MotorolaRasGroupVoiceChannelUser extends MotorolaGroupVoiceChannelUser
{
    /**
     * Constructs an instance.
     *
     * @param message for the link control payload
     */
    public MotorolaRasGroupVoiceChannelUser(CorrectedBinaryMessage message, long timestamp, int timeslot)
    {
        super(message, timestamp, timeslot);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(!isValid())
        {
            sb.append("[CRC-ERROR] ");
        }

        if(isProtectFlagSet())
        {
            sb.append("PROTECT-FLAG ");
        }

        if(isReservedBitSet())
        {
            sb.append("RESERVED-BIT ");
        }

        sb.append("FLC MOTOROLA RAS GROUP VOICE CHANNEL USER");
        sb.append(" FM:").append(getRadio());
        sb.append(" TO:").append(getTalkgroup());
        sb.append(" ").append(getServiceOptions());
        sb.append(" MSG:").append(getMessage().toHexString());
        return sb.toString();
    }
}
