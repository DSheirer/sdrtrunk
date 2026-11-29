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
import io.github.dsheirer.module.decode.tetra.message.type.MleFailCause;

/**
 * MLE D-PREPARE-FAIL: cell reselection preparation failed
 */
public class DPrepareFail extends MleMessage
{
    private static final IntField FAIL_CAUSE = IntField.range(3, 4);
    private static final int OPTIONAL_START = 5;

    public DPrepareFail(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    public MleFailCause getFailCause()
    {
        return MleFailCause.fromValue(getInt(FAIL_CAUSE));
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
        return "D-PREPARE-FAIL";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(' ').append(getFailCause()).append(" SDU:").append(getSdu());
    }
}
