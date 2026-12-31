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
package io.github.dsheirer.module.decode.nxdn.layer3.data;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer2.LICH;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNLayer3Message;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageFactory;
import io.github.dsheirer.module.decode.nxdn.layer3.NXDNMessageType;
import io.github.dsheirer.module.decode.nxdn.layer3.call.ShortDataCallBlock;
import io.github.dsheirer.module.decode.nxdn.layer3.call.ShortDataCallRequestHeader;
import org.junit.jupiter.api.Test;

/**
 * Packet sequence assembly reassembly edge cases.
 */
public class PacketSequenceAssemblyTest
{
    /**
     * A corrupt header can declare a single-block short data packet with a pad octet count larger than the eight user
     * octets of a FACCH1 block.  The reassembled message octet count then goes negative, and before the guard it threw
     * a NegativeArraySizeException while allocating the payload.  The packet must now assemble as invalid instead.
     */
    @Test
    void padCountLargerThanPayloadDoesNotThrow()
    {
        //Short data call request header (FACCH1).  Packet information starts at octet 8 (bit 64): block count is the
        //four bits at bit 68 (left at zero, so one block completes the sequence) and the pad octet count is the five
        //bits at bit 72.  A pad count of 20 exceeds the eight user octets of the single FACCH1 data block.
        CorrectedBinaryMessage headerMessage = new CorrectedBinaryMessage(256);
        headerMessage.load(72, 5, 20); //Pad octet count = 20

        NXDNLayer3Message header = NXDNMessageFactory.get(
                NXDNMessageType.TRAFFIC_OUT_56_CC_SHORT_DATA_CALL_REQUEST_HEADER, headerMessage, 0, 0,
                LICH.RTCH_OUTBOUND_SINGLE_FACCH1_FACCH1);
        ShortDataCallRequestHeader shortDataHeader = assertInstanceOf(ShortDataCallRequestHeader.class, header);

        PacketSequenceAssembly assembly = new PacketSequenceAssembly(shortDataHeader);

        //One 96-bit FACCH1 short data block: two header octets then eight user data octets.
        CorrectedBinaryMessage blockMessage = new CorrectedBinaryMessage(96);
        blockMessage.load(2, 6, 57); //Short data call block message type
        for(int x = 16; x < 96; x += 3)
        {
            blockMessage.set(x);
        }
        NXDNLayer3Message blockLayer3 = NXDNMessageFactory.get(
                NXDNMessageType.TRAFFIC_OUT_57_CC_SHORT_DATA_CALL_BLOCK, blockMessage, 0, 0,
                LICH.RTCH_OUTBOUND_SINGLE_FACCH1_FACCH1);
        ShortDataCallBlock block = assertInstanceOf(ShortDataCallBlock.class, blockLayer3);
        assembly.add(block);

        PacketSequence sequence = assertDoesNotThrow(assembly::getPacketSequence);
        assertNotNull(sequence);
        assertFalse(sequence.isValid()); //Pad larger than payload cannot pass CRC-32
    }
}
