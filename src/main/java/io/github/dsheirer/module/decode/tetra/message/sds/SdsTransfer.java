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
 * SDS-TRANSFER PDU: user data delivered with the SDS transport layer
 */
public class SdsTransfer extends SdsTlMessage
{
    private static final IntField DELIVERY_REPORT_REQUEST = IntField.range(12, 13);
    private static final int SHORT_FORM_REPORT = 14;
    private static final int STORAGE_FORWARD_CONTROL = 15;
    private static final IntField MESSAGE_REFERENCE = IntField.range(16, 23);
    private static final int TIMESTAMP_USED = 0;
    private static final IntField TEXT_CODING_SCHEME = IntField.range(1, 7);

    public SdsTransfer(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getDeliveryReportRequest()
    {
        return getInt(DELIVERY_REPORT_REQUEST);
    }

    public boolean isShortFormReport()
    {
        return getMessage().get(SHORT_FORM_REPORT);
    }

    public int getMessageReference()
    {
        return getInt(MESSAGE_REFERENCE);
    }

    /**
     * Bit index of the user data
     */
    public int getUserDataStart()
    {
        return getMessage().get(STORAGE_FORWARD_CONTROL) ? 24 + getForwardingLength(24) : 24;
    }

    private boolean isTextProtocol()
    {
        return getProtocolIdentifier() == SdsProtocolIdentifier.TEXT_MESSAGING ||
            getProtocolIdentifier() == SdsProtocolIdentifier.IMMEDIATE_TEXT_MESSAGING;
    }

    @Override
    public String getText()
    {
        int start = getUserDataStart();

        if(!isTextProtocol() || start + 8 > length())
        {
            return null;
        }

        int textStart = start + 8 + (getMessage().get(start + TIMESTAMP_USED) ? 24 : 0);
        return SdsTextDecoder.decodeReadable(getMessage(), textStart, getInt(TEXT_CODING_SCHEME, start));
    }

    @Override
    public String getPduName()
    {
        return "SDS-TRANSFER";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" REFERENCE:").append(getMessageReference());
        String text = getText();

        if(text != null)
        {
            sb.append(" TEXT:").append(text);
        }
        else
        {
            sb.append(" DATA:").append(toHex(getUserDataStart(), length() - getUserDataStart()));
        }
    }
}
