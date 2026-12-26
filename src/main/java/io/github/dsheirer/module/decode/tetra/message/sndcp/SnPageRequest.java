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
 * SNDCP SN-PAGE REQUEST (downlink)
 */
public class SnPageRequest extends SndcpMessage
{
    private static final IntField NSAPI = IntField.range(4, 7);
    private static final int REPLY_REQUESTED = 8;
    private static final IntField NETWORK_ENDPOINT_IDENTIFIER = IntField.range(0, 15);
    private static final IntField[] TYPE_2_FIELDS = {NETWORK_ENDPOINT_IDENTIFIER};

    public SnPageRequest(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 9;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public boolean isReplyRequested()
    {
        return getMessage().get(REPLY_REQUESTED);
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
        return "SN-PAGE REQUEST";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NSAPI:").append(getNsapiValue());

        if(isReplyRequested())
        {
            sb.append(" REPLY REQUESTED");
        }

        if(hasNetworkEndpointIdentifier())
        {
            sb.append(" NETWORK ENDPOINT IDENTIFIER:").append(getNetworkEndpointIdentifierValue());
        }

        describeElements(sb);
    }
}
