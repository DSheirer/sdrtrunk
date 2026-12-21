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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * TSDU with a calling address (ADR) information element as the first octet following the CODOP: D_CALL_SETUP,
 * D_CALL_ALERT, D_EMERGENCY_NOTIFICATION and D_CALL_WAITING.
 */
public class CallingAddressTsdu extends Tsdu
{
    private static final int CALLING_ADDRESS = 8;

    /**
     * Constructs an instance
     */
    public CallingAddressTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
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

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" CALLING:").append(AddressField.format(getMessage(), CALLING_ADDRESS));
        int next = (CALLING_ADDRESS + AddressField.getLength(getMessage(), CALLING_ADDRESS)) / 8;

        if(getLength() > next)
        {
            sb.append(" DATA:").append(toHex(next, getLength()));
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

        return identifiers;
    }
}
