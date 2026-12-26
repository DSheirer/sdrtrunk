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
 * LLC AL-X-FINAL-AR: extended advanced link acknowledged data segment
 */
public class AlXFinalAr extends SegmentMessage
{
    private static final int FCS_FLAG = 23;
    private static final IntField ADVANCED_LINK_NUMBER = IntField.range(8, 9);
    private static final IntField N_S = IntField.range(10, 14);
    private static final IntField S_S = IntField.range(15, 22);

    public AlXFinalAr(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getAdvancedLinkNumber()
    {
        return getInt(ADVANCED_LINK_NUMBER);
    }

    public int getNS()
    {
        return getInt(N_S);
    }

    public int getSS()
    {
        return getInt(S_S);
    }

    @Override
    public int getSduStart()
    {
        return 24;
    }

    @Override
    public boolean isFinalSegment()
    {
        return true;
    }

    @Override
    public boolean hasFcs()
    {
        return getMessage().get(FCS_FLAG);
    }

    @Override
    public int getLinkNumber()
    {
        return getAdvancedLinkNumber();
    }

    @Override
    public int getSequenceNumber()
    {
        return getNS();
    }

    @Override
    public int getSegmentNumber()
    {
        return getSS();
    }

    @Override
    public String getPduName()
    {
        return "AL-X-FINAL-AR";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" ADVANCED LINK NUMBER:").append(getAdvancedLinkNumber());
        sb.append(" N S:").append(getNS());
        sb.append(" S S:").append(getSS());
    }
}
