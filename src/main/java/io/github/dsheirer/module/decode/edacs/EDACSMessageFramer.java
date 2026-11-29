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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;

/**
 * EDACS control channel message framer.  Detects the 48-bit sync pattern in a stream of symbols and creates a message
 * from the 240 bits that follow it.
 *
 * The sync pattern is 0x555557125555, or its inverse when the polarity of the symbols is inverted.  The framer
 * requires the complete sync pattern, as DSD-FME does: the dotting at the start of the pattern is not a safe frame
 * boundary, because a misaligned frame can pass error detection as a channel grant.
 */
public class EDACSMessageFramer
{
    private static final long SYNC = 0x555557125555L;
    private static final long SYNC_INVERTED = 0xAAAAEA8AAAAAL;
    private static final long SYNC_MASK = 0xFFFFFFFFFFFFL;
    private final boolean mEsk;
    private long mSyncRegister;
    private CorrectedBinaryMessage mFrame;
    private int mFramePointer;
    private boolean mInverted;

    /**
     * Constructs an instance
     * @param esk true if the control channel uses EDACS Security Key (ESK)
     */
    public EDACSMessageFramer(boolean esk)
    {
        mEsk = esk;
    }

    /**
     * Processes a symbol.
     * @param bit value of the symbol
     * @return message that the symbol completes and that passes error detection, or null.
     */
    public EDACSExtendedAddressingMessage process(boolean bit)
    {
        mSyncRegister = ((mSyncRegister << 1) | (bit ? 1 : 0)) & SYNC_MASK;

        if(mFrame != null)
        {
            if(bit ^ mInverted)
            {
                mFrame.set(mFramePointer);
            }

            if(++mFramePointer >= EDACSExtendedAddressingMessage.FRAME_LENGTH)
            {
                EDACSExtendedAddressingMessage message = EDACSMessageFactory.create(mFrame, mEsk,
                    System.currentTimeMillis());
                mFrame = null;
                return message.isValid() ? message : null;
            }
        }
        else if(mSyncRegister == SYNC || mSyncRegister == SYNC_INVERTED)
        {
            mInverted = mSyncRegister == SYNC_INVERTED;
            mFrame = new CorrectedBinaryMessage(EDACSExtendedAddressingMessage.FRAME_LENGTH);
            mFramePointer = 0;
        }

        return null;
    }
}
