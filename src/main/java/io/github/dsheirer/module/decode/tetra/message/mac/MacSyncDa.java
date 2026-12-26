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
 * SYNC-DA PDU sent on the QAM broadcast channel.  Note: QAM channels are not demodulated by this decoder.
 */
public class MacSyncDa extends MacMessage
{
    private static final IntField SYSTEM_CODE = IntField.range(0, 3);
    private static final IntField COLOUR_CODE = IntField.range(4, 9);
    private static final IntField TIMESLOT_NUMBER = IntField.range(10, 11);
    private static final IntField FRAME_NUMBER = IntField.range(12, 16);
    private static final IntField MULTIFRAME_NUMBER = IntField.range(17, 22);

    public MacSyncDa(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getSystemCode()
    {
        return getInt(SYSTEM_CODE);
    }

    public int getColourCode()
    {
        return getInt(COLOUR_CODE);
    }

    public int getTimeslotNumber()
    {
        return getInt(TIMESLOT_NUMBER) + 1;
    }

    public int getFrameNumber()
    {
        return getInt(FRAME_NUMBER);
    }

    public int getMultiframeNumber()
    {
        return getInt(MULTIFRAME_NUMBER);
    }

    @Override
    public String getPduName()
    {
        return "SYNC-DA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" CC:").append(getColourCode()).append(" TN:").append(getTimeslotNumber())
            .append(" FN:").append(getFrameNumber()).append(" MN:").append(getMultiframeNumber());
    }
}
