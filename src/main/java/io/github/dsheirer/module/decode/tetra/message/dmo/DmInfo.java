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
 * DMO DM-INFO: additional call information, such as the calling party TSI for talking party identification
 */
public class DmInfo extends DmMessage
{
    private static final IntField INFORMATION_TYPE = IntField.range(0, 2);
    private static final IntField CALLING_PARTY_MCC = IntField.range(3, 12);
    private static final IntField CALLING_PARTY_MNC = IntField.range(13, 26);
    private static final IntField CALLING_PARTY_SSI = IntField.range(27, 50);

    public DmInfo(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
    }

    public int getInformationType()
    {
        return getInt(INFORMATION_TYPE);
    }

    /**
     * Calling party SSI, or -1 when the information is not a calling party TSI
     */
    public int getCallingPartySsi()
    {
        return getInformationType() == 0 && length() >= 51 ? getInt(CALLING_PARTY_SSI) : -1;
    }

    public int getCallingPartyMcc()
    {
        return getInt(CALLING_PARTY_MCC);
    }

    public int getCallingPartyMnc()
    {
        return getInt(CALLING_PARTY_MNC);
    }

    @Override
    public String getPduName()
    {
        return "DM-INFO";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" INFORMATION TYPE:").append(getInformationType());

        if(getCallingPartySsi() >= 0)
        {
            sb.append(" CALLING PARTY:").append(getCallingPartyMcc()).append('.').append(getCallingPartyMnc())
                .append('.').append(getCallingPartySsi());
        }
    }
}
