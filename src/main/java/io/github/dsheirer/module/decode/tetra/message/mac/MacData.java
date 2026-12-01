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
 * Uplink MAC-DATA PDU: signalling in a full slot or on the uplink stealing channel
 */
public class MacData extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 2;
    private static final int ENCRYPTED = 3;
    private static final IntField ADDRESS_TYPE = IntField.range(4, 5);
    private static final IntField SSI = IntField.range(6, 29);
    private static final IntField EVENT_LABEL = IntField.range(6, 15);
    private static final IntField LENGTH_INDICATION = IntField.range(0, 5);
    private static final IntField RESERVATION_REQUIREMENT = IntField.range(1, 4);
    private int mLengthIndication = -1;
    private int mReservationRequirement = -1;
    private boolean mFragmentationStart;
    private final int mTmSduStart;

    public MacData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context.withAddress(parseAddress(message), message.get(ENCRYPTED) ? 1 : 0));
        int pointer = getInt(ADDRESS_TYPE) == 1 ? 16 : 30;

        if(getMessage().get(pointer++))
        {
            mFragmentationStart = getMessage().get(pointer);
            mReservationRequirement = getInt(RESERVATION_REQUIREMENT, pointer);
        }
        else
        {
            mLengthIndication = getInt(LENGTH_INDICATION, pointer);
        }

        mTmSduStart = pointer + 6;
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
        return mFragmentationStart || mLengthIndication == 63;
    }

    @Override
    public int getPduLength()
    {
        if(mLengthIndication <= 0 || mLengthIndication >= 62)
        {
            return length();
        }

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
        return "MAC-DATA";
    }
}
