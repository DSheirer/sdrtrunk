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

package io.github.dsheirer.module.decode.dpmr.message.beacon;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import java.util.Collections;
import java.util.List;

/**
 * SYScast field (clause 5.5.32) of a Mode 3 beacon SYScast frame.  The frame carries three 17-bit fields: SYScast1 is
 * the system identity and SYScast2/SYScast3 are broadcasts identified by the SYTYPE field.
 */
public abstract class SysCastMessage extends DPMRMessage
{
    public static final int TYPE_CALL_TIMER_MS_TO_MS = 0;
    public static final int TYPE_CALL_TIMER_LINE_AND_DATA = 1;
    public static final int TYPE_REAL_TIME = 2;
    public static final int TYPE_CALLING_PARTY_MSB = 3;
    public static final int TYPE_CALLING_PARTY_LSB = 4;
    public static final int TYPE_COMMON_FRAME_COUNTER = 7;
    private static final IntField SYSCAST_TYPE = IntField.length3(0);
    private final int mIndex;

    /**
     * Constructs an instance
     * @param message 17-bit SYScast field
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    protected SysCastMessage(CorrectedBinaryMessage message, long timestamp, boolean valid, int index)
    {
        super(message, timestamp, valid);
        mIndex = index;
    }

    /**
     * SYScast type (SYTYPE) field value from a SYScast2 or SYScast3 field.
     */
    public static int getSysCastType(CorrectedBinaryMessage message)
    {
        return message.getInt(SYSCAST_TYPE);
    }

    /**
     * Index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    public int getIndex()
    {
        return mIndex;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    protected StringBuilder getMessageBuilder()
    {
        return super.getMessageBuilder().append(" SYSCAST").append(mIndex + 1);
    }
}
