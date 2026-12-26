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
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * D_REGISTRATION_NAK: registration refused, with the cause and the radio address.
 */
public class RegistrationNak extends Tsdu
{
    private static final IntField CAUSE = IntField.length8(8);
    private static final int ADDRESS = 16;
    private static final IntField BN_ID = IntField.length8(56);

    /**
     * Constructs an instance
     */
    public RegistrationNak(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    public Cause getCause()
    {
        return Cause.fromValue(getIntSafe(CAUSE));
    }

    /**
     * Radio, or null
     */
    public TetrapolRadioIdentifier getRadio()
    {
        return AddressField.getRadio(getMessage(), ADDRESS, false);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" RADIO:").append(AddressField.format(getMessage(), ADDRESS));
        sb.append(" CAUSE:").append(getCause());

        if(hasOctets(8))
        {
            sb.append(" BN:").append(getIntSafe(BN_ID));
        }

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

        return identifiers;
    }
}
