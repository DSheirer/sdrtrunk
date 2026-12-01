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

package io.github.dsheirer.module.decode.tetra.message.llc;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * LLC L2-SCHEDULE-SYNC layer 2 signalling: synchronises a packet data schedule
 */
public class L2ScheduleSync extends LlcMessage
{
    private static final IntField NSAPI = IntField.range(8, 11);
    private static final IntField TIMESLOT_NUMBER = IntField.range(12, 13);
    private static final IntField FRAME_NUMBER = IntField.range(14, 18);
    private static final IntField MULTIFRAME_NUMBER = IntField.range(19, 24);

    public L2ScheduleSync(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNsapi()
    {
        return getInt(NSAPI);
    }

    public int getTimeslotNumber()
    {
        return getInt(TIMESLOT_NUMBER);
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
        return "L2-SCHEDULE-SYNC";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" NSAPI:").append(getNsapi());
        sb.append(" TIMESLOT NUMBER:").append(getTimeslotNumber());
        sb.append(" FRAME NUMBER:").append(getFrameNumber());
        sb.append(" MULTIFRAME NUMBER:").append(getMultiframeNumber());
    }
}
