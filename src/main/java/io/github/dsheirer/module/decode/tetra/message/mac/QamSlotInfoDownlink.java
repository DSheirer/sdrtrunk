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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * QAM-SLOTINFO PDU for the downlink (BS to MS) slot information channel.  Note: QAM channels are not demodulated by this
 * decoder.
 */
public class QamSlotInfoDownlink extends MacMessage
{
    private static final IntField SLOT_FORMAT = IntField.range(0, 4);

    public QamSlotInfoDownlink(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getSlotFormat()
    {
        return getInt(SLOT_FORMAT);
    }

    @Override
    public String getPduName()
    {
        return "QAM-SLOTINFO DOWNLINK";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" SLOT FORMAT:").append(getSlotFormat());
    }
}
