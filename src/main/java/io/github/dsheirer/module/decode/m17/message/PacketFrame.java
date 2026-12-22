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

package io.github.dsheirer.module.decode.m17.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Packet frame: up to 25 bytes of a packet
 */
public class PacketFrame extends M17Message
{
    public static final int MAXIMUM_LENGTH_BYTES = 25;
    private static final int CHUNK_LENGTH = MAXIMUM_LENGTH_BYTES * 8;
    private static final int COUNTER = CHUNK_LENGTH + 1;

    /**
     * Constructs an instance
     * @param message with 206 bits
     * @param timestamp of the frame
     * @param valid true if the frame passed the error checks
     */
    public PacketFrame(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.PACKET_FRAME;
    }

    /**
     * Indicates if this is the final frame of the packet
     */
    public boolean isFinal()
    {
        return getMessage().get(CHUNK_LENGTH);
    }

    /**
     * Frame number, or the count of bytes used in the final frame.
     */
    public int getCounter()
    {
        return getMessage().getInt(COUNTER, COUNTER + 4);
    }

    /**
     * Packet bytes from this frame
     */
    public byte[] getData()
    {
        byte[] data = getMessage().getSubMessage(0, CHUNK_LENGTH).getBytes();
        int length = isFinal() ? Math.min(getCounter(), MAXIMUM_LENGTH_BYTES) : MAXIMUM_LENGTH_BYTES;
        return java.util.Arrays.copyOf(data, length);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("PACKET FRAME ").append(isFinal() ? "FINAL BYTES:" : "NUMBER:").append(getCounter());
        sb.append(" ").append(getMessage().getSubMessage(0, CHUNK_LENGTH).toHexString());
        return sb.toString();
    }
}
