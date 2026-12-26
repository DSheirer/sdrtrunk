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
 * Simple text messaging and simple immediate text messaging (EN 300 392-2 clause 29.5.2), without SDS-TL
 */
public class SimpleTextMessage extends SdsMessage
{
    private static final IntField PROTOCOL_IDENTIFIER = IntField.range(0, 7);
    private static final IntField TEXT_CODING_SCHEME = IntField.range(9, 15);
    private static final int TEXT_START = 16;

    public SimpleTextMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    public String getText()
    {
        return SdsTextDecoder.decodeReadable(getMessage(), TEXT_START, getInt(TEXT_CODING_SCHEME));
    }

    @Override
    public String getPduName()
    {
        return "SDS " + SdsProtocolIdentifier.fromValue(getInt(PROTOCOL_IDENTIFIER));
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        String text = getText();

        if(text != null)
        {
            sb.append(" TEXT:").append(text);
        }
        else
        {
            //Binary data sent with a text protocol identifier
            sb.append(" NOT TEXT CODING SCHEME:").append(getInt(TEXT_CODING_SCHEME)).append(" DATA:")
                .append(toHex(TEXT_START, length() - TEXT_START));
        }
    }
}
