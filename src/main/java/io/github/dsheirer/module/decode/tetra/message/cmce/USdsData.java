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
import io.github.dsheirer.module.decode.tetra.message.type.AreaSelection;
import java.util.List;

/**
 * Uplink CMCE U-SDS-DATA: short data sent by a mobile
 */
public class USdsData extends ShortDataMessage
{
    private static final IntField AREA_SELECTION = IntField.range(5, 8);
    private static final IntField CALLED_PARTY_TYPE_IDENTIFIER = IntField.range(9, 10);
    private static final IntField CALLED_PARTY_SHORT_NUMBER = IntField.range(11, 18);
    private static final IntField CALLED_PARTY_SSI = IntField.range(11, 34);
    private static final IntField CALLED_PARTY_MCC = IntField.range(35, 44);
    private static final IntField CALLED_PARTY_MNC = IntField.range(45, 58);

    public USdsData(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);

        int width = switch(getInt(CALLED_PARTY_TYPE_IDENTIFIER))
        {
            case 0 -> 8;
            case 1 -> 24;
            case 2 -> 48;
            default -> 0;
        };

        parseUserData(11 + width);
    }

    public AreaSelection getAreaSelection()
    {
        return AreaSelection.fromValue(getInt(AREA_SELECTION));
    }

    public int getCalledPartyShortNumber()
    {
        return getInt(CALLED_PARTY_TYPE_IDENTIFIER) == 0 ? getInt(CALLED_PARTY_SHORT_NUMBER) : -1;
    }

    /**
     * Called radio, or null when a short number address is used
     */
    public TetraRadioIdentifier getCalledRadio()
    {
        int type = getInt(CALLED_PARTY_TYPE_IDENTIFIER);

        if(type != 1 && type != 2)
        {
            return null;
        }

        int mcc = type == 2 ? getInt(CALLED_PARTY_MCC) : 0;
        int mnc = type == 2 ? getInt(CALLED_PARTY_MNC) : 0;
        return new TetraRadioIdentifier(getInt(CALLED_PARTY_SSI), mcc, mnc, Role.TO);
    }

    @Override
    public String getPduName()
    {
        return "U-SDS-DATA";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        TetraRadioIdentifier called = getCalledRadio();

        if(called != null)
        {
            identifiers.add(called);
        }

        //On the uplink the MAC address is the sending radio
        if(getContext().address().hasSsi())
        {
            identifiers.add(TetraRadioIdentifier.createFrom(getContext().address().ssi()));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        TetraRadioIdentifier called = getCalledRadio();

        if(called != null)
        {
            sb.append(" TO:").append(called);
        }
        else if(getCalledPartyShortNumber() >= 0)
        {
            sb.append(" TO SHORT NUMBER:").append(getCalledPartyShortNumber());
        }

        super.describe(sb);
    }
}
