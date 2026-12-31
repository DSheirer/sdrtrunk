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
 * Alert service.  The fields are candidates, since these messages haven't been observed in recordings.  They are relative
 * to the 49 service octet.
 */
public final class AlertService extends MessageFields
{
    private static final IntField VERSION = IntField.length8(8);
    //Version 7 added two octets to the received message, and the body to the acknowledge.  Later versions are assumed to be
    //the same.
    private static final int VERSION_LONG_HEADER = 7;
    private static final IntField TYPE = IntField.length8(16);
    private static final int ALIAS_START = 120;
    private static final int ALIAS_OCTETS = 8;
    private static final int RADIO_START = 192;
    private static final int ACKNOWLEDGE_RADIO_START = 256;
    private static final IntField STATUS = IntField.length8(256);
    //The body is an octet with the number of octets that follow it, a subtype, and the text
    private static final IntField BODY_LENGTH = IntField.length8(0);
    private static final IntField BODY_SUBTYPE = IntField.length8(8);
    private static final int BODY_TEXT_OCTET = 2;
    private static final int REQUEST_BODY_OCTET = 41;
    private static final int RECEIVED_BODY_OCTET = 51;
    private static final int RECEIVED_VERSION_7_BODY_OCTET = 53;
    private static final int ACKNOWLEDGE_BODY_OCTET = 38;
    private static final int STATUS_OCTETS = 33;
    private static final int RESULT_ACKNOWLEDGE_OCTETS = 32;
    private static final int ACKNOWLEDGE_OCTETS = 40;
    private static final int ACKNOWLEDGE_EXTENDED_OCTETS = 42;
    private static final IntField ACKNOWLEDGE_EXTENSION = IntField.length16(320);
    private static final int ACKNOWLEDGE_EXTENSION_VALUE = 0x0203;
    private static final int SUBTYPE_TEXT = 1;
    private static final int SUBTYPE_EXTENDED = 0x11;

    AlertService(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    boolean isValid()
    {
        int octets = getAvailableOctets();

        return switch(getType())
        {
            case ALERT_PROGRESS, ALERT_RESULT -> octets == STATUS_OCTETS;
            case ALERT_RESULT_ACKNOWLEDGE -> octets == RESULT_ACKNOWLEDGE_OCTETS;
            case ALERT_REQUEST, ALERT_RECEIVED -> hasValidBody();
            case ALERT_ACKNOWLEDGE -> hasBody() ? hasValidBody() && (octets == ACKNOWLEDGE_OCTETS ||
                (octets == ACKNOWLEDGE_EXTENDED_OCTETS && getBodySubtype() == SUBTYPE_EXTENDED &&
                    getInt(ACKNOWLEDGE_EXTENSION) == ACKNOWLEDGE_EXTENSION_VALUE)) : octets == ACKNOWLEDGE_BODY_OCTET;
            default -> false;
        };
    }

    private ServiceType getType()
    {
        return ServiceType.fromValue(getInt(TYPE));
    }

    private boolean isStatus()
    {
        return getType() == ServiceType.ALERT_PROGRESS || getType() == ServiceType.ALERT_RESULT;
    }

    private boolean hasBody()
    {
        return switch(getType())
        {
            case ALERT_REQUEST, ALERT_RECEIVED -> true;
            case ALERT_ACKNOWLEDGE -> getInt(VERSION) >= VERSION_LONG_HEADER;
            default -> false;
        };
    }

    private int getBodyOctet()
    {
        return switch(getType())
        {
            case ALERT_REQUEST -> REQUEST_BODY_OCTET;
            case ALERT_RECEIVED -> getInt(VERSION) >= VERSION_LONG_HEADER ? RECEIVED_VERSION_7_BODY_OCTET : RECEIVED_BODY_OCTET;
            default -> ACKNOWLEDGE_BODY_OCTET;
        };
    }

    private boolean hasValidBody()
    {
        int octet = getBodyOctet();
        return getAvailableOctets() >= octet + BODY_TEXT_OCTET &&
            getInt(BODY_LENGTH, 8 * octet) == getAvailableOctets() - octet - 1;
    }

    private int getBodySubtype()
    {
        return getInt(BODY_SUBTYPE, 8 * getBodyOctet());
    }

    /**
     * Subtype of the alert, for the messages that have one
     */
    public OptionalInt getSubtype()
    {
        return hasBody() ? OptionalInt.of(getBodySubtype()) : OptionalInt.empty();
    }

    /**
     * Raw status, for the progress and result messages
     */
    public OptionalInt getStatusCode()
    {
        return isStatus() ? OptionalInt.of(getInt(STATUS)) : OptionalInt.empty();
    }

    /**
     * Meaning of the status, for the progress and result messages
     */
    public Optional<AlertStatus> getStatus()
    {
        return isStatus() ? Optional.of(AlertStatus.fromValue(getType(), getInt(STATUS))) : Optional.empty();
    }

    /**
     * Radio, for the request, received and acknowledge messages
     */
    public Optional<TalkgroupSetBroadcast.Radio> getRadio()
    {
        return switch(getType())
        {
            case ALERT_REQUEST, ALERT_RECEIVED -> Optional.of(getRadio(RADIO_START));
            case ALERT_ACKNOWLEDGE -> Optional.of(getRadio(ACKNOWLEDGE_RADIO_START));
            default -> Optional.empty();
        };
    }

    /**
     * Alias, or an empty string
     */
    public String getAlias()
    {
        return switch(getType())
        {
            case ALERT_REQUEST, ALERT_RECEIVED -> getText(ALIAS_START, ALIAS_OCTETS);
            default -> "";
        };
    }

    /**
     * Text of the alert, or an empty string
     */
    public String getText()
    {
        if(getType() == ServiceType.ALERT_ACKNOWLEDGE || getSubtype().orElse(-1) != SUBTYPE_TEXT)
        {
            return "";
        }

        int octet = getBodyOctet() + BODY_TEXT_OCTET;
        return getText(8 * octet, getAvailableOctets() - octet);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        getStatus().ifPresent(status -> sb.append(" STATUS:").append(status).append(" (")
            .append(getStatusCode().orElseThrow()).append(')'));
        getSubtype().ifPresent(subtype -> sb.append(" SUBTYPE:").append(subtype));
        getRadio().ifPresent(radio -> sb.append(" RADIO:").append(radio));

        if(!getAlias().isEmpty())
        {
            sb.append(" ALIAS:").append(getAlias());
        }

        if(!getText().isEmpty())
        {
            sb.append(" TEXT:").append(getText());
        }

        return sb.toString().stripLeading();
    }
}
