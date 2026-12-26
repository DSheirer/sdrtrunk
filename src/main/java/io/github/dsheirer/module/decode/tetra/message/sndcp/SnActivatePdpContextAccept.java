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
 * SNDCP SN-ACTIVATE PDP CONTEXT ACCEPT (downlink)
 */
public class SnActivatePdpContextAccept extends SndcpMessage
{
    private static final IntField NSAPI = IntField.range(4, 7);
    private static final IntField PDU_PRIORITY_MAXIMUM = IntField.range(8, 10);
    private static final IntField READY_TIMER = IntField.range(11, 14);
    private static final IntField STANDBY_TIMER = IntField.range(15, 18);
    private static final IntField RESPONSE_WAIT_TIMER = IntField.range(19, 22);
    private static final IntField TYPE_IDENTIFIER = IntField.range(23, 25);
    private static final IntField IPV4_ADDRESS = IntField.range(0, 31);
    private static final IntField PCOMP_NEGOTIATION = IntField.range(0, 7);
    private int mIpv4AddressOffset = -1;
    private int mPcompNegotiationOffset = -1;

    public SnActivatePdpContextAccept(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 26;

        if(getTypeIdentifierValue() == 1 || getTypeIdentifierValue() == 3)
        {
            mIpv4AddressOffset = pointer;
            pointer += 32;
        }

        mPcompNegotiationOffset = pointer;
        pointer += 8;
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public int getPduPriorityMaximumValue()
    {
        return getInt(PDU_PRIORITY_MAXIMUM);
    }

    public int getReadyTimerValue()
    {
        return getInt(READY_TIMER);
    }

    public int getStandbyTimerValue()
    {
        return getInt(STANDBY_TIMER);
    }

    public int getResponseWaitTimerValue()
    {
        return getInt(RESPONSE_WAIT_TIMER);
    }

    public int getTypeIdentifierValue()
    {
        return getInt(TYPE_IDENTIFIER);
    }

    public int getIpv4AddressValue()
    {
        return mIpv4AddressOffset >= 0 ? getInt(IPV4_ADDRESS, mIpv4AddressOffset) : -1;
    }

    public boolean hasIpv4Address()
    {
        return mIpv4AddressOffset >= 0;
    }

    public int getPcompNegotiationValue()
    {
        return mPcompNegotiationOffset >= 0 ? getInt(PCOMP_NEGOTIATION, mPcompNegotiationOffset) : -1;
    }

    @Override
    public String getPduName()
    {
        return "SN-ACTIVATE PDP CONTEXT ACCEPT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NSAPI:").append(getNsapiValue());
        sb.append(" PDU PRIORITY MAXIMUM:").append(getPduPriorityMaximumValue());
        sb.append(" READY TIMER:").append(getReadyTimerValue());
        sb.append(" STANDBY TIMER:").append(getStandbyTimerValue());
        sb.append(" RESPONSE WAIT TIMER:").append(getResponseWaitTimerValue());
        sb.append(" TYPE IDENTIFIER:").append(getTypeIdentifierValue());

        if(hasIpv4Address())
        {
            sb.append(" IPV4 ADDRESS:").append(getIpv4AddressValue());
        }

        sb.append(" PCOMP NEGOTIATION:").append(getPcompNegotiationValue());
    }
}
