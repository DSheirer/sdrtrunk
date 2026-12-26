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
import java.util.Collections;
import java.util.List;

/**
 * Base message about one radio, where the first word has the radio in the address.
 */
public abstract class UnitMessage extends MotorolaTypeIIMessage
{
    private final Role mRole;
    private MotorolaTypeIIRadioIdentifier mRadio;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param role of the radio: FROM when the radio sent the request that this message answers, TO when the message
     * is addressed to the radio
     * @param words of the message
     */
    protected UnitMessage(long timestamp, Role role, OutboundSignallingWord... words)
    {
        super(timestamp, words);
        mRole = role;
    }

    /**
     * Radio that this message is about
     */
    public MotorolaTypeIIRadioIdentifier getRadio()
    {
        if(mRadio == null)
        {
            mRadio = new MotorolaTypeIIRadioIdentifier(getWord(0).getAddress(), mRole);
        }

        return mRadio;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            mIdentifiers = Collections.singletonList(getRadio());
        }

        return mIdentifiers;
    }

    /**
     * Creates a string builder with the message type and the radio.
     */
    protected StringBuilder getUnitBuilder()
    {
        return getMessageBuilder().append(mRole == Role.TO ? " TO:" : " FM:").append(getRadio());
    }

    @Override
    public String toString()
    {
        return getUnitBuilder().toString();
    }
}
