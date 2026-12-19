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
package io.github.dsheirer.module.decode.dmr.message.data.mbc;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.message.data.SlotType;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessageFactory;
import io.github.dsheirer.module.decode.dmr.message.data.header.MBCHeader;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import io.github.dsheirer.module.decode.dmr.sync.DMRSyncPattern;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validity of an assembled Multi-Block Control (MBC) message.  The MBC header CRC covers the header and uses the MBC
 * header data type CRC mask.  The CRC in the last block covers all of the continuation blocks and uses no mask (ETSI
 * TS 102 361-1 7.4.0 and B.3.12).
 */
public class MultiCSBKTest
{
    private static final int MBC_HEADER_CRC_MASK = 0xAAAA;
    private static final int BLOCK_LENGTH = 96;
    private static final int UNKNOWN_VENDOR = 0x99;

    /**
     * Inverted CRC-CCITT remainder XOR the mask over the first length bits of the message, computed bit by bit.
     */
    private static int crc(BinaryMessage message, int length, int mask)
    {
        int register = 0;

        for(int x = 0; x < length; x++)
        {
            boolean feedback = ((register & 0x8000) != 0) ^ message.get(x);
            register = (register << 1) & 0xFFFF;

            if(feedback)
            {
                register ^= 0x1021;
            }
        }

        return register ^ 0xFFFF ^ mask;
    }

    private static SlotType slotType(DataType dataType)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(24);
        message.load(4, 4, 1);
        message.load(8, 4, dataType.getValue());
        return new SlotType(message);
    }

    private static CorrectedBinaryMessage random(Random random)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BLOCK_LENGTH);

        for(int x = 0; x < BLOCK_LENGTH; x++)
        {
            if(random.nextBoolean())
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * MBC header with an unknown vendor so that it assembles into an UnknownMultiCSBK.
     */
    private static MBCHeader header(Random random)
    {
        CorrectedBinaryMessage message = random(random);
        message.clear(0); //Last block: no
        message.clear(1); //Protect flag: no
        message.load(8, 8, UNKNOWN_VENDOR);
        message.load(80, 16, crc(message, 80, MBC_HEADER_CRC_MASK));
        return new MBCHeader(DMRSyncPattern.BASE_STATION_DATA, message, null, slotType(DataType.MBC_HEADER), 0, 1);
    }

    /**
     * Continuation blocks: count - 1 intermediate blocks and a last block carrying the CRC over all of them.
     */
    private static List<MBCContinuationBlock> blocks(Random random, int count)
    {
        List<CorrectedBinaryMessage> messages = new ArrayList<>();
        BinaryMessage combined = new BinaryMessage(BLOCK_LENGTH * count);

        for(int block = 0; block < count; block++)
        {
            CorrectedBinaryMessage message = random(random);

            if(block == count - 1)
            {
                message.set(0);
            }
            else
            {
                message.clear(0);
            }

            messages.add(message);

            for(int x = 0; x < BLOCK_LENGTH; x++)
            {
                if(message.get(x))
                {
                    combined.set(block * BLOCK_LENGTH + x);
                }
            }
        }

        messages.get(count - 1).load(80, 16, crc(combined, BLOCK_LENGTH * count - 16, 0));

        List<MBCContinuationBlock> blocks = new ArrayList<>();

        for(CorrectedBinaryMessage message : messages)
        {
            blocks.add(new MBCContinuationBlock(DMRSyncPattern.BASE_STATION_DATA, message, null,
                slotType(DataType.MBC_BLOCK), 0, 1));
        }

        return blocks;
    }

    private static CSBKMessage assemble(MBCHeader header, List<MBCContinuationBlock> blocks)
    {
        CSBKMessage csbk = CSBKMessageFactory.create(header, blocks);
        assertInstanceOf(UnknownMultiCSBK.class, csbk);
        return csbk;
    }

    @Test
    void goodHeaderAndLastBlockIsValid()
    {
        Random random = new Random(1);

        for(int x = 0; x < 100; x++)
        {
            assertTrue(assemble(header(random), blocks(random, 1)).isValid());
        }
    }

    @Test
    void goodHeaderAndIntermediateBlocksIsValid()
    {
        Random random = new Random(2);

        for(int count = 2; count <= 3; count++)
        {
            for(int x = 0; x < 100; x++)
            {
                assertTrue(assemble(header(random), blocks(random, count)).isValid(), "Blocks " + count);
            }
        }
    }

    @Test
    void corruptedLastBlockIsInvalid()
    {
        Random random = new Random(3);

        for(int bit = 0; bit < BLOCK_LENGTH; bit++)
        {
            List<MBCContinuationBlock> blocks = blocks(random, 1);
            blocks.get(0).getMessage().flip(bit);
            assertFalse(assemble(header(random), blocks).isValid(), "Bit " + bit);
        }
    }

    @Test
    void corruptedIntermediateBlockIsInvalid()
    {
        Random random = new Random(4);

        for(int bit = 0; bit < BLOCK_LENGTH; bit++)
        {
            List<MBCContinuationBlock> blocks = blocks(random, 3);
            blocks.get(bit % 2).getMessage().flip(bit);
            assertFalse(assemble(header(random), blocks).isValid(), "Bit " + bit);
        }
    }

    @Test
    void constructedWithCorruptedLastBlockIsInvalid()
    {
        Random random = new Random(7);
        MBCHeader header = header(random);
        List<MBCContinuationBlock> blocks = blocks(random, 1);
        assertTrue(new UnknownMultiCSBK(header, blocks).isValid());

        blocks.get(0).getMessage().flip(40);
        assertFalse(new UnknownMultiCSBK(header, blocks).isValid());
    }

    @Test
    void missingContinuationBlocksIsInvalid()
    {
        Random random = new Random(5);
        assertFalse(assemble(header(random), new ArrayList<>()).isValid());
    }

    @Test
    void corruptedHeaderIsInvalid()
    {
        Random random = new Random(6);

        for(int bit = 16; bit < 95; bit++)
        {
            MBCHeader header = header(random);
            header.getMessage().flip(bit);
            header.getMessage().flip(bit + 1);
            assertFalse(assemble(header, blocks(random, 1)).isValid(), "Bits " + bit + "-" + (bit + 1));
        }
    }
}
