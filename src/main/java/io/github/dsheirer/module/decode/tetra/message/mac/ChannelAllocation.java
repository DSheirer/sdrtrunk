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

/**
 * Channel allocation element of the MAC-RESOURCE and MAC-END PDUs (EN 300 392-2 clause 21.5.2)
 */
public class ChannelAllocation
{
    private static final IntField ALLOCATION_TYPE = IntField.range(0, 1);
    private static final IntField TIMESLOT_ASSIGNED = IntField.range(2, 5);
    private static final IntField UP_DOWNLINK_ASSIGNED = IntField.range(6, 7);
    private static final int CLCH_PERMISSION = 8;
    private static final int CELL_CHANGE = 9;
    private static final IntField CARRIER_NUMBER = IntField.range(10, 21);
    private static final int EXTENDED_CARRIER_NUMBERING = 22;
    //Conditional elements, relative to their start
    private static final IntField FREQUENCY_BAND = IntField.range(0, 3);
    private static final IntField OFFSET = IntField.range(4, 5);
    private static final IntField DUPLEX_SPACING = IntField.range(6, 8);
    private static final int REVERSE_OPERATION = 9;
    private static final IntField TWO_BITS = IntField.range(0, 1);
    private static final IntField THREE_BITS = IntField.range(0, 2);

    private final CorrectedBinaryMessage mMessage;
    private final int mStart;
    private final int mLength;
    private int mExtendedStart = -1;

    public ChannelAllocation(CorrectedBinaryMessage message, int start)
    {
        mMessage = message;
        mStart = start;
        int pointer = start + 23;

        if(message.get(start + EXTENDED_CARRIER_NUMBERING))
        {
            mExtendedStart = pointer;
            pointer += 10;
        }

        int monitoring = message.getInt(TWO_BITS, pointer);
        pointer += 2;

        if(monitoring == 0)
        {
            pointer += 2; //Frame 18 monitoring pattern
        }

        if(message.getInt(UP_DOWNLINK_ASSIGNED, start) == 0)
        {
            //Augmented channel allocation: assignment, bandwidth and modulation mode
            pointer += 2 + 3;
            pointer += 3; //Modulation mode
            //Max uplink QAM modulation level or reserved, conforming channel status, link imbalance, BS power
            pointer += 3 + 3 + 4 + 5;
            int napping = message.getInt(TWO_BITS, pointer);
            pointer += 2;

            if(napping == 1)
            {
                pointer += 11;
            }

            pointer += 4; //Reserved

            if(message.get(pointer++))
            {
                pointer += 16; //Conditional element A
            }

            if(message.get(pointer++))
            {
                pointer += 16; //Conditional element B
            }

            pointer++; //Further augmentation flag
        }

        mLength = pointer - start;
    }

    /**
     * Length of the element in bits
     */
    public int getLength()
    {
        return mLength;
    }

    /**
     * 0 replace, 1 additional, 2 quit and go, 3 replace with carrier signalling channel in slot 1
     */
    public int getAllocationType()
    {
        return mMessage.getInt(ALLOCATION_TYPE, mStart);
    }

    /**
     * Bitmap of assigned timeslots where the most significant of the four bits is timeslot 1.  Zero directs the mobile
     * to the common control channel.
     */
    public int getTimeslotBitmap()
    {
        return mMessage.getInt(TIMESLOT_ASSIGNED, mStart);
    }

    public boolean hasTimeslot(int timeslot)
    {
        return (getTimeslotBitmap() & (0x8 >> (timeslot - 1))) != 0;
    }

    /**
     * 0 augmented, 1 downlink only, 2 uplink only, 3 both
     */
    public int getUpDownlinkAssigned()
    {
        return mMessage.getInt(UP_DOWNLINK_ASSIGNED, mStart);
    }

    public boolean isClchPermitted()
    {
        return mMessage.get(mStart + CLCH_PERMISSION);
    }

    public boolean isCellChange()
    {
        return mMessage.get(mStart + CELL_CHANGE);
    }

    public int getCarrierNumber()
    {
        return mMessage.getInt(CARRIER_NUMBER, mStart);
    }

    public boolean hasExtendedCarrierNumbering()
    {
        return mExtendedStart >= 0;
    }

    public int getFrequencyBand()
    {
        return mExtendedStart >= 0 ? mMessage.getInt(FREQUENCY_BAND, mExtendedStart) : -1;
    }

    public int getOffset()
    {
        return mExtendedStart >= 0 ? mMessage.getInt(OFFSET, mExtendedStart) : -1;
    }

    public int getDuplexSpacing()
    {
        return mExtendedStart >= 0 ? mMessage.getInt(DUPLEX_SPACING, mExtendedStart) : -1;
    }

    public boolean isReverseOperation()
    {
        return mExtendedStart >= 0 && mMessage.get(mExtendedStart + REVERSE_OPERATION);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("CHANNEL ALLOCATION CARRIER:").append(getCarrierNumber());
        sb.append(" TIMESLOTS:");

        for(int timeslot = 1; timeslot <= 4; timeslot++)
        {
            if(hasTimeslot(timeslot))
            {
                sb.append(timeslot);
            }
        }

        if(getTimeslotBitmap() == 0)
        {
            sb.append("CONTROL");
        }

        if(hasExtendedCarrierNumbering())
        {
            sb.append(" BAND:").append(getFrequencyBand()).append(" OFFSET:").append(getOffset());
        }

        if(isCellChange())
        {
            sb.append(" CELL CHANGE");
        }

        return sb.toString();
    }
}
