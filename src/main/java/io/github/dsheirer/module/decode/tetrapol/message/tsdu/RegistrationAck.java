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
 * D_REGISTRATION_ACK: registration accepted, with the registered radio address and its default group.
 */
public class RegistrationAck extends Tsdu
{
    private static final IntField COMPLETE_REGISTRATION = IntField.length8(8);
    private static final IntField RT_MIN_ACTIVITY = IntField.length8(16);
    private static final IntField RT_STATUS = IntField.length8(24);
    private static final int ADDRESS = 32;
    private static final IntField GROUP_ID = IntField.length12(96);

    /**
     * Constructs an instance
     */
    public RegistrationAck(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Registered radio, or null
     */
    public TetrapolRadioIdentifier getRadio()
    {
        return AddressField.getRadio(getMessage(), ADDRESS, false);
    }

    /**
     * Indicates if the default group is present
     */
    public boolean hasGroup()
    {
        return hasOctets(14);
    }

    public int getGroupId()
    {
        return getIntSafe(GROUP_ID);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" RADIO:").append(AddressField.format(getMessage(), ADDRESS));

        if(hasGroup())
        {
            sb.append(" GROUP:").append(getGroupId());
        }

        sb.append(" COMPLETE REG:").append(getIntSafe(COMPLETE_REGISTRATION));
        sb.append(" RT STATUS:").append(String.format("%02X", getIntSafe(RT_STATUS)));
        sb.append(" MIN ACTIVITY:").append(getIntSafe(RT_MIN_ACTIVITY));
        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(getRadio() != null)
        {
            identifiers.add(getRadio());
        }

        if(hasGroup())
        {
            identifiers.add(TetrapolTalkgroupIdentifier.createAny(getGroupId()));
        }

        return identifiers;
    }
}
