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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIIRadioIdentifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Base message from one radio to another.  Two words: the first has the called radio in the address and the second
 * has the calling radio in the address.
 */
public abstract class UnitToUnitMessage extends UnitMessage
{
    private MotorolaTypeIIRadioIdentifier mSource;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param first word, with the called radio
     * @param second word, with the calling radio
     */
    protected UnitToUnitMessage(long timestamp, OutboundSignallingWord first, OutboundSignallingWord second)
    {
        super(timestamp, Role.TO, first, second);
    }

    /**
     * Calling radio
     */
    public MotorolaTypeIIRadioIdentifier getSource()
    {
        if(mSource == null)
        {
            mSource = new MotorolaTypeIIRadioIdentifier(getWord(1).getAddress(), Role.FROM);
        }

        return mSource;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = new ArrayList<>();
            mIdentifiers.add(getRadio());
            mIdentifiers.add(getSource());
        }

        return mIdentifiers;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" FM:").append(getSource()).append(" TO:").append(getRadio()).toString();
    }
}
