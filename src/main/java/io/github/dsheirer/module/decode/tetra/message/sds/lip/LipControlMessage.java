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


package io.github.dsheirer.module.decode.tetra.message.sds.lip;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * LIP control PDU (requests, responses, acknowledgements and backlog PDUs) whose content is shown as hex
 */
public class LipControlMessage extends LipMessage
{
    private static final int REQUEST_RESPONSE = 14;

    public LipControlMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Indicates if the PDU has the request/response flag and is a response
     */
    public boolean isResponse()
    {
        return getPduTypeExtension().hasRequestResponse() && length() > REQUEST_RESPONSE &&
            getMessage().get(REQUEST_RESPONSE);
    }

    private int getContentStart()
    {
        return getPduTypeExtension().hasRequestResponse() ? REQUEST_RESPONSE + 1 : REQUEST_RESPONSE;
    }

    @Override
    public String getPduName()
    {
        LipPduTypeExtension extension = getPduTypeExtension();
        String name = "LIP " + extension;

        if(extension.hasRequestResponse())
        {
            name += isResponse() ? " RESPONSE" : " REQUEST";
        }

        return name;
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(length() > getContentStart())
        {
            sb.append(" DATA:").append(toHex(getContentStart(), length() - getContentStart()));
        }
    }
}
