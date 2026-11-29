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
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Uplink MAC-ACCESS PDU: signalling in a subslot, including random access
 */
public class MacAccess extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 1;
    private static final int ENCRYPTED = 2;
    private static final IntField ADDRESS_TYPE = IntField.range(3, 4);
    private static final IntField SSI = IntField.range(5, 28);
    private static final IntField EVENT_LABEL = IntField.range(5, 14);
    private static final IntField LENGTH_INDICATION = IntField.range(0, 4);
    private static final IntField RESERVATION_REQUIREMENT = IntField.range(1, 4);
    private int mLengthIndication = -1;
    private int mReservationRequirement = -1;
    private boolean mFragmentationStart;
    private final int mTmSduStart;

    public MacAccess(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context.withAddress(parseAddress(message), message.get(ENCRYPTED) ? 1 : 0));
        int pointer = getInt(ADDRESS_TYPE) == 1 ? 15 : 29;

        if(getMessage().get(pointer++))
        {
            if(getMessage().get(pointer++))
            {
                mFragmentationStart = getMessage().get(pointer);
                mReservationRequirement = getInt(RESERVATION_REQUIREMENT, pointer);
                pointer += 5;
            }
            else
            {
                mLengthIndication = getInt(LENGTH_INDICATION, pointer);
                pointer += 5;
            }
        }

        mTmSduStart = pointer;
    }

    private static TetraAddress parseAddress(CorrectedBinaryMessage message)
    {
        return switch(message.getInt(ADDRESS_TYPE))
        {
            case 1 -> new TetraAddress(TetraAddress.AddressType.EVENT_LABEL, 0, message.getInt(EVENT_LABEL), -1);
            case 2 -> new TetraAddress(TetraAddress.AddressType.USSI, message.getInt(SSI), -1, -1);
            case 3 -> new TetraAddress(TetraAddress.AddressType.SMI, message.getInt(SSI), -1, -1);
            default -> new TetraAddress(TetraAddress.AddressType.SSI, message.getInt(SSI), -1, -1);
        };
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    public int getLengthIndication()
    {
        return mLengthIndication;
    }

    public int getReservationRequirement()
    {
        return mReservationRequirement;
    }

    public boolean isStartOfFragmentation()
    {
        return mFragmentationStart;
    }

    @Override
    public int getPduLength()
    {
        if(mLengthIndication <= 0)
        {
            return length();
        }

        //Y1 = Z1 = 1 octet for π/4-DQPSK
        return Math.min(mLengthIndication * 8, length());
    }

    @Override
    public int getTmSduStart()
    {
        return mTmSduStart;
    }

    @Override
    public String getPduName()
    {
        return "MAC-ACCESS";
    }
}
