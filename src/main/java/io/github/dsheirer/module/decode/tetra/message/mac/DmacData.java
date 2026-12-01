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
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMAC-DATA PDU: signalling in a DM normal burst
 */
public class DmacData extends DmacMessage
{
    private static final int FILL_BIT_INDICATION = 2;
    private static final int SECOND_HALF_STOLEN = 3;
    private static final int FRAGMENTATION_FLAG = 4;
    private static final int NULL_PDU = 5;
    private static final IntField FRAME_COUNTDOWN = IntField.range(6, 7);
    private static final IntField ENCRYPTION_STATE = IntField.range(8, 9);

    public DmacData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);

        if(!isNullPdu())
        {
            setFrameCountdown(getInt(FRAME_COUNTDOWN));
            parseAddresses(10, true, getInt(ENCRYPTION_STATE));
        }
    }

    public boolean isSecondHalfStolen()
    {
        return getMessage().get(SECOND_HALF_STOLEN);
    }

    public boolean isFragmentationStart()
    {
        return getMessage().get(FRAGMENTATION_FLAG);
    }

    public boolean isNullPdu()
    {
        return getMessage().get(NULL_PDU);
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    @Override
    public String getPduName()
    {
        return isNullPdu() ? "DMAC-DATA NULL" : "DMAC-DATA";
    }
}
