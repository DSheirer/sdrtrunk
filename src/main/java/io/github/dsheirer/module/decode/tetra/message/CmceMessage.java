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

package io.github.dsheirer.module.decode.tetra.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Base class for Circuit Mode Control Entity (CMCE) PDUs: call control, supplementary services and short data
 * (EN 300 392-2 clause 14)
 */
public abstract class CmceMessage extends TetraLayer3Message
{
    private static final IntField PDU_TYPE = IntField.range(0, 4);
    private static final IntField CALL_IDENTIFIER = IntField.range(5, 18);

    protected CmceMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getPduType()
    {
        return getInt(PDU_TYPE);
    }

    /**
     * Indicates if the call identifier immediately follows the PDU type (all call control PDUs)
     */
    public boolean hasCallIdentifierField()
    {
        return true;
    }

    /**
     * Call identifier, or -1 for PDUs without one
     */
    public int getCallIdentifier()
    {
        return hasCallIdentifierField() ? getInt(CALL_IDENTIFIER) : -1;
    }

    @Override
    protected String getElementName(int identifier)
    {
        return switch(identifier)
        {
            case 1 -> "DTMF";
            case 2 -> "EXTERNAL SUBSCRIBER NUMBER";
            case 3 -> "FACILITY";
            case 4 -> "POLL RESPONSE ADDRESSES";
            case 5 -> "TEMPORARY ADDRESS";
            case 6 -> "DM-MS ADDRESS";
            case 15 -> "PROPRIETARY";
            default -> super.getElementName(identifier);
        };
    }

    /**
     * External subscriber number digits from the type 3 element, or null
     */
    public String getExternalSubscriberNumber()
    {
        TetraElement element = getElement(2);

        if(element == null)
        {
            return null;
        }

        String digits = "0123456789*#+???";
        StringBuilder sb = new StringBuilder();

        for(int x = element.start(); x + 4 <= element.start() + element.length(); x += 4)
        {
            sb.append(digits.charAt(getMessage().getInt(x, x + 3)));
        }

        return sb.toString();
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(hasCallIdentifierField())
        {
            sb.append(" CALL:").append(getCallIdentifier());
        }
    }
}
