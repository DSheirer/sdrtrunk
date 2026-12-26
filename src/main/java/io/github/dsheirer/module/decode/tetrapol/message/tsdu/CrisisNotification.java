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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * D_CRISIS_NOTIFICATION: crisis (emergency) notification with the calling address, organisation, coverage and the
 * involved groups.
 */
public class CrisisNotification extends Tsdu
{
    private static final int CALLING_ADDRESS = 8;
    private static final IntField ORGANISATION = IntField.length8(48);
    private static final IntField COVERAGE_ID = IntField.length8(56);
    private static final IntField OG_NB = IntField.length4(72);
    private static final int GROUPS_OFFSET = 76;

    /**
     * Constructs an instance
     */
    public CrisisNotification(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Calling radio, or null
     */
    public TetrapolRadioIdentifier getCallingRadio()
    {
        return AddressField.getRadio(getMessage(), CALLING_ADDRESS, true);
    }

    public int getOrganisation()
    {
        return getIntSafe(ORGANISATION);
    }

    public int getCoverageId()
    {
        return getIntSafe(COVERAGE_ID);
    }

    /**
     * Number of listed groups, limited to the groups contained in the message
     */
    public int getGroupCount()
    {
        return Math.min(getIntSafe(OG_NB), Math.max(0, (getMessage().size() - GROUPS_OFFSET) / 12));
    }

    public int getGroup(int index)
    {
        int offset = GROUPS_OFFSET + index * 12;
        return getMessage().getInt(offset, offset + 11);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" CALLING:").append(AddressField.format(getMessage(), CALLING_ADDRESS));
        sb.append(" ORGANISATION:").append(getOrganisation());
        sb.append(" COVERAGE:").append(getCoverageId());
        sb.append(" GROUPS:");

        for(int x = 0; x < getGroupCount(); x++)
        {
            sb.append(x == 0 ? "" : ",").append(getGroup(x));
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(getCallingRadio() != null)
        {
            identifiers.add(getCallingRadio());
        }

        for(int x = 0; x < getGroupCount(); x++)
        {
            identifiers.add(TetrapolTalkgroupIdentifier.createTo(getGroup(x)));
        }

        return identifiers;
    }
}
