/*
 *
 *  * ******************************************************************************
 *  * Copyright (C) 2014-2019 Dennis Sheirer
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program.  If not, see <http://www.gnu.org/licenses/>
 *  * *****************************************************************************
 *
 *
 */

package io.github.dsheirer.identifier.radio;

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.integer.IntegerIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;

/**
 * Radio identifier.
 *
 * Note: this class overrides the .equals method to ensure that all radios and subclasses can be compared using
 * the radio value, regardless if it is a simple radio or a fully qualified radio identifier.
 */
public abstract class RadioIdentifier extends IntegerIdentifier
{
    public RadioIdentifier(Integer value, Role role)
    {
        super(value, IdentifierClass.USER, Form.RADIO, role);
    }

    @Override
    public boolean isValid()
    {
        return getValue() > 0;
    }

    /**
     * Indicates if this is a pseudo identity: a temporary address that a radio chose at random instead of its own
     * identity (e.g. a TETRA DMO pseudo SSI).  It doesn't identify a radio, so it is never aliased.
     */
    public boolean isPseudo()
    {
        return false;
    }

    /**
     * Overrides to compare just the radio value, class, form, role and protocol.  This allows a fully qualified
     * radio identifier to be equivalent to a standard radio identifier for the traffic channel manager.
     */
    @Override
    public boolean equals(Object o)
    {
        if(this == o)
        {
            return true;
        }

        if(o instanceof RadioIdentifier radio)
        {
            return (getValue().intValue() == radio.getValue().intValue()) &&
                    getIdentifierClass() == radio.getIdentifierClass() &&
                    getForm() == radio.getForm() &&
                    getRole() == radio.getRole() &&
                    getProtocol() == radio.getProtocol();
        }

        return false;
    }
}
