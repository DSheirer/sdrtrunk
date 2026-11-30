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
 * Downlink MAC-RESOURCE PDU (π/4-DQPSK): addressed signalling, slot grants and channel allocations
 */
public class MacResource extends MacMessage
{
    private static final int FILL_BIT_INDICATION = 2;
    private static final int POSITION_OF_GRANT = 3;
    private static final IntField ENCRYPTION_MODE = IntField.range(4, 5);
    private static final int RANDOM_ACCESS_ACKNOWLEDGE = 6;
    private static final IntField LENGTH_INDICATION = IntField.range(7, 12);
    private static final IntField ADDRESS_TYPE = IntField.range(13, 15);
    //Address elements, relative to their start
    private static final IntField SSI = IntField.range(0, 23);
    private static final IntField EVENT_LABEL = IntField.range(0, 9);
    private static final IntField SSI_EVENT_LABEL = IntField.range(24, 33);
    private static final IntField SSI_USAGE_MARKER = IntField.range(24, 29);
    private static final IntField POWER_CONTROL = IntField.range(0, 3);
    private static final IntField SLOT_GRANT = IntField.range(0, 7);

    public static final int LENGTH_SECOND_HALF_STOLEN = 62;
    public static final int LENGTH_START_FRAGMENTATION = 63;

    private int mAddressEnd = 16;
    private int mPowerControl = -1;
    private int mSlotGrant = -1;
    private ChannelAllocation mChannelAllocation;
    private int mTmSduStart = -1;
    private TetraAddress mAddress = TetraAddress.NONE;

    public MacResource(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context.withAddress(parseAddress(message), message.getInt(ENCRYPTION_MODE)));
        mAddress = getContext().address();

        if(isNullPdu())
        {
            return;
        }

        mAddressEnd = 16 + switch(getInt(ADDRESS_TYPE))
        {
            case 2 -> 10;
            case 5, 7 -> 34;
            case 6 -> 30;
            default -> 24;
        };

        int pointer = mAddressEnd;

        if(getMessage().get(pointer++))
        {
            mPowerControl = getInt(POWER_CONTROL, pointer);
            pointer += 4;
        }

        if(getMessage().get(pointer++))
        {
            mSlotGrant = getInt(SLOT_GRANT, pointer);
            pointer += 8;
        }

        if(getMessage().get(pointer++))
        {
            //The channel allocation element is encrypted when the PDU is encrypted, so its length is unknown
            if(getEncryptionMode() != 0)
            {
                return;
            }

            mChannelAllocation = new ChannelAllocation(message, pointer);
            pointer += mChannelAllocation.getLength();
        }

        mTmSduStart = pointer;
    }

    private static TetraAddress parseAddress(CorrectedBinaryMessage message)
    {
        int type = message.getInt(ADDRESS_TYPE);
        int start = 16;

        return switch(type)
        {
            case 1 -> new TetraAddress(TetraAddress.AddressType.SSI, message.getInt(SSI, start), -1, -1);
            case 2 -> new TetraAddress(TetraAddress.AddressType.EVENT_LABEL, 0, message.getInt(EVENT_LABEL, start), -1);
            case 3 -> new TetraAddress(TetraAddress.AddressType.USSI, message.getInt(SSI, start), -1, -1);
            case 4 -> new TetraAddress(TetraAddress.AddressType.SMI, message.getInt(SSI, start), -1, -1);
            case 5 -> new TetraAddress(TetraAddress.AddressType.SSI_AND_EVENT_LABEL, message.getInt(SSI, start),
                message.getInt(SSI_EVENT_LABEL, start), -1);
            case 6 -> new TetraAddress(TetraAddress.AddressType.SSI_AND_USAGE_MARKER, message.getInt(SSI, start), -1,
                message.getInt(SSI_USAGE_MARKER, start));
            case 7 -> new TetraAddress(TetraAddress.AddressType.SMI_AND_EVENT_LABEL, message.getInt(SSI, start),
                message.getInt(SSI_EVENT_LABEL, start), -1);
            default -> TetraAddress.NONE;
        };
    }

    public boolean isNullPdu()
    {
        return getInt(ADDRESS_TYPE) == 0;
    }

    public TetraAddress getAddress()
    {
        return mAddress;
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

    public int getEncryptionMode()
    {
        return getInt(ENCRYPTION_MODE);
    }

    public boolean isRandomAccessAcknowledged()
    {
        return getMessage().get(RANDOM_ACCESS_ACKNOWLEDGE);
    }

    public int getLengthIndication()
    {
        return getInt(LENGTH_INDICATION);
    }

    public boolean isStartOfFragmentation()
    {
        return getLengthIndication() == LENGTH_START_FRAGMENTATION;
    }

    public boolean isSecondHalfStolen()
    {
        return getLengthIndication() == LENGTH_SECOND_HALF_STOLEN;
    }

    @Override
    public int getPduLength()
    {
        if(isNullPdu())
        {
            return 16;
        }

        int indication = getLengthIndication();

        if(indication == 0 || indication >= LENGTH_SECOND_HALF_STOLEN - 4)
        {
            return length();
        }

        return Math.min(indication * 8, length());
    }

    @Override
    public int getTmSduStart()
    {
        return mTmSduStart;
    }

    /**
     * Power control element value, or -1
     */
    public int getPowerControl()
    {
        return mPowerControl;
    }

    /**
     * Basic slot granting element value, or -1
     */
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
        return isNullPdu() ? "MAC-RESOURCE NULL" : "MAC-RESOURCE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(isRandomAccessAcknowledged())
        {
            sb.append(" RANDOM ACCESS ACK");
        }

        if(mSlotGrant >= 0)
        {
            sb.append(" SLOT GRANT:").append(mSlotGrant);
        }

        if(mChannelAllocation != null)
        {
            sb.append(' ').append(mChannelAllocation);
        }

        if(isStartOfFragmentation())
        {
            sb.append(" START OF FRAGMENTATION");
        }

        super.describe(sb);
    }
}
