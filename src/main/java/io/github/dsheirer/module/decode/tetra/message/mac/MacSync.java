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
import io.github.dsheirer.module.decode.tetra.message.mle.DMleSync;

/**
 * SYNC PDU broadcast on the BSCH in the synchronization burst
 */
public class MacSync extends MacMessage
{
    private static final IntField SYSTEM_CODE = IntField.range(0, 3);
    private static final IntField COLOUR_CODE = IntField.range(4, 9);
    private static final IntField TIMESLOT_NUMBER = IntField.range(10, 11);
    private static final IntField FRAME_NUMBER = IntField.range(12, 16);
    private static final IntField MULTIFRAME_NUMBER = IntField.range(17, 22);
    private static final IntField SHARING_MODE = IntField.range(23, 24);
    private static final IntField TS_RESERVED_FRAMES = IntField.range(25, 27);
    private static final int U_PLANE_DTX = 28;
    private static final int FRAME_18_EXTENSION = 29;
    private static final int MLE_START = 31;
    private final DMleSync mMleSync;

    public MacSync(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        mMleSync = new DMleSync(getRemainder(MLE_START), context);
    }

    public int getSystemCode()
    {
        return getInt(SYSTEM_CODE);
    }

    public int getColourCode()
    {
        return getInt(COLOUR_CODE);
    }

    /**
     * Timeslot 1 - 4
     */
    public int getTimeslotNumber()
    {
        return getInt(TIMESLOT_NUMBER) + 1;
    }

    public int getFrameNumber()
    {
        return getInt(FRAME_NUMBER);
    }

    public int getMultiframeNumber()
    {
        return getInt(MULTIFRAME_NUMBER);
    }

    public int getSharingMode()
    {
        return getInt(SHARING_MODE);
    }

    public int getTsReservedFrames()
    {
        return getInt(TS_RESERVED_FRAMES);
    }

    public boolean isUPlaneDtxAllowed()
    {
        return getMessage().get(U_PLANE_DTX);
    }

    public boolean isFrame18ExtensionAllowed()
    {
        return getMessage().get(FRAME_18_EXTENSION);
    }

    public DMleSync getMleSync()
    {
        return mMleSync;
    }

    @Override
    public String getPduName()
    {
        return "SYNC";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" CC:").append(getColourCode()).append(" TN:").append(getTimeslotNumber())
            .append(" FN:").append(getFrameNumber()).append(" MN:").append(getMultiframeNumber())
            .append(" MCC:").append(mMleSync.getMcc()).append(" MNC:").append(mMleSync.getMnc())
            .append(" CELL LOAD:").append(mMleSync.getCellLoad());
    }
}
