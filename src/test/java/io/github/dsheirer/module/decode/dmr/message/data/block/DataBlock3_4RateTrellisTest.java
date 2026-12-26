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

package io.github.dsheirer.module.decode.dmr.message.data.block;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.DMRCrcMaskManager;
import io.github.dsheirer.module.decode.dmr.message.data.DMRDataMessageFactory;
import io.github.dsheirer.module.decode.dmr.message.type.DataType;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.SYNC_PATTERN;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.createBurst;
import static io.github.dsheirer.module.decode.dmr.DMRBurstTestUtility.getPayloadDibits;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rate 3/4 confirmed data blocks encoded by an independent trellis encoder (ETSI TS 102 361-1 B.2.4, tables B.7-B.10)
 * and decoded by the DMR data message factory: the block round trips with its serial number and CRC-9 where the
 * block classes expect them.
 */
public class DataBlock3_4RateTrellisTest
{
    private static final DMRDataMessageFactory FACTORY = new DMRDataMessageFactory(new DMRCrcMaskManager(false));

    /**
     * Table B.7: trellis encoder state transition, [state][input tribit] to constellation point.
     */
    private static final int[][] STATE_TRANSITIONS = new int[][]
        {
            {0, 8, 4, 12, 2, 10, 6, 14}, {4, 12, 2, 10, 6, 14, 0, 8}, {1, 9, 5, 13, 3, 11, 7, 15},
            {5, 13, 3, 11, 7, 15, 1, 9}, {3, 11, 7, 15, 1, 9, 5, 13}, {7, 15, 1, 9, 5, 13, 3, 11},
            {2, 10, 6, 14, 0, 8, 4, 12}, {6, 14, 0, 8, 4, 12, 2, 10}
        };

    /**
     * Table B.8: constellation point to dibit pair symbols.
     */
    private static final int[][] CONSTELLATION = new int[][]
        {
            {1, -1}, {-1, -1}, {3, -3}, {-3, -3}, {-3, -1}, {3, -1}, {-1, -3}, {1, -3},
            {-3, 3}, {3, 3}, {-1, 1}, {1, 1}, {1, 3}, {-1, 3}, {3, 1}, {-3, 1}
        };

    /**
     * Symbol to dibit value (table 10.3): +3 = 01, +1 = 00, -1 = 10, -3 = 11.
     */
    private static int dibit(int symbol)
    {
        return switch(symbol)
        {
            case 3 -> 1;
            case 1 -> 0;
            case -1 -> 2;
            default -> 3;
        };
    }

    /**
     * Trellis encodes and interleaves a 144-bit block into the 196 transmitted payload bits.  The 48 tribits of the
     * block are followed by a zero tribit that flushes the encoder.  The encoder dibits are transmitted in the order
     * 0, 1, 8, 9 ... 96, 97, then 2, 3, 10, 11 ... 90, 91, then 4, 5 ... and then 6, 7 ... (tables B.9 and B.10).
     */
    private static CorrectedBinaryMessage encode(BinaryMessage block)
    {
        int[] encoded = new int[98];
        int state = 0;

        for(int x = 0; x < 49; x++)
        {
            int tribit = x < 48 ? block.getInt(x * 3, x * 3 + 2) : 0;
            int point = STATE_TRANSITIONS[state][tribit];
            encoded[2 * x] = dibit(CONSTELLATION[point][0]);
            encoded[2 * x + 1] = dibit(CONSTELLATION[point][1]);
            state = tribit;
        }

        int[] schedule = new int[98];
        int pointer = 0;

        for(int column = 0; column < 4; column++)
        {
            for(int index = 2 * column; index < 98; index += 8)
            {
                schedule[pointer++] = index;
                schedule[pointer++] = index + 1;
            }
        }

        CorrectedBinaryMessage transmitted = new CorrectedBinaryMessage(196);

        for(int x = 0; x < 98; x++)
        {
            int dibit = encoded[schedule[x]];
            transmitted.set(2 * x, (dibit & 2) != 0);
            transmitted.set(2 * x + 1, (dibit & 1) != 0);
        }

        return transmitted;
    }

    /**
     * Independent bitwise CRC-9 over the data bits then the serial number, inverted and masked for rate 3/4.
     */
    private static int crc9(BinaryMessage block)
    {
        int register = 0;

        for(int x = 0; x < 135; x++)
        {
            boolean bit = block.get(x < 128 ? x + 16 : x - 128);
            boolean feedback = (((register >> 8) & 1) == 1) ^ bit;
            register = (register << 1) & 0x1FF;

            if(feedback)
            {
                register ^= 0x059;
            }
        }

        return register ^ 0x1FF ^ 0x1FF;
    }

    private static BinaryMessage confirmedBlock(Random random)
    {
        BinaryMessage block = new BinaryMessage(144);
        block.load(0, 7, random.nextInt(128));

        for(int x = 16; x < 144; x++)
        {
            if(random.nextBoolean())
            {
                block.set(x);
            }
        }

        block.load(7, 9, crc9(block));
        return block;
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

    private static DataBlock decode(CorrectedBinaryMessage burst)
    {
        return assertInstanceOf(DataBlock3_4Rate.class, FACTORY.create(SYNC_PATTERN, burst, null, 0, 1));
    }

    @Test
    void confirmedBlocksRoundTrip()
    {
        Random random = new Random(42);

        for(int x = 0; x < 500; x++)
        {
            BinaryMessage block = confirmedBlock(random);
            DataBlock decoded = decode(burst(createBurst(encode(block), 1, DataType.RATE_3_OF_4_DATA)));
            assertEquals(block.toHexString(), decoded.getMessage().getSubMessage(0, 144).toHexString());
            assertEquals(block.getInt(0, 6), decoded.getDataBlockSerialNumber());
            assertTrue(decoded.checkConfirmedCRC(), block.toHexString());
            assertTrue(decoded.isValid(), block.toHexString());
        }
    }

    @Test
    void singleBitErrorsAreCorrected()
    {
        Random random = new Random(43);

        for(int x = 0; x < 20; x++)
        {
            BinaryMessage block = confirmedBlock(random);
            CorrectedBinaryMessage burst = burst(createBurst(encode(block), 1, DataType.RATE_3_OF_4_DATA));

            for(int dibit: getPayloadDibits())
            {
                for(int bit = 0; bit < 2; bit++)
                {
                    CorrectedBinaryMessage error = burst.getSubMessage(0, burst.size());
                    error.flip(2 * dibit + bit);
                    DataBlock decoded = decode(error);
                    String detail = block.toHexString() + " burst bit " + (2 * dibit + bit);
                    assertEquals(block.toHexString(), decoded.getMessage().getSubMessage(0, 144).toHexString(),
                        detail);
                    assertTrue(decoded.checkConfirmedCRC(), detail);
                }
            }
        }
    }
}
