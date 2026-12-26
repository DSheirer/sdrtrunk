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
 * Downlink MAC-END PDU: final fragment of a TM-SDU
 */
public class MacEnd extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 3;
    private static final int POSITION_OF_GRANT = 4;
    private static final IntField LENGTH_INDICATION = IntField.range(5, 10);
    private static final IntField SLOT_GRANT = IntField.range(0, 7);
    private int mSlotGrant = -1;
    private ChannelAllocation mChannelAllocation;
    private int mTmSduStart = -1;

    /**
     * Constructs an instance
     * @param message starting at the first bit of the PDU
     * @param context with the address and encryption mode of the MAC-RESOURCE that started the fragmentation
     */
    public MacEnd(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 11;

        if(getMessage().get(pointer++))
        {
            mSlotGrant = getInt(SLOT_GRANT, pointer);
            pointer += 8;
        }

        if(getMessage().get(pointer++))
        {
            //The channel allocation element is encrypted with the TM-SDU, so its length is unknown
            if(context.isEncrypted())
            {
                return;
            }

            mChannelAllocation = new ChannelAllocation(message, pointer);
            pointer += mChannelAllocation.getLength();
        }

        mTmSduStart = pointer;
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    public boolean isGrantOnAllocatedChannel()
    {
        return getMessage().get(POSITION_OF_GRANT);
    }

    public int getLengthIndication()
    {
        return getInt(LENGTH_INDICATION);
    }

    @Override
    public int getPduLength()
    {
        int indication = getLengthIndication();
        return indication == 0 ? length() : Math.min(indication * 8, length());
    }

    @Override
    public int getTmSduStart()
    {
        return mTmSduStart;
    }

    public int getSlotGrant()
    {
        return mSlotGrant;
    }

    /**
     * Channel allocation, or null
     */
    public ChannelAllocation getChannelAllocation()
    {
        return mChannelAllocation;
    }

    @Override
    public String getPduName()
    {
        return "MAC-END";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(mChannelAllocation != null)
        {
            sb.append(' ').append(mChannelAllocation);
        }

        super.describe(sb);
    }
}
