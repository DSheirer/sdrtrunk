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

package io.github.dsheirer.module.decode.tetra.message.cmce;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.DisconnectCause;

/**
 * Downlink CMCE D-DISCONNECT: the infrastructure is disconnecting the call
 */
public class DDisconnect extends CmceMessage
{
    private static final IntField DISCONNECT_CAUSE = IntField.range(19, 23);
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField[] TYPE_2_FIELDS = {NOTIFICATION_INDICATOR};

    public DDisconnect(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 24;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public int getDisconnectCauseValue()
    {
        return getInt(DISCONNECT_CAUSE);
    }

    public DisconnectCause getDisconnectCause()
    {
        return DisconnectCause.fromValue(getDisconnectCauseValue());
    }

    public boolean hasNotificationIndicator()
    {
        return has(NOTIFICATION_INDICATOR);
    }

    public int getNotificationIndicatorValue()
    {
        return optional(NOTIFICATION_INDICATOR);
    }

    @Override
    public String getPduName()
    {
        return "D-DISCONNECT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" DISCONNECT CAUSE:").append(getDisconnectCause());

        if(hasNotificationIndicator())
        {
            sb.append(" NOTIFICATION INDICATOR:").append(getNotificationIndicatorValue());
        }

        describeElements(sb);
    }
}
