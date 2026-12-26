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

/**
 * CMCE FUNCTION NOT SUPPORTED (uplink and downlink)
 */
public class CmceFunctionNotSupported extends CmceMessage
{
    private static final IntField NOT_SUPPORTED_PDU_TYPE = IntField.range(5, 9);
    private static final int CALL_IDENTIFIER_PRESENT = 10;
    private static final IntField CALL_IDENTIFIER = IntField.range(0, 13);
    private static final IntField FUNCTION_NOT_SUPPORTED_POINTER = IntField.range(0, 7);
    private int mCallIdentifierOffset = -1;
    private int mFunctionNotSupportedPointerOffset = -1;
    private int mOptionalStart;

    public CmceFunctionNotSupported(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 11;

        if(isCallIdentifierPresent())
        {
            mCallIdentifierOffset = pointer;
            pointer += 14;
        }

        mFunctionNotSupportedPointerOffset = pointer;
        pointer += 8;

        mOptionalStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mOptionalStart;
    }

    public int getNotSupportedPduTypeValue()
    {
        return getInt(NOT_SUPPORTED_PDU_TYPE);
    }

    public boolean isCallIdentifierPresent()
    {
        return getMessage().get(CALL_IDENTIFIER_PRESENT);
    }

    public int getReferencedCallIdentifier()
    {
        return mCallIdentifierOffset >= 0 ? getInt(CALL_IDENTIFIER, mCallIdentifierOffset) : -1;
    }

    public boolean hasCallIdentifier()
    {
        return mCallIdentifierOffset >= 0;
    }

    public int getFunctionNotSupportedPointerValue()
    {
        return mFunctionNotSupportedPointerOffset >= 0 ?
            getInt(FUNCTION_NOT_SUPPORTED_POINTER, mFunctionNotSupportedPointerOffset) : -1;
    }

    @Override
    public boolean hasCallIdentifierField()
    {
        return false;
    }

    @Override
    public String getPduName()
    {
        return "CMCE FUNCTION NOT SUPPORTED";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NOT SUPPORTED PDU TYPE:").append(getNotSupportedPduTypeValue());

        if(isCallIdentifierPresent())
        {
            sb.append(" CALL IDENTIFIER PRESENT");
        }

        if(hasCallIdentifier())
        {
            sb.append(" CALL IDENTIFIER:").append(getReferencedCallIdentifier());
        }

        sb.append(" FUNCTION NOT SUPPORTED POINTER:").append(getFunctionNotSupportedPointerValue());
        describeElements(sb);
    }
}
