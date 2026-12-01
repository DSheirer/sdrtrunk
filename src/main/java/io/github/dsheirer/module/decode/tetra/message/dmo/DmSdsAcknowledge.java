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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMO DM-SDS ACK: acknowledgement of short data, optionally with short data
 */
public class DmSdsAcknowledge extends DmShortDataMessage
{
    private static final int FCS_FLAG = 0;
    private static final IntField ACKNOWLEDGEMENT_TYPE = IntField.range(1, 4);

    public DmSdsAcknowledge(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);

        //Short data is included for acknowledgement type 1
        if(getAcknowledgementType() == 1)
        {
            parseShortData(5);
        }
    }

    public boolean hasFcs()
    {
        return getMessage().get(FCS_FLAG);
    }

    public int getAcknowledgementType()
    {
        return getInt(ACKNOWLEDGEMENT_TYPE);
    }

    @Override
    public boolean isGroupCall()
    {
        return false;
    }

    @Override
    public String getPduName()
    {
        return "DM-SDS ACK";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" ACKNOWLEDGEMENT TYPE:").append(getAcknowledgementType());
    }
}
