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
 * LLC L2-LINK-FEEDBACK-INFO-AND-RESIDUAL-DATA-PRIORITY layer 2 signalling
 */
public class L2LinkFeedbackInfoAndResidualDataPriority extends LlcMessage
{
    private static final IntField RESIDUAL_DATA_PRIORITY = IntField.range(8, 10);
    private static final IntField CHANNEL_METRIC_TYPE = IntField.range(11, 13);

    public L2LinkFeedbackInfoAndResidualDataPriority(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getResidualDataPriority()
    {
        return getInt(RESIDUAL_DATA_PRIORITY);
    }

    public int getChannelMetricType()
    {
        return getInt(CHANNEL_METRIC_TYPE);
    }

    @Override
    public String getPduName()
    {
        return "L2-LINK-FEEDBACK-INFO-AND-RESIDUAL-DATA-PRIORITY";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" RESIDUAL DATA PRIORITY:").append(getResidualDataPriority());
        sb.append(" CHANNEL METRIC TYPE:").append(getChannelMetricType());
    }
}
