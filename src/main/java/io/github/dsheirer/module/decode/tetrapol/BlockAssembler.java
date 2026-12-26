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
import java.util.ArrayList;
import java.util.List;

/**
 * Assembles data frames (blocks) of a logical channel into data units using the frame flag numbers (FN) per
 * PAS 0001-3-3 6.2:
 *
 * - Single block: FN 0
 * - Bi-block: FN 1, 3
 * - Multi-block: FN 1, 2, (2|3)..., 2, 1 where the final block is the exclusive-or parity of the preceding data blocks.
 *   One lost (invalid) block of a multi-block is recovered from the parity block.
 *
 * Data units are returned as the 64 data bits of each data block in transmission order.
 */
public class BlockAssembler
{
    private static final int DATA_BITS = 64;
    private static final int MAX_BLOCKS = 32;
    private final List<Frame> mFrames = new ArrayList<>();
    private final List<Integer> mFlags = new ArrayList<>();
    private int mErrorCount;

    /**
     * Result of a completed data unit.
     * @param bits data bits in transmission order (64 per data block)
     * @param blockCount number of frames in the data unit, including the parity block
     * @param corrected indicates that a lost block was recovered from the parity block
     * @param timestamp of the final frame
     */
    public record DataUnit(boolean[] bits, int blockCount, boolean corrected, long timestamp)
    {
    }

    /**
     * Resets the assembler
     */
    public void reset()
    {
        mFrames.clear();
        mFlags.clear();
        mErrorCount = 0;
    }

    /**
     * Number of frames currently held
     */
    public int getFrameCount()
    {
        return mFrames.size();
    }

    /**
     * Processes the data frame.
     * @param frame to process (valid or invalid data frame)
     * @return completed data unit or null
     */
    public DataUnit push(Frame frame)
    {
        return push(frame, true);
    }

    private DataUnit push(Frame frame, boolean allowRetry)
    {
        if(mFrames.size() >= MAX_BLOCKS)
        {
            reset();
        }

        boolean broken = !frame.isValid();

        if(broken)
        {
            mErrorCount++;

            //The first block identifies the start of a data unit and only one lost block can be recovered
            if(mFrames.isEmpty() || mErrorCount > 1)
            {
                reset();
                return null;
            }
        }

        int fn = broken ? -1 : frame.getFlagNumber();
        mFrames.add(frame);
        mFlags.add(fn);
        int count = mFrames.size();

        if(count == 1)
        {
            switch(fn)
            {
                case 0:
                    return complete(false);
                case 1:
                    return null;
                default:
                    //Orphan continuation block
                    reset();
                    return null;
            }
        }

        if(broken)
        {
            //Lost block: wait for the following blocks.  A lost bi-block second block is dropped by the next frame.
            return null;
        }

        int previous = mFlags.get(count - 2);
        boolean previousBroken = previous < 0;

        switch(fn)
        {
            case 3:
                if(count == 2)
                {
                    //Bi-block
                    return complete(false);
                }

                if(previous == 2 || previous == 3 || previousBroken)
                {
                    return null;
                }

                return retry(frame, allowRetry);
            case 2:
                if(count == 2 || previous == 2 || previous == 3 || previousBroken)
                {
                    return null;
                }

                return retry(frame, allowRetry);
            case 1:
                //Final (parity) block of a multi-block that follows the pre-final block (FN 2)
                if(count >= 3 && (previous == 2 || previousBroken))
                {
                    return complete(true);
                }

                return retry(frame, allowRetry);
            default:
                return retry(frame, allowRetry);
        }
    }

    /**
     * Resets and processes the frame again as the start of a new data unit.
     */
    private DataUnit retry(Frame frame, boolean allowRetry)
    {
        reset();
        return allowRetry ? push(frame, false) : null;
    }

    /**
     * Completes the data unit
     * @param multiBlock indicates a multi-block data unit with a trailing parity block
     */
    private DataUnit complete(boolean multiBlock)
    {
        int count = mFrames.size();
        int dataBlocks = multiBlock ? count - 1 : count;
        boolean corrected = false;

        if(multiBlock)
        {
            int brokenIndex = -1;

            for(int x = 0; x < count; x++)
            {
                if(mFlags.get(x) < 0)
                {
                    brokenIndex = x;
                    break;
                }
            }

            if(brokenIndex < 0)
            {
                //Verify the parity of the data bits
                for(int bit = 0; bit < DATA_BITS; bit++)
                {
                    boolean parity = false;

                    for(Frame frame : mFrames)
                    {
                        parity ^= frame.getDataBit(bit);
                    }

                    if(parity)
                    {
                        reset();
                        return null;
                    }
                }
            }
            else if(brokenIndex < count - 1)
            {
                corrected = true;
            }

            boolean[] bits = new boolean[dataBlocks * DATA_BITS];

            for(int block = 0; block < dataBlocks; block++)
            {
                for(int bit = 0; bit < DATA_BITS; bit++)
                {
                    boolean value;

                    if(block == brokenIndex)
                    {
                        value = false;

                        for(int other = 0; other < count; other++)
                        {
                            if(other != brokenIndex)
                            {
                                value ^= mFrames.get(other).getDataBit(bit);
                            }
                        }
                    }
                    else
                    {
                        value = mFrames.get(block).getDataBit(bit);
                    }

                    bits[block * DATA_BITS + bit] = value;
                }
            }

            long timestamp = mFrames.get(count - 1).getTimestamp();
            reset();
            return new DataUnit(bits, count, corrected, timestamp);
        }

        boolean[] bits = new boolean[dataBlocks * DATA_BITS];

        for(int block = 0; block < dataBlocks; block++)
        {
            for(int bit = 0; bit < DATA_BITS; bit++)
            {
                bits[block * DATA_BITS + bit] = mFrames.get(block).getDataBit(bit);
            }
        }

        long timestamp = mFrames.get(count - 1).getTimestamp();
        reset();
        return new DataUnit(bits, count, false, timestamp);
    }
}
