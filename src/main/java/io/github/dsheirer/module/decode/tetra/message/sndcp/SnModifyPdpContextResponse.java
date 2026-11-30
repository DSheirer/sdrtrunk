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

package io.github.dsheirer.module.decode.tetra.message.sndcp;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SNDCP SN-MODIFY PDP CONTEXT RESPONSE
 */
public class SnModifyPdpContextResponse extends SndcpMessage
{
    private static final IntField SUB_TYPE = IntField.range(4, 7);
    private static final IntField NSAPI = IntField.range(8, 11);
    private static final int MODIFICATION_ACCEPTED = 12;
    private static final IntField REJECT_CAUSE = IntField.range(0, 7);
    private static final IntField PDU_PRIORITY_MAXIMUM = IntField.range(0, 2);
    private int mRejectCauseOffset = -1;
    private int mPduPriorityMaximumOffset = -1;

    public SnModifyPdpContextResponse(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 13;

        if(!isModificationAccepted())
        {
            mRejectCauseOffset = pointer;
            pointer += 8;
        }

        if(isModificationAccepted())
        {
            mPduPriorityMaximumOffset = pointer;
            pointer += 3;
        }
    }

    public int getSubTypeValue()
    {
        return getInt(SUB_TYPE);
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public boolean isModificationAccepted()
    {
        return getMessage().get(MODIFICATION_ACCEPTED);
    }

    public int getRejectCauseValue()
    {
        return mRejectCauseOffset >= 0 ? getInt(REJECT_CAUSE, mRejectCauseOffset) : -1;
    }

    public boolean hasRejectCause()
    {
        return mRejectCauseOffset >= 0;
    }

    public int getPduPriorityMaximumValue()
    {
        return mPduPriorityMaximumOffset >= 0 ? getInt(PDU_PRIORITY_MAXIMUM, mPduPriorityMaximumOffset) : -1;
    }

    public boolean hasPduPriorityMaximum()
    {
        return mPduPriorityMaximumOffset >= 0;
    }

    @Override
    public String getPduName()
    {
        return "SN-MODIFY PDP CONTEXT RESPONSE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SUB TYPE:").append(getSubTypeValue());
        sb.append(" NSAPI:").append(getNsapiValue());

        if(isModificationAccepted())
        {
            sb.append(" MODIFICATION ACCEPTED");
        }

        if(hasRejectCause())
        {
            sb.append(" REJECT CAUSE:").append(getRejectCauseValue());
        }

        if(hasPduPriorityMaximum())
        {
            sb.append(" PDU PRIORITY MAXIMUM:").append(getPduPriorityMaximumValue());
        }
    }
}
