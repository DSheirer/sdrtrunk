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

package io.github.dsheirer.module.decode.nxdn.layer3.call;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.LICH;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;

/**
 * Short data call block for user data.
 */
public class ShortDataCallBlock extends UserData
{
    /**
     * Constructs an instance
     *
     * @param message   with binary data
     * @param timestamp for the message
     * @param type of message
     * @param ran value
     * @param lich info
     */
    public ShortDataCallBlock(CorrectedBinaryMessage message, long timestamp, NXDNMessageType type, int ran, LICH lich)
    {
        super(message, timestamp, type, ran, lich);
    }

    @Override
    public int getUserDataByteLength()
    {
        //Short data calls use UPCH or FACCH1 only.  The UPCH format is 16 octets with 14 bytes of user data: the full
        //inbound long CAC, or the 18-octet outbound CAC with the last 2 octets null.  FACCH1 carries 8 bytes.
        //See CAI para. 6.4.1.10
        return switch(getMessage().size())
        {
            case 128, 144 -> 14;
            default -> 8;
        };
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(getMessageType()).append(" PACKET FRAME:").append(getPacketFrameNumber());
        sb.append(" BLOCK NUMBER:").append(getBlockNumber());
        sb.append(" MSG:").append(getMessage().toHexString());
        return sb.toString();
    }
}
