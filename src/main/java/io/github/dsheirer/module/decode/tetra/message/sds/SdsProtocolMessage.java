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

package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * SDS type 4 message for an application protocol whose content is not parsed: protocol identifier followed by data
 */
public class SdsProtocolMessage extends SdsMessage
{
    private static final IntField PROTOCOL_IDENTIFIER = IntField.range(0, 7);

    public SdsProtocolMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public SdsProtocolIdentifier getProtocolIdentifier()
    {
        return SdsProtocolIdentifier.fromValue(getInt(PROTOCOL_IDENTIFIER));
    }

    public String getHex()
    {
        return toHex(8, length() - 8);
    }

    @Override
    public String getPduName()
    {
        return "SDS " + getProtocolIdentifier() + " (PID " + getInt(PROTOCOL_IDENTIFIER) + ")";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" DATA:").append(getHex());
    }
}
