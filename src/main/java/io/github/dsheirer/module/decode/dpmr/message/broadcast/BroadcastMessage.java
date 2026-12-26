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

package io.github.dsheirer.module.decode.dpmr.message.broadcast;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.MessageFrame;
import java.util.Collections;
import java.util.List;

/**
 * Broadcast message (MT = 11, clause 5.2.13) transmitted by a BS.  The broadcast type is the MI_TYPE, which is in the
 * same position (bits 61 - 63) as the standard header layout.
 */
public abstract class BroadcastMessage extends MessageFrame
{
    public static final int TYPE_ALOHA = 0;
    public static final int TYPE_ANNOUNCEMENT = 1;
    public static final int TYPE_MOVE = 2;
    public static final int TYPE_GOTO_CHANNEL = 3;
    public static final int TYPE_AMBIENCE_LISTENING = 4;
    private static final IntField BROADCAST_TYPE = IntField.length3(61);

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    protected BroadcastMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    /**
     * Broadcast type (MI_TYPE) field value from the message.
     */
    public static int getBroadcastType(CorrectedBinaryMessage message)
    {
        return message.getInt(BROADCAST_TYPE);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
