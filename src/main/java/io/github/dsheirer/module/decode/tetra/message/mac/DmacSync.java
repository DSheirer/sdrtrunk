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
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressing;

/**
 * DMAC-SYNC PDU in the DM synchronization burst (EN 300 396-3 clause 9.1.1).  The binary message is the 60 bit SCH/S
 * block followed by the 124 bit SCH/H block.
 */
public class DmacSync extends DmacMessage
{
    private static final IntField SYSTEM_CODE = IntField.range(0, 3);
    private static final IntField SYNC_PDU_TYPE = IntField.range(4, 5);
    private static final IntField COMMUNICATION_TYPE = IntField.range(6, 7);
    private static final IntField AB_CHANNEL_USAGE = IntField.range(10, 11);
    private static final IntField SLOT_NUMBER = IntField.range(12, 13);
    private static final IntField FRAME_NUMBER = IntField.range(14, 18);
    private static final IntField ENCRYPTION_STATE = IntField.range(19, 20);
    //SCH/H
    private static final int FILL_BIT_INDICATION = 70;
    private static final int FRAGMENTATION_FLAG = 71;
    private static final int SCH_H_ELEMENTS_START = 72;
    private static final IntField NUMBER_OF_SCH_F_SLOTS = IntField.range(0, 3);
    private static final IntField FRAME_COUNTDOWN = IntField.range(0, 1);
    private int mNumberOfSchFSlots;

    public DmacSync(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = SCH_H_ELEMENTS_START;

        if(getMessage().get(FRAGMENTATION_FLAG))
        {
            mNumberOfSchFSlots = getInt(NUMBER_OF_SCH_F_SLOTS, pointer);
            pointer += 4;
        }

        setFrameCountdown(getInt(FRAME_COUNTDOWN, pointer));
        parseAddresses(pointer + 2, getCommunicationType() < 2, getInt(ENCRYPTION_STATE));
    }

    public int getSystemCode()
    {
        return getInt(SYSTEM_CODE);
    }

    public int getSyncPduType()
    {
        return getInt(SYNC_PDU_TYPE);
    }

    /**
     * 0 direct, 1 via repeater, 2 via gateway, 3 via repeater/gateway
     */
    public int getCommunicationType()
    {
        return getInt(COMMUNICATION_TYPE);
    }

    public int getAbChannelUsage()
    {
        return getInt(AB_CHANNEL_USAGE);
    }

    /**
     * Slot number 1 - 4
     */
    public int getSlotNumber()
    {
        return getInt(SLOT_NUMBER) + 1;
    }

    public int getFrameNumber()
    {
        return getInt(FRAME_NUMBER);
    }

    public boolean isFragmentationStart()
    {
        return getMessage().get(FRAGMENTATION_FLAG);
    }

    public int getNumberOfSchFSlots()
    {
        return mNumberOfSchFSlots;
    }

    @Override
    protected boolean hasFillBits()
    {
        return getMessage().get(FILL_BIT_INDICATION);
    }

    @Override
    public String getPduName()
    {
        return "DMAC-SYNC";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" SLOT:").append(getSlotNumber()).append(" FRAME:").append(getFrameNumber());
        super.describe(sb);
    }
}
