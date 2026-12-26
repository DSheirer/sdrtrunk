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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * Guard maintenance message (MT = 4 on a BS downlink with MI_TYPE = 1, clause 5.2.5.3): controls the PTT of radios on a busy channel.
 */
public class GuardMessage extends HeaderMessage
{
    private static final IntField GUARD_KIND = IntField.length4(68);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public GuardMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.GUARD;
    }

    /**
     * Guard kind (clause 5.5.16)
     */
    public String getGuardKind()
    {
        return switch(getMessage().getInt(GUARD_KIND))
        {
            case 0 -> "DISABLE PTT";
            case 1 -> "ENABLE PTT";
            case 2 -> "ILLEGALLY PARKED - CLEAR DOWN";
            default -> "RESERVED " + getMessage().getInt(GUARD_KIND);
        };
    }

    @Override
    public String toString()
    {
        return getHeaderBuilder().append(" GUARD:").append(getGuardKind()).toString();
    }
}
