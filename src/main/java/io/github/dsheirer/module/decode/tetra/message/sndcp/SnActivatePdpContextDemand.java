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
 * SNDCP SN-ACTIVATE PDP CONTEXT DEMAND (uplink)
 */
public class SnActivatePdpContextDemand extends SndcpMessage
{
    private static final IntField SNDCP_VERSION = IntField.range(4, 7);
    private static final IntField NSAPI = IntField.range(8, 11);
    private static final IntField ADDRESS_TYPE_IDENTIFIER = IntField.range(12, 14);
    private static final IntField IPV4_ADDRESS = IntField.range(0, 31);
    private static final IntField PRIMARY_NSAPI = IntField.range(0, 3);
    private static final IntField PACKET_DATA_MS_TYPE = IntField.range(0, 3);
    private static final IntField PCOMP_NEGOTIATION = IntField.range(0, 7);
    private int mIpv4AddressOffset = -1;
    private int mPrimaryNsapiOffset = -1;
    private int mPacketDataMsTypeOffset = -1;
    private int mPcompNegotiationOffset = -1;

    public SnActivatePdpContextDemand(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 15;

        if(getAddressTypeIdentifierValue() == 0)
        {
            mIpv4AddressOffset = pointer;
            pointer += 32;
        }

        if(getAddressTypeIdentifierValue() == 4)
        {
            mPrimaryNsapiOffset = pointer;
            pointer += 4;
        }

        mPacketDataMsTypeOffset = pointer;
        pointer += 4;

        mPcompNegotiationOffset = pointer;
        pointer += 8;
    }

    public int getSndcpVersionValue()
    {
        return getInt(SNDCP_VERSION);
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public int getAddressTypeIdentifierValue()
    {
        return getInt(ADDRESS_TYPE_IDENTIFIER);
    }

    public int getIpv4AddressValue()
    {
        return mIpv4AddressOffset >= 0 ? getInt(IPV4_ADDRESS, mIpv4AddressOffset) : -1;
    }

    public boolean hasIpv4Address()
    {
        return mIpv4AddressOffset >= 0;
    }

    public int getPrimaryNsapiValue()
    {
        return mPrimaryNsapiOffset >= 0 ? getInt(PRIMARY_NSAPI, mPrimaryNsapiOffset) : -1;
    }

    public boolean hasPrimaryNsapi()
    {
        return mPrimaryNsapiOffset >= 0;
    }

    public int getPacketDataMsTypeValue()
    {
        return mPacketDataMsTypeOffset >= 0 ? getInt(PACKET_DATA_MS_TYPE, mPacketDataMsTypeOffset) : -1;
    }

    public int getPcompNegotiationValue()
    {
        return mPcompNegotiationOffset >= 0 ? getInt(PCOMP_NEGOTIATION, mPcompNegotiationOffset) : -1;
    }

    @Override
    public String getPduName()
    {
        return "SN-ACTIVATE PDP CONTEXT DEMAND";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SNDCP VERSION:").append(getSndcpVersionValue());
        sb.append(" NSAPI:").append(getNsapiValue());
        sb.append(" ADDRESS TYPE IDENTIFIER:").append(getAddressTypeIdentifierValue());

        if(hasIpv4Address())
        {
            sb.append(" IPV4 ADDRESS:").append(getIpv4AddressValue());
        }

        if(hasPrimaryNsapi())
        {
            sb.append(" PRIMARY NSAPI:").append(getPrimaryNsapiValue());
        }

        sb.append(" PACKET DATA MS TYPE:").append(getPacketDataMsTypeValue());
        sb.append(" PCOMP NEGOTIATION:").append(getPcompNegotiationValue());
    }
}
