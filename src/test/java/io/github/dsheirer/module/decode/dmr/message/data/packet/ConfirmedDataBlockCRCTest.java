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

package io.github.dsheirer.module.decode.dmr.message.data.packet;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dmr.DMRCrcMaskManager;
import io.github.dsheirer.module.decode.dmr.DMRMessageProcessor;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dmr.message.data.DMRDataMessageFactory;
import io.github.dsheirer.module.decode.dmr.message.data.DataMessage;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock1Rate;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock1_2Rate;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock3_4Rate;
import io.github.dsheirer.module.decode.dmr.message.data.header.ConfirmedDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.PacketSequenceHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.ResponseDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.UnconfirmedDataHeader;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.createBurst;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.createInterleavedBPTC;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DMR confirmed data blocks: the CRC-9 is checked for the blocks of a confirmed packet and a block that fails it
 * makes the packet invalid.  Unconfirmed blocks are not checked.
 */
public class ConfirmedDataBlockCRCTest
{
    private static final int COLOR_CODE = 1;
    private static final int TIMESLOT = 1;
    //Mobile station bursts carry no CACH, so the test messages can also be sent through the message processor
    private static final DMRSyncPattern PATTERN = DMRSyncPattern.MOBILE_STATION_DATA;
    private static final int[] LENGTHS = new int[]{96, 144, 192};
    private static final int[] MASKS = new int[]{0x0F0, 0x1FF, 0x10F};
    private static final DMRDataMessageFactory FACTORY = new DMRDataMessageFactory(new DMRCrcMaskManager(false));

    /**
     * Confirmed data blocks whose CRC-9 was computed by two separate DMR decoder implementations: rate 1/2, rate 3/4
     * and rate 1.
     */
    private static final String RATE_1_2_BLOCK = "743E6C892461F810A2A06879";
    private static final String RATE_3_4_BLOCK = "BF27070AD590BE8277BD154AC2DFFB053E37";
    private static final String RATE_1_BLOCK = "08D005CE2BE83E109A9297ACF682EEB125ACAB8B6FD3A15E";

    /**
     * Last blocks of single block confirmed packets from the same two implementations: serial number 0, the user
     * data, zero pad octets and the packet CRC-32, with the CRC-9 masked.  Rate 1/2 carries 6 octets of user data and
     * rate 3/4 carries 10.
     */
    private static final String RATE_1_2_LAST_BLOCK = "00C448454C4C4F21FCA6DD35";
    private static final String RATE_3_4_LAST_BLOCK = "00724500001C000100004011000055E670A4";

    /**
     * Independent bitwise CRC-9 over the data bits (block bits 16 to the end) then the serial number (bits 0-6):
     * x^9 + x^6 + x^4 + x^3 + 1, no initial fill, inverted, XOR the data type mask.
     */
    static int crc9(BinaryMessage block, int length, int mask)
    {
        int register = 0;

        for(int x = 0; x < length - 9; x++)
        {
            boolean bit = block.get(x < length - 16 ? x + 16 : x - (length - 16));
            boolean feedback = (((register >> 8) & 1) == 1) ^ bit;
            register = (register << 1) & 0x1FF;

            if(feedback)
            {
                register ^= 0x059;
            }
        }

        return register ^ 0x1FF ^ mask;
    }

    /**
     * Creates a confirmed data block with the serial number, random data and the CRC-9.
     */
    private static BinaryMessage confirmedBlock(Random random, int serial, int length, int mask)
    {
        BinaryMessage block = new BinaryMessage(length);
        block.load(0, 7, serial);

        for(int x = 16; x < length; x++)
        {
            if(random.nextBoolean())
            {
                block.set(x);
            }
        }

        block.load(7, 9, crc9(block, length, mask));
        return block;
    }

    /**
     * Loads the packet CRC-32 of the data of the blocks (bits start to the end of each block) into the last four
     * octets of the last block.  CRC-9s are not updated.
     */
    private static void loadPacketCRC(List<BinaryMessage> blocks, int start)
    {
        int length = blocks.get(0).size();
        int dataLength = length - start;
        BinaryMessage packet = new BinaryMessage(blocks.size() * dataLength);

        for(int x = 0; x < blocks.size(); x++)
        {
            packet.load(x * dataLength, blocks.get(x).getSubMessage(start, length));
        }

        PacketCRC32Test.loadPacketCRC(packet);
        blocks.get(blocks.size() - 1).load(length - 32, packet.getSubMessage(packet.size() - 32, packet.size()));
    }

    private static CorrectedBinaryMessage burst(boolean[] bits)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(bits.length);

        for(int x = 0; x < bits.length; x++)
        {
            if(bits[x])
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * Rate 1/2 data block from a transmitted burst (BPTC(196,96) encoded).
     */
    private static DataBlock rate12(BinaryMessage block)
    {
        CorrectedBinaryMessage bptc = createInterleavedBPTC(block);
        DataMessage message = FACTORY.create(PATTERN, burst(createBurst(bptc, COLOR_CODE,
            DataType.RATE_1_OF_2_DATA)), null, 0, TIMESLOT);
        return assertInstanceOf(DataBlock1_2Rate.class, message);
    }

    /**
     * Rate 1 data block from a transmitted burst: block bits 0-95 in payload bits 0-95, four zero pad bits and block
     * bits 96-191 in payload bits 100-195 (ETSI TS 102 361-1 B.2.5, table B.10B).
     */
    private static DataBlock rate1(BinaryMessage block)
    {
        CorrectedBinaryMessage payload = new CorrectedBinaryMessage(196);

        for(int x = 0; x < 96; x++)
        {
            payload.set(x, block.get(x));
            payload.set(100 + x, block.get(96 + x));
        }

        DataMessage message = FACTORY.create(PATTERN, burst(createBurst(payload, COLOR_CODE,
            DataType.RATE_1_DATA)), null, 0, TIMESLOT);
        return assertInstanceOf(DataBlock1Rate.class, message);
    }

    /**
     * Rate 3/4 data block from the decoded 144-bit payload.
     */
    private static DataBlock rate34(BinaryMessage block)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(144);
        message.load(0, block);
        return new DataBlock3_4Rate(PATTERN, message, null, slotType(DataType.RATE_3_OF_4_DATA), 0, TIMESLOT);
    }

    /**
     * Data block of the rate (0: rate 1/2, 1: rate 3/4, 2: rate 1).
     */
    private static DataBlock block(int rate, BinaryMessage block)
    {
        return rate == 0 ? rate12(block) : rate == 1 ? rate34(block) : rate1(block);
    }

    private static SlotType slotType(DataType dataType)
    {
        return SlotType.getSlotType(burst(createBurst(new CorrectedBinaryMessage(196), COLOR_CODE, dataType)));
    }

    /**
     * Data header: data packet format confirmed (3) or unconfirmed (2), SAP 1 and the blocks to follow.
     */
    private static PacketSequenceHeader header(boolean confirmed, int blocksToFollow)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.load(4, 4, confirmed ? 3 : 2);
        message.load(8, 4, 1);
        message.load(65, 7, blocksToFollow);

        SlotType slotType = slotType(DataType.DATA_HEADER);

        if(confirmed)
        {
            return new ConfirmedDataHeader(PATTERN, message, null, slotType, 0, TIMESLOT);
        }

        return new UnconfirmedDataHeader(PATTERN, message, null, slotType, 0, TIMESLOT);
    }

    /**
     * Assembles the packet as the message processor does: header, then each data block checked and processed.
     */
    private static IMessage assemble(PacketSequenceHeader header, List<DataBlock> blocks)
    {
        List<IMessage> messages = new ArrayList<>();
        PacketSequenceAssembler assembler = new PacketSequenceAssembler();
        assembler.setMessageListener(messages::add);
        assembler.process(header);

        for(DataBlock block: blocks)
        {
            assembler.checkCRC(block);
            assembler.process(block);
        }

        assertEquals(1, messages.size());
        return messages.get(0);
    }

    @Test
    void referenceBlocksPass()
    {
        DataBlock rate12 = rate12(BinaryMessage.loadHex(RATE_1_2_BLOCK));
        DataBlock rate34 = rate34(BinaryMessage.loadHex(RATE_3_4_BLOCK));
        DataBlock rate1 = rate1(BinaryMessage.loadHex(RATE_1_BLOCK));

        assertEquals(RATE_1_2_BLOCK, rate12.getMessage().getSubMessage(0, 96).toHexString());
        assertEquals(RATE_1_BLOCK, rate1.getMessage().getSubMessage(0, 192).toHexString());
        assertEquals(0x3A, rate12.getDataBlockSerialNumber());
        assertEquals(0x04, rate1.getDataBlockSerialNumber());

        for(DataBlock block: List.of(rate12, rate34, rate1))
        {
            assertTrue(block.checkConfirmedCRC(), block.toString());
            assertTrue(block.isValid(), block.toString());
        }
    }

    @Test
    void corruptedBlocksFail()
    {
        BinaryMessage rate12 = BinaryMessage.loadHex(RATE_1_2_BLOCK);
        rate12.flip(40);
        BinaryMessage rate34 = BinaryMessage.loadHex(RATE_3_4_BLOCK);
        rate34.flip(3);
        BinaryMessage rate1 = BinaryMessage.loadHex(RATE_1_BLOCK);
        rate1.flip(191);

        //Each block is corrupted before encoding, so the rate 1/2 BPTC decodes cleanly and only the CRC-9 sees the error
        for(DataBlock block: List.of(rate12(rate12), rate34(rate34), rate1(rate1)))
        {
            assertTrue(block.isValid(), block.toString());
            assertFalse(block.checkConfirmedCRC(), block.toString());
            assertFalse(block.isValid(), block.toString());
        }
    }

    @Test
    void confirmedPacketPasses()
    {
        Random random = new Random(1);

        for(int rate = 0; rate < 3; rate++)
        {
            List<BinaryMessage> messages = new ArrayList<>();

            for(int serial = 0; serial < 3; serial++)
            {
                messages.add(confirmedBlock(random, serial, LENGTHS[rate], MASKS[rate]));
            }

            loadPacketCRC(messages, 16);
            BinaryMessage last = messages.get(2);
            last.load(7, 9, crc9(last, LENGTHS[rate], MASKS[rate]));

            List<DataBlock> blocks = new ArrayList<>();

            for(BinaryMessage message: messages)
            {
                blocks.add(block(rate, message));
            }

            IMessage packet = assemble(header(true, 3), blocks);
            assertInstanceOf(DMRPacketMessage.class, packet);
            assertTrue(packet.isValid(), "Rate " + rate);

            for(DataBlock block: blocks)
            {
                assertTrue(block.isValid(), "Rate " + rate + " " + block);
            }
        }
    }

    @Test
    void confirmedPacketWithACorruptedBlockFails()
    {
        Random random = new Random(2);

        for(int rate = 0; rate < 3; rate++)
        {
            List<DataBlock> blocks = new ArrayList<>();

            for(int serial = 0; serial < 3; serial++)
            {
                int length = rate == 0 ? 96 : rate == 1 ? 144 : 192;
                BinaryMessage block = confirmedBlock(random, serial, length, rate == 0 ? 0x0F0 :
                    rate == 1 ? 0x1FF : 0x10F);

                if(serial == 1)
                {
                    block.flip(length - 1);
                }

                blocks.add(rate == 0 ? rate12(block) : rate == 1 ? rate34(block) : rate1(block));
            }

            IMessage packet = assemble(header(true, 3), blocks);
            assertInstanceOf(DMRPacketMessage.class, packet);
            assertFalse(packet.isValid(), "Rate " + rate);
            assertTrue(blocks.get(0).isValid(), "Rate " + rate);
            assertFalse(blocks.get(1).isValid(), "Rate " + rate);
            assertTrue(blocks.get(2).isValid(), "Rate " + rate);
        }
    }

    /**
     * Unconfirmed data blocks have no serial number or CRC-9: blocks that would fail a CRC-9 check stay valid.
     */
    @Test
    void unconfirmedBlocksAreNotChecked()
    {
        Random random = new Random(3);

        for(int rate = 0; rate < 3; rate++)
        {
            List<BinaryMessage> messages = new ArrayList<>();

            for(int x = 0; x < 3; x++)
            {
                BinaryMessage block = confirmedBlock(random, x, LENGTHS[rate], MASKS[rate]);
                block.flip(20);
                assertFalse(block.getInt(7, 15) == crc9(block, LENGTHS[rate], MASKS[rate]));
                messages.add(block);
            }

            //The unconfirmed packet CRC-32 covers the whole of each block
            loadPacketCRC(messages, 0);
            List<DataBlock> blocks = new ArrayList<>();

            for(BinaryMessage message: messages)
            {
                blocks.add(block(rate, message));
            }

            IMessage packet = assemble(header(false, 3), blocks);
            assertInstanceOf(DMRPacketMessage.class, packet);
            assertTrue(packet.isValid(), "Rate " + rate);

            for(DataBlock block: blocks)
            {
                assertTrue(block.isValid(), "Rate " + rate + " " + block);
            }
        }
    }

    /**
     * A confirmed data header that fails its own CRC doesn't establish that the blocks carry a CRC-9.
     */
    @Test
    void invalidConfirmedHeaderBlocksAreNotChecked()
    {
        Random random = new Random(4);

        for(int rate = 0; rate < 3; rate++)
        {
            List<BinaryMessage> messages = new ArrayList<>();

            for(int serial = 0; serial < 3; serial++)
            {
                BinaryMessage block = confirmedBlock(random, serial, LENGTHS[rate], MASKS[rate]);
                block.flip(16);
                messages.add(block);
            }

            //The packet CRC-32 passes, so the packet is valid while each block would fail its CRC-9
            loadPacketCRC(messages, 16);
            List<DataBlock> blocks = new ArrayList<>();

            for(BinaryMessage message: messages)
            {
                assertFalse(message.getInt(7, 15) == crc9(message, LENGTHS[rate], MASKS[rate]));
                blocks.add(block(rate, message));
            }

            PacketSequenceHeader header = header(true, 3);
            header.setValid(false);
            IMessage packet = assemble(header, blocks);
            assertInstanceOf(DMRPacketMessage.class, packet);
            assertTrue(packet.isValid(), "Rate " + rate);

            for(DataBlock block: blocks)
            {
                assertTrue(block.isValid(), "Rate " + rate + " " + block);
            }
        }
    }

    /**
     * The CRC-9 of a last block covers the user data and the packet CRC-32, and is masked like any other block.
     */
    @Test
    void lastBlockCRCIsMasked()
    {
        String[] lastBlocks = new String[]{RATE_1_2_LAST_BLOCK, RATE_3_4_LAST_BLOCK};

        for(int rate = 0; rate < 2; rate++)
        {
            BinaryMessage last = BinaryMessage.loadHex(lastBlocks[rate]);
            assertEquals(last.getInt(7, 15), crc9(last, LENGTHS[rate], MASKS[rate]));

            IMessage packet = assemble(header(true, 1), List.of(block(rate, last)));
            assertTrue(packet.isValid(), "Rate " + rate);

            //The same block with an unmasked CRC-9 fails
            BinaryMessage unmasked = BinaryMessage.loadHex(lastBlocks[rate]);
            unmasked.load(7, 9, unmasked.getInt(7, 15) ^ MASKS[rate]);
            DataBlock unmaskedBlock = block(rate, unmasked);
            assertFalse(assemble(header(true, 1), List.of(unmaskedBlock)).isValid(), "Rate " + rate);
            assertFalse(unmaskedBlock.isValid(), "Rate " + rate);
        }
    }

    /**
     * A response header after an incomplete confirmed packet (the case where a selective retry follows) ends that
     * packet: the response's data blocks, which carry no serial number or CRC-9, are neither CRC-9 checked nor
     * appended to the confirmed packet.
     */
    @Test
    void responseHeaderEndsAnIncompleteConfirmedPacket()
    {
        Random random = new Random(5);
        List<IMessage> messages = new ArrayList<>();
        DMRMessageProcessor processor = new DMRMessageProcessor(new DecodeConfigDMR(), new DMRCrcMaskManager(false));
        processor.setMessageListener(messages::add);

        //Confirmed packet of 3 blocks, of which only the first arrives
        processor.receive(header(true, 3));
        processor.receive(rate12(confirmedBlock(random, 0, 96, 0x0F0)));

        CorrectedBinaryMessage response = new CorrectedBinaryMessage(96);
        response.load(4, 4, 1);
        response.load(65, 7, 2);
        processor.receive(new ResponseDataHeader(PATTERN, response, null, slotType(DataType.DATA_HEADER), 0,
            TIMESLOT));

        List<DMRPacketMessage> packets = messages.stream().filter(DMRPacketMessage.class::isInstance)
            .map(DMRPacketMessage.class::cast).toList();
        assertEquals(1, packets.size());
        assertEquals(80, packets.get(0).getMessage().size(), "Confirmed payload of the one block received");
        assertFalse(packets.get(0).isValid(), "Missing its last block, the packet fails its CRC-32");
        assertTrue(packets.get(0).getPacketSequence().getDataBlocks().get(0).isValid(),
            "The block passes its CRC-9");

        //Response data blocks: their first 16 bits are data, not a serial number and CRC-9
        List<DataBlock> responseBlocks = new ArrayList<>();

        for(int x = 0; x < 2; x++)
        {
            BinaryMessage block = confirmedBlock(random, x, 96, 0x0F0);
            block.flip(8);
            DataBlock responseBlock = rate12(block);
            responseBlocks.add(responseBlock);
            processor.receive(responseBlock);
        }

        for(DataBlock block: responseBlocks)
        {
            assertTrue(block.isValid(), block.toString());
        }

        assertEquals(1, messages.stream().filter(DMRPacketMessage.class::isInstance).count());
    }
}
