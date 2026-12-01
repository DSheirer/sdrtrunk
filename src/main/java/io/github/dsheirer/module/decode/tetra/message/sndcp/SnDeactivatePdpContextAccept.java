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
 * SNDCP SN-DEACTIVATE PDP CONTEXT ACCEPT
 */
public class SnDeactivatePdpContextAccept extends SndcpMessage
{
    private static final IntField DEACTIVATION_TYPE = IntField.range(4, 11);
    private static final IntField NSAPI = IntField.range(0, 3);
    private static final IntField NETWORK_ENDPOINT_IDENTIFIER = IntField.range(0, 15);
    private static final IntField[] TYPE_2_FIELDS = {NETWORK_ENDPOINT_IDENTIFIER};
    private int mNsapiOffset = -1;
    private int mOptionalStart;

    public SnDeactivatePdpContextAccept(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 12;

        if(getDeactivationTypeValue() == 1)
        {
            mNsapiOffset = pointer;
            pointer += 4;
        }

        mOptionalStart = pointer;
    }

    @Override
    protected int getOptionalStart()
    {
        return mOptionalStart;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getDeactivationTypeValue()
    {
        return getInt(DEACTIVATION_TYPE);
    }

    public int getNsapiValue()
    {
        return mNsapiOffset >= 0 ? getInt(NSAPI, mNsapiOffset) : -1;
    }

    public boolean hasNsapi()
    {
        return mNsapiOffset >= 0;
    }

    public boolean hasNetworkEndpointIdentifier()
    {
        return has(NETWORK_ENDPOINT_IDENTIFIER);
    }

    public int getNetworkEndpointIdentifierValue()
    {
        return optional(NETWORK_ENDPOINT_IDENTIFIER);
    }

    @Override
    public String getPduName()
    {
        return "SN-DEACTIVATE PDP CONTEXT ACCEPT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" DEACTIVATION TYPE:").append(getDeactivationTypeValue());

        if(hasNsapi())
        {
            sb.append(" NSAPI:").append(getNsapiValue());
        }

        if(hasNetworkEndpointIdentifier())
        {
            sb.append(" NETWORK ENDPOINT IDENTIFIER:").append(getNetworkEndpointIdentifierValue());
        }

        describeElements(sb);
    }
}
