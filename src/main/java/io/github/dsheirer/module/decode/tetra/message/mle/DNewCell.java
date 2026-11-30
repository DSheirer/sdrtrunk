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

package io.github.dsheirer.module.decode.tetra.message.mle;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.MleMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.ChannelCommandValid;

/**
 * MLE D-NEW-CELL: response to an announced cell reselection
 */
public class DNewCell extends MleMessage
{
    private static final IntField CHANNEL_COMMAND_VALID = IntField.range(3, 4);
    private static final int OPTIONAL_START = 5;

    public DNewCell(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    public ChannelCommandValid getChannelCommandValid()
    {
        return ChannelCommandValid.fromValue(getInt(CHANNEL_COMMAND_VALID));
    }

    /**
     * Optional SDU following the O-bit, as hexadecimal
     */
    public String getSdu()
    {
        return toHex(getEndOfElements(), length() - getEndOfElements());
    }

    @Override
    public String getPduName()
    {
        return "D-NEW-CELL";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(' ').append(getChannelCommandValid()).append(" SDU:").append(getSdu());
    }
}
