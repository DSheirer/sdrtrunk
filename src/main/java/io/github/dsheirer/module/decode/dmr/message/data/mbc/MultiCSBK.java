/*
 * *****************************************************************************
 *  Copyright (C) 2014-2020 Dennis Sheirer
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
import io.github.dsheirer.edac.CRCDMR;
import io.github.dsheirer.module.decode.dmr.message.data.csbk.CSBKMessage;
import io.github.dsheirer.module.decode.dmr.message.data.header.MBCHeader;

import java.util.ArrayList;
import java.util.List;

/**
 * Reassembled Multi-Block CSBK Message
 */
public abstract class MultiCSBK extends CSBKMessage
{
    private static final int BLOCK_LENGTH = 96;

    protected List<MBCContinuationBlock> mBlocks;

    /**
     * Constructs an instance
     *
     * @param header for the MBC sequence
     * @param continuationBlocks for the message
     */
    public MultiCSBK(MBCHeader header, List<MBCContinuationBlock> continuationBlocks)
    {
        super(header.getSyncPattern(), header.getMessage(), header.getCACH(), header.getSlotType(),
              header.getTimestamp(), header.getTimeslot());

        mBlocks = continuationBlocks;

        if(mBlocks == null)
        {
            mBlocks = new ArrayList<>();
        }

        checkCRC();
    }

    /**
     * Checks the MBC header CRC and the MBC last block CRC and sets the message valid flag according to the results.
     * The header CRC covers the header and uses the MBC header data type CRC mask.  The last block CRC covers all of
     * the continuation blocks (intermediate blocks and the last block) and uses no mask (ETSI TS 102 361-1 7.4.0 and
     * B.3.12).
     */
    @Override
    public void checkCRC()
    {
        int headerCorrectedBitCount = CRCDMR.correctCCITT80(getMessage(), 0, 80, MBC_HEADER_CRC_MASK);
        setValid(headerCorrectedBitCount < 2 && isLastBlockCRCValid());
    }

    /**
     * Checks the CRC carried in the last block over the concatenated continuation blocks.
     * @return true if there is at least one continuation block and the CRC passes
     */
    private boolean isLastBlockCRCValid()
    {
        if(mBlocks.isEmpty())
        {
            return false;
        }

        BinaryMessage combined = new BinaryMessage(BLOCK_LENGTH * mBlocks.size());

        for(int block = 0; block < mBlocks.size(); block++)
        {
            BinaryMessage message = mBlocks.get(block).getMessage();

            for(int x = 0; x < BLOCK_LENGTH; x++)
            {
                if(message.get(x))
                {
                    combined.set(block * BLOCK_LENGTH + x);
                }
            }
        }

        return CRCDMR.checkCCITT(combined, combined.size() - 16, MBC_LAST_BLOCK_CRC_MASK);
    }
}
