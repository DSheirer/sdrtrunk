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

package io.github.dsheirer.module.decode.tetra.message.cmce;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessageFactory;

/**
 * Short data PDUs (D-SDS-DATA and U-SDS-DATA): the short data type identifier selects 16, 32 or 64 bits of user
 * defined data, or a length indicator followed by up to 2047 bits.
 */
public abstract class ShortDataMessage extends CmceMessage
{
    private static final IntField SHORT_DATA_TYPE_IDENTIFIER = IntField.range(0, 1);
    private static final IntField LENGTH_INDICATOR = IntField.range(0, 10);
    private int mTypePointer;
    private int mDataStart;
    private int mDataLength;
    private SdsMessage mSdsMessage;

    protected ShortDataMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Parses the short data type identifier and user defined data at the pointer
     */
    protected void parseUserData(int pointer)
    {
        mTypePointer = pointer;
        pointer += 2;

        switch(getShortDataType())
        {
            case 0 -> mDataLength = 16;
            case 1 -> mDataLength = 32;
            case 2 -> mDataLength = 64;
            default ->
            {
                mDataLength = getInt(LENGTH_INDICATOR, pointer);
                pointer += 11;
            }
        }

        mDataStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mDataStart + mDataLength;
    }

    @Override
    public boolean hasCallIdentifierField()
    {
        return false;
    }

    /**
     * Short data type identifier: 0 - 3 for user defined data types 1 - 4
     */
    public int getShortDataType()
    {
        return getInt(SHORT_DATA_TYPE_IDENTIFIER, mTypePointer);
    }

    public CorrectedBinaryMessage getUserData()
    {
        int start = Math.min(mDataStart, length());
        return getMessage().getSubMessage(start, Math.min(mDataStart + mDataLength, length()));
    }

    /**
     * Parsed short data content.  For user defined data type 4 the first octet is the protocol identifier.
     */
    public SdsMessage getSdsMessage()
    {
        if(mSdsMessage == null)
        {
            mSdsMessage = SdsMessageFactory.create(getUserData(), getShortDataType(), getContext());
        }

        return mSdsMessage;
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" TYPE:").append(getShortDataType() + 1).append(" LENGTH:").append(mDataLength);
        sb.append(' ').append(getSdsMessage().getDescription());
        describeElements(sb);
    }
}
