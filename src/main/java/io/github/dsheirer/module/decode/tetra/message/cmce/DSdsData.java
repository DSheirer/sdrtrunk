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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.List;

/**
 * Downlink CMCE D-SDS-DATA: short data sent to an individual or group
 */
public class DSdsData extends ShortDataMessage
{
    private static final IntField CALLING_PARTY_TYPE_IDENTIFIER = IntField.range(5, 6);
    private static final IntField CALLING_PARTY_SSI = IntField.range(7, 30);
    private static final IntField CALLING_PARTY_MCC = IntField.range(31, 40);
    private static final IntField CALLING_PARTY_MNC = IntField.range(41, 54);

    public DSdsData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        int type = getInt(CALLING_PARTY_TYPE_IDENTIFIER);
        parseUserData(7 + (type == 1 || type == 2 ? 24 : 0) + (type == 2 ? 24 : 0));
    }

    /**
     * Sending radio, or null
     */
    public TetraRadioIdentifier getCallingRadio()
    {
        int type = getInt(CALLING_PARTY_TYPE_IDENTIFIER);

        if(type != 1 && type != 2)
        {
            return null;
        }

        int mcc = type == 2 ? getInt(CALLING_PARTY_MCC) : 0;
        int mnc = type == 2 ? getInt(CALLING_PARTY_MNC) : 0;
        return new TetraRadioIdentifier(getInt(CALLING_PARTY_SSI), mcc, mnc, Role.FROM);
    }

    @Override
    public String getPduName()
    {
        return "D-SDS-DATA";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);
        TetraRadioIdentifier calling = getCallingRadio();

        if(calling != null)
        {
            identifiers.add(calling);
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        TetraRadioIdentifier calling = getCallingRadio();

        if(calling != null)
        {
            sb.append(" FROM:").append(calling);
        }

        super.describe(sb);
    }
}
