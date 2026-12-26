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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Short message with coded values, that are normally numbers, dates and empty lists. The meaning of the values is unknown.
 */
public class WorkOrderStatus extends WorkOrderDataPacket
{
    WorkOrderStatus(WorkOrderHeader header, CorrectedBinaryMessage message, int offset)
    {
        super(header, message, offset);
    }

    /** Values, with readable characters in place of the field separator, list separator, and what appear to be brackets. */
    public String getValues()
    {
        return format(getText().replace('\u00A5', '|').replace('\u00A3', ',').replace('\u00AE', '[').replace('\u00A9', ']'));
    }

    @Override
    public String toString()
    {
        return getStub() + " VALUES:" + getValues() + (isFragmented() ? " (CONTINUES)" : "");
    }
}
