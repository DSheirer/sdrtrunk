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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;

/**
 * Creates TSDU messages from the TSDU octets.
 */
public class TsduFactory
{
    private TsduFactory()
    {
    }

    /**
     * Creates the TSDU message
     * @param message containing the TSDU octets in field order (CODOP first)
     * @param timestamp of the message
     * @param linkAddress of the HDLC frame that carried the TSDU
     * @param channel that carried the TSDU
     * @return TSDU message
     */
    public static Tsdu create(CorrectedBinaryMessage message, long timestamp, int linkAddress,
                              TetrapolLogicalChannel channel)
    {
        TsduType type = message.size() >= 8 ? TsduType.fromCodop(message.getInt(0, 7)) : TsduType.UNKNOWN;

        return switch(type)
        {
            case D_SYSTEM_INFO -> new SystemInfo(message, timestamp, linkAddress, channel);
            case D_GROUP_ACTIVATION, D_PRIORITY_GRP_ACTIVATION ->
                new GroupActivation(message, timestamp, linkAddress, channel);
            case D_GROUP_REJECT -> new GroupReject(message, timestamp, linkAddress, channel);
            case D_GROUP_PAGING -> new GroupPaging(message, timestamp, linkAddress, channel);
            case D_ECH_OVERLOAD_ID -> new GroupNotification(message, timestamp, linkAddress, channel);
            case D_GROUP_COMPOSITION -> new GroupComposition(message, timestamp, linkAddress, channel);
            case D_BROADCAST_NOTIFICATION -> new BroadcastNotification(message, timestamp, linkAddress, channel);
            case D_CRISIS_NOTIFICATION -> new CrisisNotification(message, timestamp, linkAddress, channel);
            case D_CALL_SETUP, D_EMERGENCY_NOTIFICATION ->
                new CallingAddressTsdu(message, timestamp, linkAddress, channel);
            case D_CALL_CONNECT, D_CONNECT_DCH -> new ChannelAssignmentTsdu(message, timestamp, linkAddress, channel);
            case D_NEIGHBOURING_CELL -> new NeighbouringCell(message, timestamp, linkAddress, channel);
            case D_DDCH_DESCRIPTION -> new DedicatedDataChannelDescription(message, timestamp, linkAddress, channel);
            case D_REGISTRATION_ACK -> new RegistrationAck(message, timestamp, linkAddress, channel);
            case D_REGISTRATION_NAK -> new RegistrationNak(message, timestamp, linkAddress, channel);
            case D_LOCATION_ACTIVITY_ACK -> new LocationActivityAck(message, timestamp, linkAddress, channel);
            case D_DATAGRAM, D_DATAGRAM_NOTIFY -> new Datagram(message, timestamp, linkAddress, channel);
            case D_ADDITIONAL_PARTICIPANTS -> new AdditionalParticipants(message, timestamp, linkAddress, channel);
            case D_REJECT, D_REFUSAL, D_RELEASE, D_RETURN, D_HOOK_ON_INVITATION, D_DATA_END, D_GROUP_IDLE,
                 D_GROUP_END -> new CauseTsdu(message, timestamp, linkAddress, channel);
            case D_GROUP_LIST, D_GROUP_MASTER, D_TKG_PRIO_LIST ->
                new GroupListTsdu(message, timestamp, linkAddress, channel);
            default ->
            {
                TsduLayout layout = TsduLayouts.get(type);
                yield layout != null ? new LayoutTsdu(message, timestamp, linkAddress, channel, layout) :
                    new UnknownTsdu(message, timestamp, linkAddress, channel);
            }
        };
    }
}
