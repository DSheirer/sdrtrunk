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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCDMR;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility;
import io.github.dsheirer.module.decode.dmr.DMRDecoderState;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock1Rate;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock1_2Rate;
import io.github.dsheirer.module.decode.dmr.message.data.block.DataBlock3_4Rate;
import io.github.dsheirer.module.decode.dmr.message.data.header.ConfirmedDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.DefinedShortDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.PacketSequenceHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.ProprietaryDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.RawShortDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.UnconfirmedDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.motorola.MNISProprietaryDataHeader;
import io.github.dsheirer.module.decode.dmr.message.data.header.motorola.MotorolaDataEncryptionHeader;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.ip.DefinedShortDataPacket;
import io.github.dsheirer.module.decode.ip.ipv4.IPV4Packet;
import io.github.dsheirer.module.decode.ip.mototrbo.lrrp.LRRPPacket;
import io.github.dsheirer.module.decode.ip.mototrbo.lrrp.LRRPPacketType;
import io.github.dsheirer.module.decode.ip.udp.UDPPacket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * DMR packet data CRC-32 (ETSI TS 102 361-1 B.3.9): a packet that fails it is marked invalid, so that the decoder
 * state does not act on its LRRP, ARS or other payload.  The raw packet is still decoded for display.
 */
public class PacketCRC32Test
{
    private static final int TIMESLOT = 1;
    private static final DMRSyncPattern PATTERN = DMRSyncPattern.MOBILE_STATION_DATA;
    private static final int[] BLOCK_OCTETS = new int[]{12, 18, 24};
    private static final int[] CONFIRMED_BLOCK_OCTETS = new int[]{10, 16, 22};
    private static final int[] CRC9_MASKS = new int[]{0x0F0, 0x1FF, 0x10F};
    private static final DataType[] DATA_TYPES = new DataType[]{DataType.RATE_1_OF_2_DATA, DataType.RATE_3_OF_4_DATA,
        DataType.RATE_1_DATA};

    /**
     * IPv4/UDP packet from 12.0.4.66 to 13.0.0.100, port 4001 to 4001, carrying an LRRP triggered location start
     * request (the EMERGENCY_REQUEST of LRRPPacketTest).  46 octets.
     */
    private static final String IP_PACKET = "4500002E0001000040115D190C0004420D0000640FA10FA1001A000009102203FFFF0252" +
        "4464429C106257344A02";

    /**
     * IP_PACKET as the unconfirmed user data and pad octets of 5 rate 1/2, 3 rate 3/4 and 3 rate 1 blocks (10, 4 and 22
     * pad octets), each followed by its packet CRC-32.  The CRCs were computed for this test with a short script written
     * from the definition in ETSI TS 102 361-1 B.3.9, and packetCRC() below recomputes them.  Not on-air data.
     */
    private static final String[] UNCONFIRMED_PACKETS = new String[]{
        IP_PACKET + "0000000000000000000007FC09DC",
        IP_PACKET + "00000000A64ADEA3",
        IP_PACKET + "00000000000000000000000000000000000000000000F846DC00"};

    /**
     * The last blocks RATE_1_2_LAST_BLOCK and RATE_3_4_LAST_BLOCK of ConfirmedDataBlockCRCTest without the serial
     * number and CRC-9: rate 1/2 with 6 octets of user data, rate 3/4 with 10 octets and 2 pad octets.  Those vectors
     * exist only in sdrtrunk's tests (added with the CRC-9 check, which describes them as computed with two separate
     * decoder implementations).  Not on-air data.
     */
    private static final String RATE_1_2_CONFIRMED = "48454C4C4F21FCA6DD35";
    private static final String RATE_3_4_CONFIRMED = "4500001C000100004011000055E670A4";

    /**
     * Motorola MNIS LRRP packet captured over the air, as published in dsd-fme issue 283: an unconfirmed data header
     * (SAP 9, 9 pad octets, 4 blocks to follow), an MNIS header (opcode 0x02, LRRP) and 3 rate 1/2 data blocks that end
     * with the packet CRC-32 0FE81D14.  The CRC covers MNIS header octets 3-9 and the data block octets except one
     * octet: dsd-neo (citing node-dmr-lib) drops the one just before the CRC.  This capture can't tell which octet is
     * dropped, because block octets 22-31 are all zero.
     */
    private static final String MNIS_DATA_HEADER = "02990000640004428400F4F0";
    private static final String MNIS_HEADER = "1F10020111F7320D18238F80";
    private static final String MNIS_BLOCKS = "41341F9A3671CF5149222300" + "0FA0020E21266C0025560000" +
        "0000000000000000" + "0FE81D14";

    /**
     * Independent packet CRC-32 by long division (ETSI TS 102 361-1 B.3.9): the octets are taken as 16-bit words,
     * least significant (second) octet first (figure B.8B), x^32 M(x) is divided by GM(x) (equations B.21 and B.22)
     * and the remainder is carried least significant octet first (figure B.8C).  An odd final octet is the most
     * significant octet of a word whose least significant octet is zero.
     * @param octets covered by the CRC
     * @return the four CRC octets in transmitted order
     */
    static int[] packetCRC(int[] octets)
    {
        int words = (octets.length + 1) / 2;
        boolean[] bits = new boolean[words * 16 + 32];
        int pointer = 0;

        for(int word = 0; word < words; word++)
        {
            int lso = 2 * word + 1 < octets.length ? octets[2 * word + 1] : 0;
            int mso = octets[2 * word];

            for(int octet: new int[]{lso, mso})
            {
                for(int bit = 7; bit >= 0; bit--)
                {
                    bits[pointer++] = ((octet >> bit) & 1) == 1;
                }
            }
        }

        //GM(x) = x^32 + x^26 + x^23 + x^22 + x^16 + x^12 + x^11 + x^10 + x^8 + x^7 + x^5 + x^4 + x^2 + x + 1
        int[] powers = new int[]{32, 26, 23, 22, 16, 12, 11, 10, 8, 7, 5, 4, 2, 1, 0};

        for(int x = 0; x < words * 16; x++)
        {
            if(bits[x])
            {
                for(int power: powers)
                {
                    bits[x + 32 - power] ^= true;
                }
            }
        }

        long remainder = 0;

        for(int x = words * 16; x < bits.length; x++)
        {
            remainder = (remainder << 1) | (bits[x] ? 1 : 0);
        }

        return new int[]{(int)(remainder & 0xFF), (int)((remainder >> 8) & 0xFF), (int)((remainder >> 16) & 0xFF),
            (int)((remainder >> 24) & 0xFF)};
    }

    /**
     * Octets of the message.
     */
    private static int[] octets(BinaryMessage message)
    {
        int[] octets = new int[message.size() / 8];

        for(int x = 0; x < octets.length; x++)
        {
            octets[x] = message.getInt(x * 8, x * 8 + 7);
        }

        return octets;
    }

    /**
     * Writes the packet CRC-32 of the octets before it into the last four octets of the message.
     */
    static void loadPacketCRC(BinaryMessage message)
    {
        int crcStart = message.size() - 32;
        int[] crc = packetCRC(octets(message.getSubMessage(0, crcStart)));

        for(int x = 0; x < 4; x++)
        {
            message.load(crcStart + x * 8, 8, crc[x]);
        }
    }

    private static SlotType slotType(DataType dataType)
    {
        boolean[] bits = DMRBurstTestUtility.createBurst(new CorrectedBinaryMessage(196), 1, dataType);
        CorrectedBinaryMessage burst = new CorrectedBinaryMessage(bits.length);

        for(int x = 0; x < bits.length; x++)
        {
            if(bits[x])
            {
                burst.set(x);
            }
        }

        return SlotType.getSlotType(burst);
    }

    /**
     * Data block of the rate (0: rate 1/2, 1: rate 3/4, 2: rate 1) from its information bits.
     */
    private static DataBlock block(int rate, BinaryMessage bits)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(bits.size());
        message.load(0, bits);
        SlotType slotType = slotType(DATA_TYPES[rate]);

        return switch(rate)
        {
            case 0 -> new DataBlock1_2Rate(PATTERN, message, null, slotType, 0, TIMESLOT);
            case 1 -> new DataBlock3_4Rate(PATTERN, message, null, slotType, 0, TIMESLOT);
            default -> new DataBlock1Rate(PATTERN, message, null, slotType, 0, TIMESLOT);
        };
    }

    /**
     * Unconfirmed data blocks of the rate holding the packet octets.
     */
    private static List<DataBlock> unconfirmedBlocks(int rate, BinaryMessage packet)
    {
        List<DataBlock> blocks = new ArrayList<>();
        int length = BLOCK_OCTETS[rate] * 8;

        for(int x = 0; x < packet.size(); x += length)
        {
            blocks.add(block(rate, packet.getSubMessage(x, x + length)));
        }

        return blocks;
    }

    /**
     * Confirmed data blocks of the rate holding the packet octets: serial number, CRC-9 and the block's octets.
     */
    private static List<DataBlock> confirmedBlocks(int rate, BinaryMessage packet)
    {
        List<DataBlock> blocks = new ArrayList<>();
        int length = CONFIRMED_BLOCK_OCTETS[rate] * 8;

        for(int x = 0; x < packet.size(); x += length)
        {
            BinaryMessage block = new BinaryMessage(length + 16);
            block.load(0, 7, x / length);
            block.load(16, packet.getSubMessage(x, x + length));
            block.load(7, 9, ConfirmedDataBlockCRCTest.crc9(block, length + 16, CRC9_MASKS[rate]));
            blocks.add(block(rate, block));
        }

        return blocks;
    }

    /**
     * Data header: unconfirmed (2) or confirmed (3), the SAP, pad octet count and blocks to follow.
     */
    private static PacketSequenceHeader header(boolean confirmed, int sap, int padOctets, int blocksToFollow)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);
        message.load(3, 1, padOctets >> 4);
        message.load(4, 4, confirmed ? 3 : 2);
        message.load(8, 4, sap);
        message.load(12, 4, padOctets & 0xF);
        message.load(65, 7, blocksToFollow);
        SlotType slotType = slotType(DataType.DATA_HEADER);

        if(confirmed)
        {
            return new ConfirmedDataHeader(PATTERN, message, null, slotType, 0, TIMESLOT);
        }

        return new UnconfirmedDataHeader(PATTERN, message, null, slotType, 0, TIMESLOT);
    }

    private static MNISProprietaryDataHeader mnisHeader(String hex)
    {
        return new MNISProprietaryDataHeader(PATTERN, CorrectedBinaryMessage.loadHex(hex), null,
            slotType(DataType.DATA_HEADER), 0, TIMESLOT);
    }

    /**
     * Assembles the packet as the message processor does.
     */
    private static DMRPacketMessage assemble(PacketSequenceHeader header, ProprietaryDataHeader proprietary,
                                             List<DataBlock> blocks)
    {
        List<IMessage> messages = new ArrayList<>();
        PacketSequenceAssembler assembler = new PacketSequenceAssembler();
        assembler.setMessageListener(messages::add);
        assembler.process(header);

        if(proprietary != null)
        {
            assembler.process(proprietary);
        }

        for(DataBlock block: blocks)
        {
            assembler.checkCRC(block);
            assembler.process(block);
        }

        //An incomplete sequence is dispatched by the next header
        assembler.dispatchPacketSequence(TIMESLOT);

        assertEquals(1, messages.size());
        return assertInstanceOf(DMRPacketMessage.class, messages.get(0));
    }

    /**
     * Decode events that the DMR decoder state produces for the message.
     */
    private static List<IDecodeEvent> decodeEvents(IMessage message)
    {
        return decodeEvents(message, false);
    }

    /**
     * Decode events that the DMR decoder state produces for the message, with or without Ignore CRC Checksums.
     */
    private static List<IDecodeEvent> decodeEvents(IMessage message, boolean ignoreCRC)
    {
        Channel channel = new Channel("test");
        DecodeConfigDMR config = new DecodeConfigDMR();
        config.setIgnoreCRCChecksums(ignoreCRC);
        channel.setDecodeConfiguration(config);
        DMRDecoderState state = new DMRDecoderState(channel, TIMESLOT, null);
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.receive(message);
        return events;
    }

    /**
     * The LRRP request inside IP_PACKET.
     */
    private static LRRPPacket lrrp(DMRPacketMessage message)
    {
        IPV4Packet ipv4 = assertInstanceOf(IPV4Packet.class, message.getPacket());
        UDPPacket udp = assertInstanceOf(UDPPacket.class, ipv4.getPayload());
        return assertInstanceOf(LRRPPacket.class, udp.getPayload());
    }

    private static void assertLRRPRequest(DMRPacketMessage message)
    {
        LRRPPacket lrrp = lrrp(message);
        assertEquals(LRRPPacketType.TRIGGERED_LOCATION_START_REQUEST, lrrp.getHeader().getLRRPPacketType());
        assertEquals(16, lrrp.getHeader().getPayloadLength());
        assertTrue(lrrp.toString().startsWith("LRRP TRIGGERED LOCATION START REQUEST ID:FFFF02"), lrrp.toString());
    }

    /**
     * Asserts the types of the decode events that the decoder state produces for the message.
     */
    private static void assertEvents(IMessage message, DecodeEventType... expected)
    {
        assertEquals(List.of(expected), decodeEvents(message).stream().map(IDecodeEvent::getEventType).toList(),
            message.toString());
    }

    @Test
    void referenceVectorsPass()
    {
        List<String> vectors = new ArrayList<>(List.of(UNCONFIRMED_PACKETS));
        vectors.add(RATE_1_2_CONFIRMED);
        vectors.add(RATE_3_4_CONFIRMED);
        //MNIS span: header octets 3-9, the block octets up to the one before the CRC, then the CRC
        vectors.add(MNIS_HEADER.substring(6, 20) + MNIS_BLOCKS.substring(0, 62) + MNIS_BLOCKS.substring(64));

        for(String vector: vectors)
        {
            BinaryMessage message = BinaryMessage.loadHex(vector);
            assertTrue(CRCDMR.checkPacketCRC32(message), vector);

            int[] octets = octets(message);
            int[] crc = packetCRC(Arrays.copyOf(octets, octets.length - 4));

            for(int x = 0; x < 4; x++)
            {
                assertEquals(octets[octets.length - 4 + x], crc[x], vector);
            }

            //Any single bit error in the data or the CRC fails
            for(int x = 0; x < message.size(); x++)
            {
                message.flip(x);
                assertFalse(CRCDMR.checkPacketCRC32(message), vector + " bit " + x);
                message.flip(x);
            }
        }
    }

    /**
     * The check agrees with the long division for random data of even and odd octet counts.
     */
    @Test
    void randomDataAgreesWithLongDivision()
    {
        Random random = new Random(1);

        for(int length = 1; length < 80; length++)
        {
            BinaryMessage message = new BinaryMessage((length + 4) * 8);

            for(int x = 0; x < length * 8; x++)
            {
                if(random.nextBoolean())
                {
                    message.set(x);
                }
            }

            loadPacketCRC(message);
            assertTrue(CRCDMR.checkPacketCRC32(message), "Length " + length);
        }

        assertFalse(CRCDMR.checkPacketCRC32(new BinaryMessage(24)));
    }

    @Test
    void unconfirmedPacketPassesAndDecodes()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            BinaryMessage packet = BinaryMessage.loadHex(UNCONFIRMED_PACKETS[rate]);
            List<DataBlock> blocks = unconfirmedBlocks(rate, packet);
            int padOctets = packet.size() / 8 - 4 - 46;
            DMRPacketMessage message = assemble(header(false, 4, padOctets, blocks.size()), null, blocks);

            assertEquals(packet.size(), message.getMessage().size(), "Rate " + rate);
            assertTrue(message.isValid(), "Rate " + rate);
            assertFalse(message.toString().contains("[CRC ERROR]"), message.toString());
            assertLRRPRequest(message);
            assertEvents(message, DecodeEventType.DATA_PACKET);
        }
    }

    /**
     * One bit error in the user data: the packet is still shown but is invalid, and the decoder state ignores it.
     */
    @Test
    void unconfirmedPacketWithABitErrorFails()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            BinaryMessage packet = BinaryMessage.loadHex(UNCONFIRMED_PACKETS[rate]);
            //Last octet of the IPv4 destination address: 13.0.0.100 becomes 13.0.0.101
            packet.flip(159);
            List<DataBlock> blocks = unconfirmedBlocks(rate, packet);
            DMRPacketMessage message = assemble(header(false, 4, packet.size() / 8 - 50, blocks.size()), null,
                blocks);

            assertFalse(message.isValid(), "Rate " + rate);
            assertTrue(message.toString().contains("[CRC ERROR]"), message.toString());
            assertLRRPRequest(message);
            assertEvents(message);

            for(DataBlock block: blocks)
            {
                assertTrue(block.isValid(), "Unconfirmed blocks have no CRC-9: " + block);
            }
        }
    }

    /**
     * A packet whose last block is missing fails its CRC-32.
     */
    @Test
    void incompletePacketFails()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            BinaryMessage packet = BinaryMessage.loadHex(UNCONFIRMED_PACKETS[rate]);
            List<DataBlock> blocks = unconfirmedBlocks(rate, packet);
            int blocksToFollow = blocks.size();
            blocks.remove(blocks.size() - 1);
            DMRPacketMessage message = assemble(header(false, 4, packet.size() / 8 - 50, blocksToFollow), null,
                blocks);

            assertFalse(message.isValid(), "Rate " + rate);
            assertEvents(message);
        }
    }

    /**
     * The CRC-32 of a confirmed packet covers the reassembled user data, not the serial numbers and CRC-9s.  A bit
     * error with a recomputed CRC-9 is caught only by the CRC-32.
     */
    @Test
    void confirmedPacket()
    {
        for(int rate = 0; rate < 3; rate++)
        {
            int blockOctets = CONFIRMED_BLOCK_OCTETS[rate];
            int blockCount = (46 + 4 + blockOctets - 1) / blockOctets;
            int padOctets = blockCount * blockOctets - 4 - 46;
            BinaryMessage packet = new BinaryMessage(blockCount * blockOctets * 8);
            packet.load(0, BinaryMessage.loadHex(IP_PACKET));
            loadPacketCRC(packet);

            List<DataBlock> blocks = confirmedBlocks(rate, packet);
            DMRPacketMessage message = assemble(header(true, 4, padOctets, blockCount), null, blocks);
            assertTrue(message.isValid(), "Rate " + rate);
            assertEquals(packet.size(), message.getMessage().size(), "Rate " + rate);
            assertLRRPRequest(message);
            assertEvents(message, DecodeEventType.DATA_PACKET);

            packet.flip(159);
            blocks = confirmedBlocks(rate, packet);
            message = assemble(header(true, 4, padOctets, blockCount), null, blocks);
            assertFalse(message.isValid(), "Rate " + rate);
            assertEvents(message);

            for(DataBlock block: blocks)
            {
                assertTrue(block.isValid(), "Rate " + rate + " CRC-9 passes: " + block);
            }
        }
    }

    @Test
    void capturedMNISPacketPassesAndDecodes()
    {
        BinaryMessage dataHeader = BinaryMessage.loadHex(MNIS_DATA_HEADER);
        PacketSequenceHeader header = header(false, dataHeader.getInt(8, 11), 9, 4);
        assertEquals(9, ((UnconfirmedDataHeader)header).getPadOctetCount());
        MNISProprietaryDataHeader mnis = mnisHeader(MNIS_HEADER);
        assertEquals(0x02, mnis.getOpcode());

        DMRPacketMessage message = assemble(header, mnis, unconfirmedBlocks(0, BinaryMessage.loadHex(MNIS_BLOCKS)));
        assertTrue(message.isValid(), message.toString());
        assertEquals((3 + 36) * 8, message.getMessage().size());
        assertEquals("0D1823" + MNIS_BLOCKS, message.getMessage().toHexString());
        LRRPPacket lrrp = assertInstanceOf(LRRPPacket.class, message.getPacket());
        assertEquals(LRRPPacketType.TRIGGERED_LOCATION, lrrp.getHeader().getLRRPPacketType(), lrrp.toString());
        assertTrue(lrrp.toString().contains("POSITION:51.42188N 21.97270E"), lrrp.toString());
        assertEvents(message, DecodeEventType.LRRP, DecodeEventType.GPS);
    }

    /**
     * A bit error in the data blocks or in the MNIS header octets that the CRC covers fails.
     */
    @Test
    void capturedMNISPacketWithABitErrorFails()
    {
        //Data block bit error
        BinaryMessage blocks = BinaryMessage.loadHex(MNIS_BLOCKS);
        blocks.flip(47);
        DMRPacketMessage message = assemble(header(false, 9, 9, 4), mnisHeader(MNIS_HEADER),
            unconfirmedBlocks(0, blocks));
        assertFalse(message.isValid());
        assertInstanceOf(LRRPPacket.class, message.getPacket());
        assertEvents(message);

        //MNIS header octet 5 bit error
        BinaryMessage mnis = BinaryMessage.loadHex(MNIS_HEADER);
        mnis.flip(47);
        message = assemble(header(false, 9, 9, 4), mnisHeader(mnis.toHexString()),
            unconfirmedBlocks(0, BinaryMessage.loadHex(MNIS_BLOCKS)));
        assertFalse(message.isValid());

        //The octet just before the CRC is left out, the dsd-neo rule (the capture can't confirm which octet it is)
        blocks = BinaryMessage.loadHex(MNIS_BLOCKS);
        blocks.flip(blocks.size() - 33);
        message = assemble(header(false, 9, 9, 4), mnisHeader(MNIS_HEADER), unconfirmedBlocks(0, blocks));
        assertTrue(message.isValid());
    }

    /**
     * The CRC-32 span of the other MNIS opcodes is not known: those packets are not checked.
     */
    @Test
    void otherMNISOpcodeIsNotChecked()
    {
        BinaryMessage mnis = BinaryMessage.loadHex(MNIS_HEADER);
        mnis.load(16, 8, 0x01);
        BinaryMessage blocks = BinaryMessage.loadHex(MNIS_BLOCKS);
        blocks.flip(47);
        DMRPacketMessage message = assemble(header(false, 9, 9, 4), mnisHeader(mnis.toHexString()),
            unconfirmedBlocks(0, blocks));
        assertEquals(0x01, ((MNISProprietaryDataHeader)message.getPacketSequence().getProprietaryDataHeader())
            .getOpcode());
        assertTrue(message.isValid());
    }

    /**
     * With Ignore CRC Checksums set, the decoder state still processes a packet that fails its CRC-32.
     */
    @Test
    void invalidPacketIsProcessedWhenIgnoringCRC()
    {
        BinaryMessage packet = BinaryMessage.loadHex(UNCONFIRMED_PACKETS[0]);
        packet.flip(159);
        List<DataBlock> blocks = unconfirmedBlocks(0, packet);
        DMRPacketMessage message = assemble(header(false, 4, 10, blocks.size()), null, blocks);

        assertFalse(message.isValid());
        assertEquals(List.of(DecodeEventType.DATA_PACKET), decodeEvents(message, true).stream()
            .map(IDecodeEvent::getEventType).toList());
        assertEvents(message);
    }

    /**
     * A raw short data header gives its block count in the appended blocks field (ETSI TS 102 361-1 8.2.1.6, table
     * 9.17B).  Octet 8 carries the ports, SARQ and the full message flag, not the blocks to follow, so a header with
     * the full message flag set and 3 appended blocks takes 3 blocks, and the packet passes its CRC-32.
     */
    @Test
    void rawShortDataPacketCompletes()
    {
        CorrectedBinaryMessage headerMessage = new CorrectedBinaryMessage(96);
        headerMessage.load(4, 4, 14); //Raw or status/precoded short data
        headerMessage.load(8, 4, 10); //Short data SAP
        headerMessage.load(12, 4, 3); //Appended blocks LSBs
        headerMessage.set(71); //Full message flag
        RawShortDataHeader header = new RawShortDataHeader(PATTERN, headerMessage, null,
            slotType(DataType.DATA_HEADER), 0, TIMESLOT);
        assertEquals(3, header.getAppendedBlocks());
        assertTrue(header.isFullMessage());
        assertEquals(0, header.getBitPadding());

        BinaryMessage packet = new BinaryMessage(3 * 96);
        packet.load(0, BinaryMessage.loadHex("52415720534844415441205445535420313233343536373839303132"));
        loadPacketCRC(packet);
        List<DataBlock> blocks = unconfirmedBlocks(0, packet);
        DMRPacketMessage message = assemble(header, null, blocks);

        assertEquals(packet.size(), message.getMessage().size());
        assertTrue(message.isValid(), message.toString());
        assertInstanceOf(DefinedShortDataPacket.class, message.getPacket());
        assertEvents(message, DecodeEventType.DATA_PACKET);
        assertEquals(3, header.getBlocksToFollow());
    }

    /**
     * Defined short data header: format 13, the SAP, response requested (confirmed) and blocks to follow.
     */
    private static DefinedShortDataHeader definedShortDataHeader(boolean responseRequested, int sap, int blocksToFollow)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(96);

        if(responseRequested)
        {
            message.set(1); //Response requested = confirmed delivery
        }

        message.load(4, 4, 13); //Defined short data format
        message.load(8, 4, sap);
        int[] blocksToFollowField = new int[]{2, 3, 12, 13, 14, 15};

        for(int i = 0; i < blocksToFollowField.length; i++)
        {
            if(((blocksToFollow >> (blocksToFollowField.length - 1 - i)) & 1) == 1)
            {
                message.set(blocksToFollowField[i]);
            }
        }

        return new DefinedShortDataHeader(PATTERN, message, null, slotType(DataType.DATA_HEADER), 0, TIMESLOT);
    }

    /**
     * A confirmed short data packet (a defined short data header with the response requested bit set) carries confirmed
     * data blocks.  isConfirmedData() recognizes only the confirmed data packet format, so before the fix these blocks
     * were read as unconfirmed, pulling their serial numbers and CRC-9s into the CRC-32 input, and a clean packet failed
     * the check and was dropped.  It now extracts them as confirmed and the CRC-32 passes.
     */
    @Test
    void confirmedShortDataPacketPassesAndDecodes()
    {
        int rate = 0;
        int blockCount = 2;
        BinaryMessage packet = new BinaryMessage(blockCount * CONFIRMED_BLOCK_OCTETS[rate] * 8); //20 octets
        packet.load(0, BinaryMessage.loadHex("000102030405060708090A0B0C0D0E0F")); //16 octets of user data
        loadPacketCRC(packet);

        DefinedShortDataHeader header = definedShortDataHeader(true, 10, blockCount);
        assertTrue(header.isResponseRequested());
        List<DataBlock> blocks = confirmedBlocks(rate, packet);
        DMRPacketMessage message = assemble(header, null, blocks);

        assertTrue(message.isValid(), message.toString());
        assertEquals(packet.size(), message.getMessage().size());
        assertInstanceOf(DefinedShortDataPacket.class, message.getPacket());
        assertEvents(message, DecodeEventType.DATA_PACKET);
    }

    /**
     * A proprietary header other than a Motorola MNIS compressed header (here a Motorola data encryption header) has an
     * unknown CRC-32 span, so the packet is accepted until a capture confirms the span, even though the plain ETSI span
     * fails.
     */
    @Test
    void otherProprietaryHeaderIsAccepted()
    {
        CorrectedBinaryMessage encMessage = new CorrectedBinaryMessage(96);
        encMessage.load(0, 4, 9); //Proprietary data SAP
        MotorolaDataEncryptionHeader enc = new MotorolaDataEncryptionHeader(PATTERN, encMessage, null,
            slotType(DataType.DATA_HEADER), 0, TIMESLOT);

        BinaryMessage packet = new BinaryMessage(2 * BLOCK_OCTETS[0] * 8); //2 rate 1/2 blocks

        for(int x = 0; x < packet.size(); x += 2)
        {
            packet.set(x); //0x55 pattern so the plain ETSI CRC-32 does not match
        }

        List<DataBlock> blocks = unconfirmedBlocks(0, packet);
        DMRPacketMessage message = assemble(header(false, 9, 0, blocks.size() + 1), enc, blocks);

        assertFalse(CRCDMR.checkPacketCRC32(packet)); //The plain ETSI span would fail
        assertTrue(message.isValid(), message.toString()); //...but the packet is accepted
    }

    /**
     * The MNIS compressed span leaves out the octet just before the CRC.  When that octet is non-zero and the check
     * fails, the span is unconfirmed, so the packet is accepted rather than dropped.  Here the CRC covers that octet, so
     * the decoder's span fails, and the non-zero octet makes the packet acceptable.
     */
    @Test
    void mnisPacketWithNonZeroSkippedOctetIsAccepted()
    {
        BinaryMessage blocks = BinaryMessage.loadHex(MNIS_BLOCKS); //36 octets, the last four the CRC
        blocks.load(31 * 8, 8, 0xAB); //The octet just before the CRC, non-zero

        int[] prefix = octets(BinaryMessage.loadHex(MNIS_HEADER).getSubMessage(3 * 8, 10 * 8)); //MNIS header octets 3-9
        int[] data = octets(blocks.getSubMessage(0, 32 * 8)); //Block octets 0-31, including the skipped octet
        int[] covered = new int[prefix.length + data.length];
        System.arraycopy(prefix, 0, covered, 0, prefix.length);
        System.arraycopy(data, 0, covered, prefix.length, data.length);
        int[] crc = packetCRC(covered);

        for(int x = 0; x < 4; x++)
        {
            blocks.load((32 + x) * 8, 8, crc[x]);
        }

        DMRPacketMessage message = assemble(header(false, 9, 9, 4), mnisHeader(MNIS_HEADER),
            unconfirmedBlocks(0, blocks));
        assertTrue(message.isValid(), message.toString());
    }
}
