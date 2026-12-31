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
import java.util.OptionalInt;

/**
 * Emergency and emergency clear requests.  The fields are candidates, since these messages haven't been observed in
 * recordings.  They are relative to the 49 service octet.
 */
public final class EmergencyService extends MessageFields
{
    private static final IntField VERSION = IntField.length8(8);
    private static final IntField TYPE = IntField.length8(16);
    private static final int NAME_START = 32;
    private static final int NAME_OCTETS = 11;
    private static final int ALIAS_START = 120;
    private static final int ALIAS_OCTETS = 9;
    private static final int RADIO_START = 192;
    private static final IntField COUNTER = IntField.length16(240);
    //Version 6 added the source, before the position
    private static final IntField SOURCE = IntField.length8(256);
    private static final int POSITION_OCTET = 32;
    private static final int VERSION_6_POSITION_OCTET = 33;
    private static final int CLEAR_RADIO_START = 120;
    private static final IntField CLEAR_COUNTER = IntField.length16(168);
    private static final int CLEAR_OCTETS = 23;

    EmergencyService(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    boolean isValid()
    {
        return switch(ServiceType.fromValue(getInt(TYPE)))
        {
            case EMERGENCY_REQUEST -> getAvailableOctets() == getPositionOctet() + PositionRecord.LENGTH;
            case EMERGENCY_CLEAR_REQUEST -> getAvailableOctets() == CLEAR_OCTETS;
            default -> false;
        };
    }

    private boolean isClear()
    {
        return ServiceType.fromValue(getInt(TYPE)) == ServiceType.EMERGENCY_CLEAR_REQUEST;
    }

    private boolean hasSource()
    {
        return !isClear() && getInt(VERSION) >= 6;
    }

    private int getPositionOctet()
    {
        return hasSource() ? VERSION_6_POSITION_OCTET : POSITION_OCTET;
    }

    public String getName()
    {
        return getText(NAME_START, NAME_OCTETS);
    }

    /**
     * Alias, or an empty string
     */
    public String getAlias()
    {
        return isClear() ? "" : getText(ALIAS_START, ALIAS_OCTETS);
    }

    public TalkgroupSetBroadcast.Radio getRadio()
    {
        return getRadio(isClear() ? CLEAR_RADIO_START : RADIO_START);
    }

    public int getCounter()
    {
        return getInt(isClear() ? CLEAR_COUNTER : COUNTER);
    }

    /**
     * Raw source of the position, in an emergency request since version 6
     */
    public OptionalInt getSourceCode()
    {
        return hasSource() ? OptionalInt.of(getInt(SOURCE)) : OptionalInt.empty();
    }

    /**
     * Position, in an emergency request
     */
    public Optional<PositionRecord> getPosition()
    {
        return isClear() ? Optional.empty() :
            Optional.of(new PositionRecord(getMessage(), getOffset() + 8 * getPositionOctet()));
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("RADIO:").append(getRadio()).append(" COUNTER:").append(getCounter());

        if(!getName().isEmpty())
        {
            sb.append(" NAME:").append(getName());
        }

        if(!getAlias().isEmpty())
        {
            sb.append(" ALIAS:").append(getAlias());
        }

        getPosition().ifPresent(position ->
        {
            PositionDatagram.Source source = PositionDatagram.Source.fromValue(getSourceCode().orElse(-1));
            sb.append(" SOURCE:").append(source);

            if(source == PositionDatagram.Source.UNKNOWN)
            {
                sb.append("(").append(getSourceCode().orElseThrow()).append(")");
            }

            sb.append(position.describe(source == PositionDatagram.Source.UNSPECIFIED,
                source == PositionDatagram.Source.SITE));
        });

        return sb.toString();
    }
}
