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
import io.github.dsheirer.bits.LongField;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * Call control fields shared by service envelopes and UDP.  The fields are candidates, since these messages haven't been
 * observed in recordings.  They are relative to the 49 service octet, and the positions of the fields that follow the
 * radio depend on the type of message.
 */
public final class CallService extends MessageFields
{
    private static final IntField TYPE = IntField.length8(16);
    private static final IntField SEQUENCE = IntField.length8(24);
    //Each text is an octet with its length, followed by the characters
    private static final int NAME_START = 32;
    private static final int NAME_CHARACTERS = 11;
    private static final int LONG_NAME_CHARACTERS = 19;
    private static final int ALIAS_CHARACTERS = 8;
    private static final int DESTINATION_START = 256;
    private static final int DESTINATION_CHARACTERS = 19;
    //The name is followed by the radio, or by an alias and then the radio
    private static final int RADIO_START = 128;
    private static final int ALIAS_START = 128;
    private static final int ALIAS_RADIO_START = 208;
    private static final int LONG_NAME_ALIAS_START = 200;
    private static final int LONG_NAME_RADIO_START = 280;
    private static final int SECOND_PARTY_OFFSET = 296;
    private static final LongField REFERENCE = LongField.length32(176);
    private static final LongField ACCEPT_REFERENCE = LongField.length32(256);
    private static final LongField RELEASE_REFERENCE = LongField.length32(192);
    //The purpose of the 18 octets before this reference is unknown
    private static final LongField INCOMING_REFERENCE = LongField.length32(472);
    private static final LongField CONNECT_REFERENCE = LongField.length32(640);
    private static final IntField RELEASE_CALL_GROUP = IntField.length16(176);
    private static final IntField CONNECT_CALL_GROUP = IntField.length16(624);
    private static final IntField REJECT_REASON = IntField.length8(208);
    private static final IntField RELEASE_REASON = IntField.length8(224);
    private static final IntField SETUP_FAILURE_REASON = IntField.length8(176);
    private static final IntField SETUP_RESPONSE_TIMER = IntField.length8(208);
    private static final IntField INCOMING_TIMER = IntField.length8(504);
    private static final IntField CONNECT_TIMER = IntField.length8(672);
    //The connect timer is in minutes, and its countdown has an additional second
    private static final int CONNECT_TIMER_UNIT_SECONDS = 60;
    private static final int CONNECT_TIMER_ADDITIONAL_SECONDS = 1;

    /**
     * Party to a call.  The roles of the parties are inferred from the call setup, and don't indicate who is talking.
     */
    public record Party(String name, String alias, TalkgroupSetBroadcast.Radio radio)
    {
    }

    CallService(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    boolean isValid()
    {
        ServiceType type = getType();

        if(!type.isCall() || getAvailableOctets() != type.getCallLength())
        {
            return false;
        }

        return isCountedText(NAME_START, hasLongName() ? LONG_NAME_CHARACTERS : NAME_CHARACTERS) &&
            (!hasAlias() || isCountedText(getAliasStart(), ALIAS_CHARACTERS)) &&
            (type != ServiceType.CALL_SETUP || isCountedText(DESTINATION_START, DESTINATION_CHARACTERS)) &&
            (type != ServiceType.CALL_CONNECT ||
                (isCountedText(SECOND_PARTY_OFFSET + NAME_START, LONG_NAME_CHARACTERS) &&
                    isCountedText(SECOND_PARTY_OFFSET + LONG_NAME_ALIAS_START, ALIAS_CHARACTERS)));
    }

    private ServiceType getType()
    {
        return ServiceType.fromValue(getInt(TYPE));
    }

    private boolean hasLongName()
    {
        return getType() == ServiceType.CALL_INCOMING || getType() == ServiceType.CALL_CONNECT;
    }

    private boolean hasAlias()
    {
        return hasLongName() || getType() == ServiceType.CALL_SETUP || getType() == ServiceType.CALL_ACCEPT;
    }

    private int getAliasStart()
    {
        return hasLongName() ? LONG_NAME_ALIAS_START : ALIAS_START;
    }

    private OptionalInt getOptional(IntField field)
    {
        return OptionalInt.of(getInt(field));
    }

    private OptionalLong getOptional(LongField field)
    {
        return OptionalLong.of(getLong(field));
    }

    public int getSequence()
    {
        return getInt(SEQUENCE);
    }

    public String getName()
    {
        return getCountedText(NAME_START);
    }

    /**
     * Alias, or an empty string
     */
    public String getAlias()
    {
        return hasAlias() ? getCountedText(getAliasStart()) : "";
    }

    public TalkgroupSetBroadcast.Radio getRadio()
    {
        return getRadio(hasLongName() ? LONG_NAME_RADIO_START : hasAlias() ? ALIAS_RADIO_START : RADIO_START);
    }

    /**
     * Destination of a call setup, or an empty string
     */
    public String getDestination()
    {
        return getType() == ServiceType.CALL_SETUP ? getCountedText(DESTINATION_START) : "";
    }

    /**
     * Second party of a call connect
     */
    public Optional<Party> getSecondParty()
    {
        return getType() == ServiceType.CALL_CONNECT ?
            Optional.of(new Party(getCountedText(SECOND_PARTY_OFFSET + NAME_START),
                getCountedText(SECOND_PARTY_OFFSET + LONG_NAME_ALIAS_START),
                getRadio(SECOND_PARTY_OFFSET + LONG_NAME_RADIO_START))) : Optional.empty();
    }

    private Party getFirstParty()
    {
        return new Party(getName(), getAlias(), getRadio());
    }

    /**
     * Radio that started the call, which is inferred.  It's the first of the two parties in a call connect.
     */
    public Optional<Party> getCallingParty()
    {
        return switch(getType())
        {
            case CALL_SETUP, CALL_INCOMING, CALL_CONNECT -> Optional.of(getFirstParty());
            default -> Optional.empty();
        };
    }

    /**
     * Radio that was called, which is inferred.  A call setup only has the dialed destination, which can be abbreviated.
     */
    public Optional<Party> getCalledParty()
    {
        return getType() == ServiceType.CALL_ACCEPT ? Optional.of(getFirstParty()) : getSecondParty();
    }

    public OptionalLong getReference()
    {
        return switch(getType())
        {
            case CALL_ACCEPT -> getOptional(ACCEPT_REFERENCE);
            case CALL_RELEASE, CALL_NETWORK_RELEASE -> getOptional(RELEASE_REFERENCE);
            case CALL_INCOMING -> getOptional(INCOMING_REFERENCE);
            case CALL_CONNECT -> getOptional(CONNECT_REFERENCE);
            case CALL_SETUP, CALL_SETUP_FAILURE -> OptionalLong.empty();
            default -> getOptional(REFERENCE);
        };
    }

    /**
     * Raw call group, for the connect and release messages.  A value of zero indicates no group.
     */
    public OptionalInt getRawCallGroup()
    {
        return switch(getType())
        {
            case CALL_RELEASE, CALL_NETWORK_RELEASE -> getOptional(RELEASE_CALL_GROUP);
            case CALL_CONNECT -> getOptional(CONNECT_CALL_GROUP);
            default -> OptionalInt.empty();
        };
    }

    /**
     * Group assigned to the call, for the connect and release messages that have one
     */
    public OptionalInt getCallGroup()
    {
        OptionalInt group = getRawCallGroup();
        return group.orElse(0) == 0 ? OptionalInt.empty() : group;
    }

    /**
     * Raw timer, for the setup response, incoming and connect messages
     */
    public OptionalInt getTimer()
    {
        return switch(getType())
        {
            case CALL_SETUP_RESPONSE -> getOptional(SETUP_RESPONSE_TIMER);
            case CALL_INCOMING -> getOptional(INCOMING_TIMER);
            case CALL_CONNECT -> getOptional(CONNECT_TIMER);
            default -> OptionalInt.empty();
        };
    }

    /**
     * Candidate duration of the timer in seconds, for the setup response and connect messages.  A setup response timer
     * of zero isn't used.  The units of the incoming call timer are unknown.
     */
    public OptionalInt getCountdownSeconds()
    {
        return switch(getType())
        {
            case CALL_SETUP_RESPONSE -> getOptional(SETUP_RESPONSE_TIMER);
            case CALL_CONNECT -> OptionalInt.of(CONNECT_TIMER_UNIT_SECONDS * getInt(CONNECT_TIMER) +
                CONNECT_TIMER_ADDITIONAL_SECONDS);
            default -> OptionalInt.empty();
        };
    }

    /**
     * Raw reason, for the reject, release and setup failure messages
     */
    public OptionalInt getReason()
    {
        return switch(getType())
        {
            case CALL_REJECT -> getOptional(REJECT_REASON);
            case CALL_RELEASE, CALL_NETWORK_RELEASE -> getOptional(RELEASE_REASON);
            case CALL_SETUP_FAILURE -> getOptional(SETUP_FAILURE_REASON);
            default -> OptionalInt.empty();
        };
    }

    /**
     * Meaning of the reason, for the messages from the network
     */
    public Optional<NetworkCallReason> getNetworkReason()
    {
        return switch(getType())
        {
            case CALL_SETUP_FAILURE, CALL_NETWORK_RELEASE ->
                Optional.of(NetworkCallReason.fromValue(getReason().orElseThrow()));
            default -> Optional.empty();
        };
    }

    /**
     * Meaning of the reason, for the messages from a radio
     */
    public Optional<RadioCallReason> getRadioReason()
    {
        return switch(getType())
        {
            case CALL_REJECT, CALL_RELEASE ->
                Optional.of(RadioCallReason.fromValue(getType(), getReason().orElseThrow()));
            default -> Optional.empty();
        };
    }

    private static void appendParty(StringBuilder sb, Party party)
    {
        sb.append("RADIO:").append(party.radio());

        if(!party.name().isEmpty())
        {
            sb.append(" NAME:").append(party.name());
        }

        if(!party.alias().isEmpty())
        {
            sb.append(" ALIAS:").append(party.alias());
        }
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        Optional<Party> caller = getCallingParty();

        if(caller.isPresent())
        {
            appendParty(sb.append("CALLER "), caller.get());
        }
        else if(getType() != ServiceType.CALL_ACCEPT)
        {
            appendParty(sb, getFirstParty());
        }

        getCalledParty().ifPresent(party -> appendParty(sb.append(sb.isEmpty() ? "CALLED " : " CALLED "), party));

        if(!getDestination().isEmpty())
        {
            sb.append(" DESTINATION:").append(getDestination());
        }

        getTimer().ifPresent(value -> sb.append(" TIMER:").append(value));
        getCountdownSeconds().ifPresent(seconds -> sb.append(seconds == 0 ? " (idle)" : " (~" + seconds + "s)"));
        getReference().ifPresent(value -> sb.append(" REF:").append(value));
        getCallGroup().ifPresent(group -> sb.append(" CALL GROUP:").append(group));
        getReason().ifPresent(value -> sb.append(" REASON:").append(value));
        getNetworkReason().ifPresent(value -> sb.append(" ").append(value));
        getRadioReason().ifPresent(value -> sb.append(" ").append(value));
        return sb.toString();
    }
}
