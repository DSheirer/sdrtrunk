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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * AX.25 address: six characters, each shifted left by one bit, followed by an octet with the secondary station
 * identifier (SSID) and flags.
 */
public class AX25Address
{
    /**
     * Address length in bits
     */
    public static final int LENGTH = 56;

    private static final IntField[] CHARACTERS = {IntField.length7(0), IntField.length7(8), IntField.length7(16),
        IntField.length7(24), IntField.length7(32), IntField.length7(40)};
    private static final int COMMAND_OR_REPEATED_FLAG = 48;
    private static final IntField SSID = IntField.length4(51);
    private static final int LAST_ADDRESS_FLAG = 55;

    private final BinaryMessage mMessage;
    private final int mOffset;

    /**
     * Constructs an instance
     * @param message containing the address
     * @param offset to the first bit of the address
     */
    public AX25Address(BinaryMessage message, int offset)
    {
        mMessage = message;
        mOffset = offset;
    }

    /**
     * Callsign without the SSID
     */
    public String getCallsign()
    {
        StringBuilder sb = new StringBuilder();

        for(IntField character : CHARACTERS)
        {
            sb.append((char)mMessage.getInt(character, mOffset));
        }

        return sb.toString().trim();
    }

    /**
     * Secondary station identifier, 0 - 15
     */
    public int getSSID()
    {
        return mMessage.getInt(SSID, mOffset);
    }

    /**
     * Destination and source addresses: the command/response flag.
     */
    public boolean isCommand()
    {
        return mMessage.get(mOffset + COMMAND_OR_REPEATED_FLAG);
    }

    /**
     * Repeater addresses: indicates if the repeater has repeated the frame.
     */
    public boolean isRepeated()
    {
        return mMessage.get(mOffset + COMMAND_OR_REPEATED_FLAG);
    }

    /**
     * Indicates if this is the last address of the frame
     */
    public boolean isLast()
    {
        return mMessage.get(mOffset + LAST_ADDRESS_FLAG);
    }

    /**
     * Writes an address to a message
     * @param message to write to
     * @param offset to the first bit of the address
     * @param callsign of up to six characters
     * @param ssid 0 - 15
     * @param repeated flag
     * @param last address flag
     */
    public static void write(BinaryMessage message, int offset, String callsign, int ssid, boolean repeated, boolean last)
    {
        for(int x = 0; x < CHARACTERS.length; x++)
        {
            int start = offset + CHARACTERS[x].start();
            message.setInt(x < callsign.length() ? callsign.charAt(x) & 0x7F : ' ', IntField.length7(start));
        }

        message.set(offset + COMMAND_OR_REPEATED_FLAG, repeated);
        message.setInt(ssid, IntField.length4(offset + SSID.start()));
        message.set(offset + LAST_ADDRESS_FLAG, last);
    }

    /**
     * Callsign, with the SSID when it isn't zero
     */
    @Override
    public String toString()
    {
        return getSSID() > 0 ? getCallsign() + "-" + getSSID() : getCallsign();
    }
}
