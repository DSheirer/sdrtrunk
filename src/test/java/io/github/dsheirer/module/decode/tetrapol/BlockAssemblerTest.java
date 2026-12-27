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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameType;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the single, bi-block and multi-block data unit assembly, including recovery of a lost block from the parity.
 */
public class BlockAssemblerTest
{
    private final Random mRandom = new Random(1234);

    private boolean[] randomData()
    {
        boolean[] data = new boolean[64];

        for(int x = 0; x < 64; x++)
        {
            data[x] = mRandom.nextBoolean();
        }

        return data;
    }

    private static Frame frame(int flag, boolean[] data, boolean valid)
    {
        boolean[] payload = new boolean[Frame.DATA_PAYLOAD_LENGTH];
        payload[0] = (flag & 1) != 0;
        payload[1] = (flag & 2) != 0;
        System.arraycopy(data, 0, payload, 2, 64);
        return new Frame(FrameType.DATA, payload, valid, 0, 1, 0);
    }

    private static boolean[] parity(boolean[]... blocks)
    {
        boolean[] parity = new boolean[64];

        for(boolean[] block : blocks)
        {
            for(int x = 0; x < 64; x++)
            {
                parity[x] ^= block[x];
            }
        }

        return parity;
    }

    private static boolean[] concat(boolean[]... blocks)
    {
        boolean[] all = new boolean[blocks.length * 64];

        for(int x = 0; x < blocks.length; x++)
        {
            System.arraycopy(blocks[x], 0, all, x * 64, 64);
        }

        return all;
    }

    @Test
    public void singleBlock()
    {
        BlockAssembler assembler = new BlockAssembler();
        boolean[] data = randomData();
        BlockAssembler.DataUnit unit = assembler.push(frame(0, data, true));
        assertNotNull(unit);
        assertEquals(1, unit.blockCount());
        assertArrayEquals(data, unit.bits());
        assertNull(assembler.push(frame(0, data, false)), "Invalid single block");
    }

    @Test
    public void biBlock()
    {
        BlockAssembler assembler = new BlockAssembler();
        boolean[] a = randomData();
        boolean[] b = randomData();
        assertNull(assembler.push(frame(1, a, true)));
        BlockAssembler.DataUnit unit = assembler.push(frame(3, b, true));
        assertNotNull(unit);
        assertEquals(2, unit.blockCount());
        assertArrayEquals(concat(a, b), unit.bits());
    }

    @Test
    public void multiBlock()
    {
        for(int dataBlocks = 2; dataBlocks <= 6; dataBlocks++)
        {
            boolean[][] blocks = new boolean[dataBlocks][];

            for(int x = 0; x < dataBlocks; x++)
            {
                blocks[x] = randomData();
            }

            //Flags: 1, 2, 3..., 2, 1(parity)
            int[] flags = new int[dataBlocks + 1];
            flags[0] = 1;

            for(int x = 1; x < dataBlocks; x++)
            {
                flags[x] = (x == 1 || x == dataBlocks - 1) ? 2 : 3;
            }

            flags[dataBlocks] = 1;

            //Intact, then each block lost in turn (including the parity block)
            for(int lost = -1; lost <= dataBlocks; lost++)
            {
                BlockAssembler assembler = new BlockAssembler();
                BlockAssembler.DataUnit unit = null;

                for(int x = 0; x <= dataBlocks; x++)
                {
                    boolean[] data = x < dataBlocks ? blocks[x] : parity(blocks);
                    unit = assembler.push(frame(flags[x], data, x != lost));

                    if(x < dataBlocks)
                    {
                        assertNull(unit, "Blocks:" + dataBlocks + " lost:" + lost + " frame:" + x);
                    }
                }

                if(lost == 0 || lost == dataBlocks)
                {
                    //The first block identifies the start of the data unit and can't be recovered, and a lost parity
                    //block is indistinguishable from a lost pre-final block until the next data unit starts
                    continue;
                }

                assertNotNull(unit, "Blocks:" + dataBlocks + " lost:" + lost);
                assertEquals(dataBlocks + 1, unit.blockCount());
                assertArrayEquals(concat(blocks), unit.bits(), "Blocks:" + dataBlocks + " lost:" + lost);
                assertEquals(lost >= 0 && lost < dataBlocks, unit.corrected());
            }
        }
    }

    @Test
    public void multiBlockParityError()
    {
        BlockAssembler assembler = new BlockAssembler();
        boolean[] a = randomData();
        boolean[] b = randomData();
        boolean[] badParity = parity(a, b);
        badParity[5] = !badParity[5];
        assembler.push(frame(1, a, true));
        assembler.push(frame(2, b, true));
        assertNull(assembler.push(frame(1, badParity, true)));
    }

    @Test
    public void resynchronizesAfterBrokenSequence()
    {
        BlockAssembler assembler = new BlockAssembler();
        boolean[] a = randomData();
        //Orphan continuation block followed by a single block
        assertNull(assembler.push(frame(3, a, true)));
        BlockAssembler.DataUnit unit = assembler.push(frame(0, a, true));
        assertNotNull(unit);
        assertEquals(1, unit.blockCount());
        //Start of a bi-block interrupted by a single block
        assertNull(assembler.push(frame(1, a, true)));
        unit = assembler.push(frame(0, a, true));
        assertNotNull(unit);
        assertEquals(1, unit.blockCount());
        assertFalse(unit.corrected());
        assertTrue(assembler.getFrameCount() == 0);
    }
}
