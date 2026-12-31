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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Creates the messages in data link frames
 */
public final class LinkMessageFactory
{
    private static final IntField OPCODE = IntField.length16(0);

    private LinkMessageFactory()
    {
    }

    /**
     * Creates the message
     * @param information field of the frame, with at least one octet
     * @param broadcast true for an unnumbered (UI) frame that is addressed to all units, false for a frame to one unit
     * @return message, which is an UnknownLinkMessage if the type isn't recognized or the length is wrong for the type
     */
    public static LinkMessage create(byte[] information, boolean broadcast)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.from(information));

        if(information.length < 2)
        {
            return new UnknownLinkMessage(message);
        }

        LinkMessage created = create(message, Opcode.fromValue(message.getInt(OPCODE), broadcast), broadcast);
        return created != null ? created : new UnknownLinkMessage(message);
    }

    /**
     * Creates the message in a frame reject
     * @param information field of the frame, with at least one octet
     * @return message, which is an UnknownLinkMessage if the length is wrong
     */
    public static LinkMessage createFrameReject(byte[] information)
    {
        return FrameReject.create(new CorrectedBinaryMessage(BinaryMessage.from(information)));
    }

    /** Creates the message, or returns null if the opcode is unknown or the length is wrong for the opcode. */
    private static LinkMessage create(CorrectedBinaryMessage message, Opcode opcode, boolean broadcast)
    {
        return switch(opcode)
        {
            case CHANNEL_BROADCAST -> ChannelBroadcast.isValid(message) ? new ChannelBroadcast(message) : null;
            case OTHER_CHANNEL_BROADCAST ->
                OtherChannelBroadcast.isValid(message) ? new OtherChannelBroadcast(message) : null;
            case NETWORK_PARAMETERS_1_BROADCAST, NETWORK_PARAMETERS_2_BROADCAST ->
                NetworkParametersBroadcast.isValid(message) ? new NetworkParametersBroadcast(message) : null;
            case NEIGHBOR_CHANNEL_BROADCAST ->
                NeighborChannelBroadcast.isValid(message) ? new NeighborChannelBroadcast(message) : null;
            case SITE_BROADCAST -> SiteInformation.isValid(message) ? new SiteBroadcast(message) : null;
            case NEIGHBOR_BROADCAST -> SiteInformation.isValid(message) ? new NeighborBroadcast(message) : null;
            case NEIGHBOR_LIST_BROADCAST ->
                NeighborListBroadcast.isValid(message) ? new NeighborListBroadcast(message) : null;
            case CALLSIGN_BROADCAST -> CallsignBroadcast.isValid(message) ? new CallsignBroadcast(message) : null;
            case POSITION_RECORD_BROADCAST ->
                PositionRecordBroadcast.isValid(message) ? new PositionRecordBroadcast(message) : null;
            case TALKGROUP_SET_BROADCAST ->
                TalkgroupSetBroadcast.isValid(message) ? new TalkgroupSetBroadcast(message) : null;
            case TALKGROUP_SET_REMOVAL ->
                TalkgroupSetShortBroadcast.isValid(message) ? new TalkgroupSetShortBroadcast(message) : null;
            case TEI_REQUEST, TEI_CHECK, TEI_CHECK_RESPONSE -> TeiManagement.create(message, opcode);
            case TEI_ASSIGNMENT -> TeiAssignment.isValid(message) ? new TeiAssignment(message) : null;
            case TEI_REMOVAL -> TeiRemoval.isValid(message) ? new TeiRemoval(message) : null;
            case REGISTRATION_ACCEPT -> RegistrationAccept.isValid(message) ? new RegistrationAccept(message) : null;
            case SERVICE_MESSAGE -> ServiceMessage.isValid(message) ? new ServiceMessage(message) : null;
            //Security messages are sent to one unit, and are recognized by their protocol
            case UNKNOWN -> !broadcast && SecurityMessage.isValid(message) ? new SecurityMessage(message) : null;
        };
    }
}
