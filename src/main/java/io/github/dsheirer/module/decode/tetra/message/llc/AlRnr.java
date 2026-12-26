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
 * LLC AL-RNR: original advanced link acknowledgement (receiver not ready)
 */
public class AlRnr extends LlcMessage
{
    private static final IntField N_R = IntField.range(5, 7);
    private static final IntField ACKNOWLEDGEMENT_LENGTH = IntField.range(8, 13);

    public AlRnr(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getNR()
    {
        return getInt(N_R);
    }

    public int getAcknowledgementLength()
    {
        return getInt(ACKNOWLEDGEMENT_LENGTH);
    }

    @Override
    public String getPduName()
    {
        return "AL-RNR";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" N R:").append(getNR());
        sb.append(" ACKNOWLEDGEMENT LENGTH:").append(getAcknowledgementLength());
    }
}
