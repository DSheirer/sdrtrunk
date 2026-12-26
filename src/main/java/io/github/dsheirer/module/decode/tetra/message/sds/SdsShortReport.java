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
 * SDS-SHORT REPORT: an SDS-TL delivery report carried in the 16-bit pre-coded status of a status PDU
 */
public class SdsShortReport extends SdsMessage
{
    private static final IntField SHORT_REPORT_TYPE = IntField.range(6, 7);
    private static final IntField MESSAGE_REFERENCE = IntField.range(8, 15);
    private static final String[] TYPES = {"PROTOCOL OR ENCODING NOT SUPPORTED", "DESTINATION MEMORY FULL",
        "MESSAGE RECEIVED", "MESSAGE CONSUMED"};

    public SdsShortReport(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getShortReportType()
    {
        return getInt(SHORT_REPORT_TYPE);
    }

    public int getMessageReference()
    {
        return getInt(MESSAGE_REFERENCE);
    }

    @Override
    public String getPduName()
    {
        return "SDS-SHORT REPORT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(' ').append(TYPES[getShortReportType()]).append(" REFERENCE:").append(getMessageReference());
    }
}
