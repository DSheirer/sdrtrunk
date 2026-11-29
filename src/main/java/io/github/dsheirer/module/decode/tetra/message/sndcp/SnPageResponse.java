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
 * SNDCP SN-PAGE RESPONSE (uplink)
 */
public class SnPageResponse extends SndcpMessage
{
    private static final IntField NSAPI = IntField.range(4, 7);
    private static final int PACKET_DATA_SERVICE_AVAILABLE = 8;
    private static final int LOGICAL_LINK_CONNECTED = 9;
    private static final int ENHANCED_SERVICE = 10;

    public SnPageResponse(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNsapiValue()
    {
        return getInt(NSAPI);
    }

    public boolean isPacketDataServiceAvailable()
    {
        return getMessage().get(PACKET_DATA_SERVICE_AVAILABLE);
    }

    public boolean isLogicalLinkConnected()
    {
        return getMessage().get(LOGICAL_LINK_CONNECTED);
    }

    public boolean isEnhancedService()
    {
        return getMessage().get(ENHANCED_SERVICE);
    }

    @Override
    public String getPduName()
    {
        return "SN-PAGE RESPONSE";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NSAPI:").append(getNsapiValue());
        sb.append(" PACKET DATA SERVICE AVAILABLE:").append(isPacketDataServiceAvailable());
        sb.append(" LOGICAL LINK CONNECTED:").append(isLogicalLinkConnected());
        sb.append(" ENHANCED SERVICE:").append(isEnhancedService());
    }
}
