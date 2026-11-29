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
 * SNDCP SN-RECONNECT
 */
public class SnReconnect extends SndcpMessage
{
    private static final int DATA_TO_SEND = 4;
    private static final IntField NSAPI = IntField.range(0, 3);
    private int mNsapiOffset = -1;

    public SnReconnect(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int pointer = 5;

        if(isDataToSend())
        {
            mNsapiOffset = pointer;
            pointer += 4;
        }
    }

    public boolean isDataToSend()
    {
        return getMessage().get(DATA_TO_SEND);
    }

    public int getNsapiValue()
    {
        return mNsapiOffset >= 0 ? getInt(NSAPI, mNsapiOffset) : -1;
    }

    public boolean hasNsapi()
    {
        return mNsapiOffset >= 0;
    }

    @Override
    public String getPduName()
    {
        return "SN-RECONNECT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isDataToSend())
        {
            sb.append(" DATA TO SEND");
        }

        if(hasNsapi())
        {
            sb.append(" NSAPI:").append(getNsapiValue());
        }
    }
}
