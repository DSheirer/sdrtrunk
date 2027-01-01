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
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Fields relative to the 49 service octet in link and UDP envelopes. */
public abstract class ServicePayload extends LinkMessage
{
    private static final IntField SERVICE = IntField.length8(0);
    private static final int SERVICE_MESSAGE = 0x49;
    private static final IntField VERSION = IntField.length8(8);
    private static final IntField TYPE = IntField.length8(16);
    protected static final IntField SEQUENCE = IntField.length8(24);
    private static final IntField REGISTRATION_REASON = IntField.length8(32);
    private static final IntField SECONDARY_POSITIONS = IntField.length16(32);
    private static final IntField SELECTED_POSITIONS = IntField.length16(48);
    //Follows the profile positions in a network acknowledge since version 7
    private static final int VERSION_RADIO_INHIBIT = 7;
    private static final IntField RADIO_INHIBIT = IntField.length8(64);
    private static final int INHIBITED = 1;
    //Talkgroup sets, which follow the profile positions in a network acknowledge since version 8
    private static final int VERSION_TALKGROUP_SETS = 8;
    private static final IntField SET_COUNT = IntField.length8(88);
    private static final int SETS_OCTET = 12;
    private static final int SET_OCTETS = 10;
    //Relative to the set.  The length includes the tag and the length.
    private static final IntField SET_TAG = IntField.length8(0);
    private static final int TAG_SET = 0x8E;
    private static final IntField SET_LENGTH = IntField.length8(8);
    private static final IntField SET_GROUP = IntField.length16(16);
    private static final IntField SET_SEQUENCE = IntField.length8(32);
    private static final IntField SET_ATTRIBUTES = IntField.length8(40);
    private static final IntField SET_MEMBERS = IntField.range(48, 79);
    private final int mOffset;

    /**
     * Talkgroup set that a unit belongs to
     * @param group that identifies the set (see TalkgroupSetBroadcast)
     * @param sequence number of the set, the same as in the set's broadcast
     * @param attributes of the set, the same as in the set's broadcast
     * @param members of the set, as a mask of positions in the unit's selected profile of up to 16 talkgroups, which isn't
     * in the message
     */
    public record TalkgroupSet(int group, int sequence, int attributes, int members)
    {
    }

    /**
     * Constructs an instance
     * @param message with the service
     * @param offset to the first bit of the 49 service octet
     */
    protected ServicePayload(CorrectedBinaryMessage message, int offset)
    {
        super(message);
        mOffset = offset;
    }

    /**
     * Number of octets in the service, starting with the 49 service octet
     */
    protected int getServiceOctets()
    {
        return getOctets(getMessage()) - mOffset / 8;
    }

    /** Meaning of the service type, or unknown if the service octet or the length of the message isn't valid for it */
    public ServiceType getServiceType()
    {
        ServiceType type = ServiceType.fromValue(getServiceInt(TYPE), getServiceOctets());

        if(getServiceInt(SERVICE) != SERVICE_MESSAGE ||
            (type.isAlert() && !new AlertService(getMessage(), mOffset).isValid()))
        {
            return ServiceType.UNKNOWN;
        }

        return type;
    }

    /**
     * Version of the service.  Versions 7 and 8 have been observed, and each unit always had the same version.
     */
    public int getVersion()
    {
        return getServiceInt(VERSION);
    }

    /**
     * Talkgroup sets that have any of the unit's talkgroups, or an empty list
     */
    public List<TalkgroupSet> getTalkgroupSets()
    {
        List<TalkgroupSet> sets = new ArrayList<>();

        if(getServiceType() == ServiceType.NETWORK_ACKNOWLEDGE && getVersion() >= VERSION_TALKGROUP_SETS &&
            getServiceOctets() >= SETS_OCTET &&
            getServiceOctets() == SETS_OCTET + SET_OCTETS * getServiceInt(SET_COUNT))
        {
            for(int x = 0; x < getServiceInt(SET_COUNT); x++)
            {
                int offset = mOffset + 8 * (SETS_OCTET + SET_OCTETS * x);

                if(getMessage().getInt(SET_TAG, offset) == TAG_SET &&
                    getMessage().getInt(SET_LENGTH, offset) == SET_OCTETS)
                {
                    sets.add(new TalkgroupSet(getMessage().getInt(SET_GROUP, offset),
                        getMessage().getInt(SET_SEQUENCE, offset), getMessage().getInt(SET_ATTRIBUTES, offset),
                        getMessage().getInt(SET_MEMBERS, offset)));
                }
            }
        }

        return sets;
    }

    /**
     * Value of a field relative to the 49 service octet
     */
    protected int getServiceInt(IntField field)
    {
        return getMessage().getInt(field, mOffset);
    }

    /**
     * Indicates if the message has all of a field that is relative to the 49 service octet
     */
    private boolean hasServiceField(IntField field)
    {
        return getMessage().size() > mOffset + field.end();
    }

    protected boolean hasProfile()
    {
        ServiceType type = getServiceType();
        return (type == ServiceType.NETWORK_ACKNOWLEDGE || type == ServiceType.PROFILE_ACKNOWLEDGE) &&
            hasServiceField(SELECTED_POSITIONS);
    }

    /** Mask for the selected profile, bit zero first, or -1 when the acknowledgement is absent or incomplete. */
    public int getProfilePositions()
    {
        return hasProfile() ? getServiceInt(SELECTED_POSITIONS) : -1;
    }

    /** Mask for the additional configured profile. Zero alone does not establish whether one is configured. */
    public int getSecondaryProfilePositions()
    {
        return hasProfile() ? getServiceInt(SECONDARY_POSITIONS) : -1;
    }

    /**
     * Indicates if a network acknowledge tells the radio that it's inhibited (disabled), the same as an alert with the
     * radio inhibit subtype does.  The meaning is a candidate, since no inhibit alert has been observed in recordings.
     */
    public boolean isRadioInhibited()
    {
        return getServiceType() == ServiceType.NETWORK_ACKNOWLEDGE && getVersion() >= VERSION_RADIO_INHIBIT &&
            hasServiceField(RADIO_INHIBIT) && getServiceInt(RADIO_INHIBIT) == INHIBITED;
    }

    /** Raw reason in a network negative acknowledgement, or -1 when absent. */
    public int getRegistrationReasonCode()
    {
        return getServiceType() == ServiceType.NETWORK_NEGATIVE_ACKNOWLEDGE && hasServiceField(REGISTRATION_REASON) ?
            getServiceInt(REGISTRATION_REASON) : -1;
    }

    public RegistrationReason getRegistrationReason()
    {
        return RegistrationReason.fromValue(getRegistrationReasonCode());
    }

    public Optional<PresenceService> getPresenceService()
    {
        return getServiceType() == ServiceType.PRESENCE ? Optional.of(new PresenceService(getMessage(), mOffset))
            .filter(PresenceService::isValid) : Optional.empty();
    }

    public Optional<EmergencyService> getEmergencyService()
    {
        return getServiceType().isEmergency() ? Optional.of(new EmergencyService(getMessage(), mOffset))
            .filter(EmergencyService::isValid) : Optional.empty();
    }

    public Optional<AlertService> getAlertService()
    {
        return getServiceType().isAlert() ? Optional.of(new AlertService(getMessage(), mOffset))
            .filter(AlertService::isValid) : Optional.empty();
    }

    public Optional<CallService> getCallService()
    {
        return getServiceType().isCall() ? Optional.of(new CallService(getMessage(), mOffset))
            .filter(CallService::isValid) : Optional.empty();
    }

    private String describeRegistration()
    {
        if(getRegistrationReasonCode() >= 0)
        {
            return "REASON:" + getRegistrationReasonCode() + " " + getRegistrationReason();
        }

        StringBuilder sb = new StringBuilder();

        if(isRadioInhibited())
        {
            sb.append(" RADIO INHIBITED");
        }

        if(getSecondaryProfilePositions() > 0)
        {
            sb.append(" SECONDARY POSITIONS:%04X".formatted(getSecondaryProfilePositions()));
        }

        if(!getTalkgroupSets().isEmpty())
        {
            sb.append(" TALKGROUP SETS ").append(getTalkgroupSets().stream()
                .map(set -> set.group() + " SEQUENCE:" + set.sequence()).toList());
        }

        return sb.toString().stripLeading();
    }

    /**
     * Describes the fields of the service, with a leading space, or an empty string if there aren't any
     */
    protected String describeService()
    {
        ServiceType type = getServiceType();
        String description = type == ServiceType.PRESENCE ? describe(getPresenceService()) :
            type.isEmergency() ? describe(getEmergencyService()) :
            type.isAlert() ? describe(getAlertService()) :
            type.isCall() ? describe(getCallService()) : describeRegistration();
        return description.isEmpty() ? "" : " " + description;
    }

    private static String describe(Optional<? extends MessageFields> service)
    {
        return service.map(MessageFields::toString).orElse("");
    }
}
