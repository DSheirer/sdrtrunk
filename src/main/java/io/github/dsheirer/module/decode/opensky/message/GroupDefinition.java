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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import java.util.Optional;

/**
 * Presence records 07 and 0D, with the name of a group.  Record 0D has an address, and without one the group is local.
 * The purpose of the body that follows the fields is unknown.
 */
public final class GroupDefinition extends PresenceRecord
{
    private static final IntField PREFIX = IntField.length16(8);
    private static final IntField CONTROL = IntField.length8(24);
    private static final int CONTROL_EXTENDED = 0x80;
    private static final IntField COMPONENT_20 = IntField.range(28, 47);
    private static final IntField COMPONENT_16 = IntField.length16(48);
    private static final int MINIMUM_ADDRESS_OCTETS = 4;
    //Octet of the identifier, which follows the tag, the control octet or the components
    private static final int ID_OCTET = 1;
    private static final int CONTROL_ID_OCTET = 4;
    private static final int COMPONENT_ID_OCTET = 8;
    //Relative to the identifier
    private static final IntField ID = IntField.length16(0);
    private static final int NAME_START = 16;
    private static final int NAME_OCTETS = 8;
    private static final IntField RESERVED = IntField.length8(80);
    private static final IntField ATTRIBUTE = IntField.length8(88);
    private static final IntField BODY_LENGTH = IntField.length16(96);
    private static final int FIXED_OCTETS = 14;

    /**
     * Address of a group.  The high bit of the control octet selects the two components, which are -1 when absent.
     */
    public record Address(int control, int component20, int component16)
    {
    }

    GroupDefinition(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return (!hasAddress() || getAvailableOctets() >= MINIMUM_ADDRESS_OCTETS) &&
            getAvailableOctets() >= getIdOctet() + FIXED_OCTETS && getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return getIdOctet() + FIXED_OCTETS + getBodyLength();
    }

    private boolean hasAddress()
    {
        return PresenceRecordType.fromValue(getTag()) == PresenceRecordType.ADDRESSED_GROUP_DEFINITION;
    }

    private boolean hasComponents()
    {
        return hasAddress() && (getInt(CONTROL) & CONTROL_EXTENDED) != 0;
    }

    private int getIdOctet()
    {
        return hasComponents() ? COMPONENT_ID_OCTET : hasAddress() ? CONTROL_ID_OCTET : ID_OCTET;
    }

    /**
     * Value that precedes the address, or -1
     */
    public int getPrefix()
    {
        return hasAddress() ? getInt(PREFIX) : -1;
    }

    public Optional<Address> getAddress()
    {
        return hasAddress() ? Optional.of(new Address(getInt(CONTROL), hasComponents() ? getInt(COMPONENT_20) : -1,
            hasComponents() ? getInt(COMPONENT_16) : -1)) : Optional.empty();
    }

    public int getId()
    {
        return getInt(ID, 8 * getIdOctet());
    }

    public String getName()
    {
        return getText(8 * getIdOctet() + NAME_START, NAME_OCTETS);
    }

    public int getReserved()
    {
        return getInt(RESERVED, 8 * getIdOctet());
    }

    public int getAttribute()
    {
        return getInt(ATTRIBUTE, 8 * getIdOctet());
    }

    public int getBodyLength()
    {
        return getInt(BODY_LENGTH, 8 * getIdOctet());
    }

    @Override
    public String toString()
    {
        return "GroupDefinition[tag=" + getTag() + ", prefix=" + getPrefix() + ", address=" + getAddress() +
            ", id=" + getId() + ", name=" + getName() + ", reserved=" + getReserved() + ", attribute=" +
            getAttribute() + ", bodyLength=" + getBodyLength() + "]";
    }
}
