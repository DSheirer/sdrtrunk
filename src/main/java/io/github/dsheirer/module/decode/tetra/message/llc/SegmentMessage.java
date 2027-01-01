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

package io.github.dsheirer.module.decode.tetra.message.llc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Advanced link data segment.  A TL-SDU is reassembled from its segments by the segment number.
 */
public abstract class SegmentMessage extends LlcMessage
{
    protected SegmentMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public abstract boolean isFinalSegment();

    /**
     * N(S): TL-SDU number
     */
    public abstract int getSequenceNumber();

    /**
     * S(S): segment number within the TL-SDU
     */
    public abstract int getSegmentNumber();

    /**
     * Indicates if this is a segment of an unacknowledged TL-SDU (AL-UDATA/AL-UFINAL or AL-X-UDATA/AL-X-UFINAL),
     * which is numbered separately from the acknowledged ones
     */
    public boolean isUnacknowledged()
    {
        return getLlcPduType() == 10 || (getLlcPduType() == 13 && getMessage().getInt(4, 5) == 1);
    }

    /**
     * Marks this segment invalid: it completed a TL-SDU that failed its frame check sequence
     */
    public void setFrameCheckSequenceFailed()
    {
        setValid(false);
    }

    /**
     * Advanced link number, zero for the original advanced link
     */
    public int getLinkNumber()
    {
        return 0;
    }
}
