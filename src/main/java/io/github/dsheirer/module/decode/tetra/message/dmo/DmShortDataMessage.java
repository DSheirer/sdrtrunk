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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsShortReport;
import io.github.dsheirer.module.decode.tetra.message.type.PreCodedStatus;

/**
 * Base class for the DMO short data PDUs: short data type identifier and user defined data or pre-coded status
 */
public abstract class DmShortDataMessage extends DmMessage
{
    private static final IntField SHORT_DATA_TYPE = IntField.range(0, 3);
    private static final IntField LENGTH_INDICATOR = IntField.range(0, 10);
    private static final IntField STATUS = IntField.range(0, 15);
    private int mShortDataType = -1;
    private int mDataStart;
    private int mDataLength;

    protected DmShortDataMessage(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
    }

    /**
     * Parses the short data type identifier and data at the pointer
     */
    protected void parseShortData(int pointer)
    {
        if(pointer + 4 > length())
        {
            return;
        }

        mShortDataType = getInt(SHORT_DATA_TYPE, pointer);
        pointer += 4;

        switch(mShortDataType)
        {
            case 0, 4 -> mDataLength = 16;
            case 1 -> mDataLength = 32;
            case 2 -> mDataLength = 64;
            case 3 ->
            {
                mDataLength = getInt(LENGTH_INDICATOR, pointer);
                pointer += 11;
            }
            default -> mDataLength = 0;
        }

        mDataStart = pointer;
    }

    /**
     * 0 - 3 for user defined data types 1 - 4, 4 for a pre-coded status, or -1 when there is no short data
     */
    public int getShortDataType()
    {
        return mShortDataType;
    }

    /**
     * Pre-coded status, or null
     */
    public PreCodedStatus getPreCodedStatus()
    {
        return mShortDataType == 4 ? new PreCodedStatus(getInt(STATUS, mDataStart)) : null;
    }

    /**
     * SDS content, or null
     */
    public SdsMessage getSdsMessage()
    {
        if(mShortDataType < 0 || mShortDataType > 4 || mDataStart >= length())
        {
            return null;
        }

        CorrectedBinaryMessage data = getMessage().getSubMessage(mDataStart,
            Math.min(mDataStart + mDataLength, length()));

        if(mShortDataType == 4)
        {
            return getPreCodedStatus().isSdsShortReport() ? new SdsShortReport(data, getContext()) : null;
        }

        return SdsMessageFactory.create(data, mShortDataType, getContext());
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        SdsMessage sds = getSdsMessage();

        if(sds != null)
        {
            sb.append(' ').append(sds.getDescription());
        }
        else if(getPreCodedStatus() != null)
        {
            sb.append(' ').append(getPreCodedStatus());
        }
    }
}
