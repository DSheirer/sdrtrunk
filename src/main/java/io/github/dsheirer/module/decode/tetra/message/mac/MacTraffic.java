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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * MAC-TRAFFIC: a traffic slot (TCH) of user plane data.  The binary message contains the 432 (or 216 for a half slot)
 * descrambled type-4 bits, which for speech (TCH/S) are the input to the speech channel decoder of EN 300 395-2.  The
 * soft bits for the same type-4 bits are also available so that the speech channel decoder can use soft decisions.
 *
 * A half slot is the second half (block 2) of a slot whose first half was stolen for signalling (STCH).
 */
public class MacTraffic extends MacMessage
{
    private final boolean mHalfSlot;
    private final float[] mSoftBits;

    /**
     * Constructs an instance
     * @param message containing the descrambled type-4 bits
     * @param context for the slot
     * @param halfSlot true when the message is block 2 of a slot whose block 1 was stolen
     * @param softBits descrambled type-4 soft bits where positive is a one, or null when unavailable
     */
    public MacTraffic(CorrectedBinaryMessage message, TetraContext context, boolean halfSlot, float[] softBits)
    {
        super(message, context);
        mHalfSlot = halfSlot;
        mSoftBits = softBits;
    }

    public boolean isHalfSlot()
    {
        return mHalfSlot;
    }

    /**
     * Descrambled type-4 soft bits, approximately unit magnitude, where a positive value is a one.
     * @return soft bits, or null when unavailable
     */
    public float[] getSoftBits()
    {
        return mSoftBits;
    }

    @Override
    public String getPduName()
    {
        return mHalfSlot ? "MAC-TRAFFIC HALF SLOT" : "MAC-TRAFFIC";
    }
}
