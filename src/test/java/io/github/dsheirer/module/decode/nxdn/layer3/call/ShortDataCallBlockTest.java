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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.LICH;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNLayer3Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageFactory;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;
import org.junit.jupiter.api.Test;

/**
 * Short data call user data length by carrier: 2 header octets (type, packet frame and block number) and then user
 * data.  Short data calls use UPCH and FACCH1 only: the 16-octet UPCH format carries 14 bytes, as the full inbound long
 * CAC or as the outbound CAC with its last 2 octets null, and FACCH1 carries 8 bytes.
 */
public class ShortDataCallBlockTest
{
    private static ShortDataCallBlock block(int size, NXDNMessageType type, LICH lich)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(size);
        message.load(2, 6, 57);   //SDCALL_REQ user data
        message.load(8, 4, 5);    //Packet frame number
        message.load(12, 4, 3);   //Block number
        for(int x = 16; x < size; x += 3)
        {
            message.set(x);
        }
        NXDNLayer3Message layer3 = NXDNMessageFactory.get(type, message, 0, 0, lich);
        ShortDataCallBlock block = assertInstanceOf(ShortDataCallBlock.class, layer3);
        assertEquals(type, block.getMessageType());
        assertEquals(5, block.getPacketFrameNumber());
        assertEquals(3, block.getBlockNumber());
        return block;
    }

    @Test
    void userDataLength()
    {
        ShortDataCallBlock inbound = block(128, NXDNMessageType.CONTROL_IN_57_CC_SHORT_DATA_CALL_REQUEST_USER_DATA,
                LICH.RCCH_INBOUND_SINGLE_CAC_LONG);
        assertEquals(14, inbound.getUserDataByteLength());
        assertEquals(inbound.getMessage().getSubMessage(16, 128).toHexString(), inbound.getUserData().toHexString());

        ShortDataCallBlock outbound = block(144, NXDNMessageType.CONTROL_OUT_57_CC_SHORT_DATA_CALL_REQUEST_USER_DATA,
                LICH.RCCH_OUTBOUND_SINGLE_CAC_NORMAL);
        assertEquals(14, outbound.getUserDataByteLength());
        assertEquals(outbound.getMessage().getSubMessage(16, 128).toHexString(), outbound.getUserData().toHexString());

        ShortDataCallBlock facch1 = block(96, NXDNMessageType.TRAFFIC_OUT_57_CC_SHORT_DATA_CALL_BLOCK,
                LICH.RTCH_OUTBOUND_SINGLE_FACCH1_FACCH1);
        assertEquals(8, facch1.getUserDataByteLength());
        assertEquals(facch1.getMessage().getSubMessage(16, 80).toHexString(), facch1.getUserData().toHexString());
    }
}
