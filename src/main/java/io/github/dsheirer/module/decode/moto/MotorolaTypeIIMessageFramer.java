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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.moto.message.OutboundSignallingWord;

/**
 * Motorola Type II control channel message framer.  Detects the 8-bit sync pattern in a stream of symbols and collects
 * the frame of 76 bits that follows it.
 *
 * The control channel sends words back to back, so each frame is followed by the sync pattern of the next.  The sync
 * pattern is short and occurs by chance, so the framer only produces a frame that is followed by a sync pattern.
 */
public class MotorolaTypeIIMessageFramer
{
    private static final int SYNC = 0xAC;
    private static final int SYNC_MASK = 0xFF;
    private static final int SYNC_LENGTH = 8;
    private int mSyncRegister;
    private CorrectedBinaryMessage mFrame;
    private int mFramePointer;

    /**
     * Processes a symbol.
     * @param bit value of the symbol
     * @return frame that the symbol completes: 76 bits that are followed by the sync pattern, or null.
     */
    public CorrectedBinaryMessage process(boolean bit)
    {
        mSyncRegister = ((mSyncRegister << 1) | (bit ? 1 : 0)) & SYNC_MASK;

        if(mFrame == null)
        {
            if(mSyncRegister == SYNC)
            {
                mFrame = new CorrectedBinaryMessage(OutboundSignallingWord.FRAME_LENGTH);
                mFramePointer = 0;
            }

            return null;
        }

        if(mFramePointer < OutboundSignallingWord.FRAME_LENGTH)
        {
            if(bit)
            {
                mFrame.set(mFramePointer);
            }

            mFramePointer++;
            return null;
        }

        if(++mFramePointer < OutboundSignallingWord.FRAME_LENGTH + SYNC_LENGTH)
        {
            return null;
        }

        //The sync pattern that follows the frame is also the sync pattern of the next frame
        CorrectedBinaryMessage frame = null;

        if(mSyncRegister == SYNC)
        {
            frame = mFrame;
            mFrame = new CorrectedBinaryMessage(OutboundSignallingWord.FRAME_LENGTH);
            mFramePointer = 0;
        }
        else
        {
            mFrame = null;
        }

        return frame;
    }
}
