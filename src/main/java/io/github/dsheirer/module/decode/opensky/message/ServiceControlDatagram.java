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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Candidate UDP service control records, which haven't been observed in recordings.  The names are descriptive.  The
 * fields are relative to the UDP payload.
 */
public final class ServiceControlDatagram extends LinkMessage
{
    private static final IntField VERSION = IntField.length8(0);
    private static final IntField RECORD = IntField.length16(8);
    private static final int RECORD_REPLY = 0x4C01;
    private static final int RECORD_REPLY_WITH_STATUS = 0x4C02;
    private static final int RECORD_REQUEST = 0x4C03;
    private static final int RECORD_NOTIFICATION = 0x4D04;
    private static final IntField REFERENCE = IntField.length8(24);
    private static final int REPLY_OCTETS = 4;
    private static final IntField STATUS = IntField.length8(32);
    private static final int STATUS_OCTETS = 5;
    private static final int MAX_STATUS = 0xFD;
    private static final IntField NOTIFICATION = IntField.length8(32);
    private static final int NOTIFICATION_CLEARED = 1;
    private static final int NOTIFICATION_REPLACED = 3;
    private static final IntField SERVICE_COUNT = IntField.length8(40);
    private static final IntField SERVICE = IntField.length8(48);
    private static final int NOTIFICATION_OCTETS = 7;
    private static final IntField REQUEST = IntField.length8(32);
    private static final FragmentedIntField VALUE_LENGTH = littleEndian16(40);
    private static final int VALUE_START = 56;
    private static final int VALUE_OCTET = 7;
    private static final IntField PROFILE = IntField.length8(56);
    private static final IntField POSITION = IntField.length8(64);
    private static final FragmentedIntField TIMER_DURATION = littleEndian16(56);
    //Destination of request 4.  The unused bit and the two flags are the low bits of their nibbles.
    private static final IntField DESTINATION_UNUSED = IntField.range(59, 59);
    private static final IntField DESTINATION_EXPLICIT = IntField.range(63, 63);
    private static final IntField DESTINATION_INDEX = IntField.length8(64);
    private static final int MAX_DESTINATION_INDEX = 9;
    private static final IntField DESTINATION_IS_TEXT = IntField.range(79, 79);
    //These radio components are little endian, unlike those in talkgroup set broadcasts
    private static final FragmentedIntField DESTINATION_REGION = littleEndian16(80);
    private static final FragmentedIntField DESTINATION_AGENCY = littleEndian16(96);
    private static final FragmentedIntField DESTINATION_UNIT = littleEndian16(112);
    private static final int DESTINATION_TEXT_START = 80;
    private static final int DESTINATION_TEXT_OCTETS = 20;
    private static final int TEXT_DESTINATION_LENGTH = 23;
    private final int mOffset;

    public enum Type
    {
        REPLY, REPLY_WITH_STATUS, REQUEST, PEER_CLEARED, PEER_REPLACED, UNKNOWN
    }

    public enum Selection
    {
        INDEX, PREVIOUS, NEXT, CURRENT, UNKNOWN;

        static Selection fromValue(int value)
        {
            return switch(value)
            {
                case 0xFD -> PREVIOUS;
                case 0xFE -> NEXT;
                case 0xFF -> CURRENT;
                default -> value >= 0 && value < 16 ? INDEX : UNKNOWN;
            };
        }
    }

    public enum DestinationFormat
    {
        INDEX, RADIO, TEXT, UNKNOWN
    }

    /** Raw selector for a profile or a position within a profile. Direct indices start at zero. */
    public record Selector(int value)
    {
        public Selection selection()
        {
            return Selection.fromValue(value);
        }

        @Override
        public String toString()
        {
            return switch(selection())
            {
                case INDEX -> "INDEX " + value;
                case UNKNOWN -> "UNKNOWN(%02X)".formatted(value);
                default -> selection().name();
            };
        }
    }

    public record ProfileSelection(Selector profile, Selector position)
    {
    }

    ServiceControlDatagram(CorrectedBinaryMessage message, int offset)
    {
        super(message);
        mOffset = offset;
    }

    /**
     * Indicates if the UDP payload is a service control record
     * @param offset to the first bit of the payload
     */
    static boolean isValid(CorrectedBinaryMessage message, int offset)
    {
        int octets = getOctets(message) - offset / 8;

        if(octets < REPLY_OCTETS || message.getInt(VERSION, offset) != 1)
        {
            return false;
        }

        return switch(getType(message, offset))
        {
            case REPLY -> octets == REPLY_OCTETS;
            case REPLY_WITH_STATUS -> octets == STATUS_OCTETS && message.getInt(STATUS, offset) <= MAX_STATUS;
            case REQUEST -> octets >= VALUE_OCTET && octets == VALUE_OCTET + message.getInt(VALUE_LENGTH, offset) &&
                isValidRequest(message, offset);
            //Only recognize the notifications for a single service, 46 or 4C
            case PEER_CLEARED, PEER_REPLACED -> octets == NOTIFICATION_OCTETS &&
                message.getInt(SERVICE_COUNT, offset) == 1 && (message.getInt(SERVICE, offset) == 0x46 ||
                message.getInt(SERVICE, offset) == 0x4C);
            case UNKNOWN -> false;
        };
    }

    private static boolean isValidRequest(CorrectedBinaryMessage message, int offset)
    {
        ServiceRequest request = ServiceRequest.fromValue(message.getInt(REQUEST, offset));
        int length = message.getInt(VALUE_LENGTH, offset);

        if(request == ServiceRequest.DESTINATION && length >= 3 && message.getInt(DESTINATION_IS_TEXT, offset) == 1)
        {
            return length == TEXT_DESTINATION_LENGTH;
        }

        return request != ServiceRequest.UNKNOWN && length == request.getValueLength();
    }

    private static Type getType(CorrectedBinaryMessage message, int offset)
    {
        return switch(message.getInt(RECORD, offset))
        {
            case RECORD_REPLY -> Type.REPLY;
            case RECORD_REPLY_WITH_STATUS -> Type.REPLY_WITH_STATUS;
            case RECORD_REQUEST -> Type.REQUEST;
            case RECORD_NOTIFICATION -> switch(message.getInt(NOTIFICATION, offset))
            {
                case NOTIFICATION_CLEARED -> Type.PEER_CLEARED;
                case NOTIFICATION_REPLACED -> Type.PEER_REPLACED;
                default -> Type.UNKNOWN;
            };
            default -> Type.UNKNOWN;
        };
    }

    private int getInt(IntField field)
    {
        return getMessage().getInt(field, mOffset);
    }

    private int getInt(FragmentedIntField field)
    {
        return getMessage().getInt(field, mOffset);
    }

    public Type getType()
    {
        return getType(getMessage(), mOffset);
    }

    /** Octet echoed by replies or retained from service setup for peer notifications. */
    public int getReference()
    {
        return getInt(REFERENCE);
    }

    public OptionalInt getStatus()
    {
        return getType() == Type.REPLY_WITH_STATUS ? OptionalInt.of(getInt(STATUS)) : OptionalInt.empty();
    }

    /** Raw code of a request */
    public OptionalInt getRequestCode()
    {
        return getType() == Type.REQUEST ? OptionalInt.of(getInt(REQUEST)) : OptionalInt.empty();
    }

    /** Meaning of the request code, or unknown if this isn't a request */
    public ServiceRequest getRequest()
    {
        return ServiceRequest.fromValue(getRequestCode().orElse(-1));
    }

    public OptionalInt getAffectedService()
    {
        return getType() == Type.PEER_CLEARED || getType() == Type.PEER_REPLACED ? OptionalInt.of(getInt(SERVICE)) :
            OptionalInt.empty();
    }

    /** Selectors of a profile selection request */
    public Optional<ProfileSelection> getProfileSelection()
    {
        return getRequest().isProfileSelection() ? Optional.of(new ProfileSelection(new Selector(getInt(PROFILE)),
            new Selector(getInt(POSITION)))) : Optional.empty();
    }

    /** The destination is an indexed entry or an explicit radio or text. */
    public DestinationFormat getDestinationFormat()
    {
        if(getRequest() != ServiceRequest.DESTINATION || getInt(DESTINATION_UNUSED) == 1)
        {
            return DestinationFormat.UNKNOWN;
        }

        if(getInt(DESTINATION_EXPLICIT) == 0)
        {
            return getInt(DESTINATION_INDEX) <= MAX_DESTINATION_INDEX ? DestinationFormat.INDEX :
                DestinationFormat.UNKNOWN;
        }

        return getInt(DESTINATION_IS_TEXT) == 1 ? DestinationFormat.TEXT : DestinationFormat.RADIO;
    }

    public Optional<String> getDestination()
    {
        return switch(getDestinationFormat())
        {
            case INDEX -> Optional.of(Integer.toString(getInt(DESTINATION_INDEX)));
            case RADIO -> Optional.of(new TalkgroupSetBroadcast.Radio(getInt(DESTINATION_REGION),
                getInt(DESTINATION_AGENCY), getInt(DESTINATION_UNIT))).filter(radio -> radio.region() <= 999 &&
                radio.agency() <= 999 && radio.unit() <= 9999).map(TalkgroupSetBroadcast.Radio::toString);
            case TEXT -> Optional.of(MessageFields.getText(getMessage(), mOffset + DESTINATION_TEXT_START,
                DESTINATION_TEXT_OCTETS)).filter(text -> !text.isEmpty());
            case UNKNOWN -> Optional.empty();
        };
    }

    /** Timer duration in seconds. */
    public OptionalInt getTimerDuration()
    {
        return getRequest() == ServiceRequest.TIMER_START ? OptionalInt.of(getInt(TIMER_DURATION)) :
            OptionalInt.empty();
    }

    /** Raw value of a request, in hexadecimal */
    private String getValue()
    {
        return getMessage().getHex(mOffset + VALUE_START, getMessage().size() - 1);
    }

    private String describeRequest()
    {
        return switch(getRequest())
        {
            case PROFILE_SELECTION_1, PROFILE_SELECTION_2, PROFILE_SELECTION_3 -> getProfileSelection()
                .map(selection -> " PROFILE:" + selection.profile() + " TG POSITION:" + selection.position()).orElse("");
            case DESTINATION -> getDestination().map(value -> " " + getDestinationFormat() + ":" + value).orElse("");
            case TIMER_START -> " " + getRequest() + " DURATION:" + getTimerDuration().orElseThrow();
            case END_CALL, ACCEPT_CALL, REJECT_CALL, TIMER_CANCEL -> " " + getRequest();
            case UNKNOWN -> "";
        };
    }

    @Override
    public String toString()
    {
        String description = switch(getType())
        {
            case REQUEST -> " CODE:" + getRequestCode().orElseThrow() + describeRequest() + " VALUE:" + getValue();
            case REPLY_WITH_STATUS -> " STATUS:" + getStatus().orElseThrow();
            case PEER_CLEARED, PEER_REPLACED -> " SERVICE:%02X".formatted(getAffectedService().orElseThrow());
            case REPLY, UNKNOWN -> "";
        };

        return "UDP SERVICE CONTROL " + getType() + " REF:" + getReference() + description;
    }
}
