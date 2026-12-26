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

package io.github.dsheirer.module.decode.p25;

import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.ip.IPacket;
import io.github.dsheirer.module.decode.ip.UnknownPacket;
import io.github.dsheirer.module.decode.ip.cellocator.MCGPPacket;
import io.github.dsheirer.module.decode.ip.icmp.ICMPPacket;
import io.github.dsheirer.module.decode.ip.ipv4.IPV4Packet;
import io.github.dsheirer.module.decode.ip.mototrbo.ars.ARSPacket;
import io.github.dsheirer.module.decode.ip.mototrbo.lrrp.LRRPPacket;
import io.github.dsheirer.module.decode.ip.udp.UDPPacket;
import io.github.dsheirer.module.decode.ip.workorder.WorkOrderPacket;
import io.github.dsheirer.module.decode.ip.workorder.WorkOrderPacketType;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.util.PacketUtil;
import java.util.List;

/**
 * Creates decode events for the packet data that is carried by both P25 Phase 1 and P25 HVD channels.
 */
public class P25PacketEventFactory
{
    private P25PacketEventFactory()
    {
    }

    /**
     * Creates the event for a packet, plus a mapped location event when the packet reports a location.
     * @param packet to describe
     * @param timestamp of the message
     * @param channel where the message was received
     * @param identifiers for the events
     * @return events in the order to broadcast, or an empty list when there is no packet
     */
    public static List<IDecodeEvent> create(IPacket packet, long timestamp, IChannelDescriptor channel,
                                            MutableIdentifierCollection identifiers)
    {
        if(packet instanceof IPV4Packet ipv4)
        {
            if(ipv4.getPayload() instanceof UDPPacket udp)
            {
                IPacket payload = udp.getPayload();

                if(payload instanceof ARSPacket)
                {
                    return List.of(create(DecodeEventType.AUTOMATIC_REGISTRATION_SERVICE, payload + " " + ipv4,
                        timestamp, channel, identifiers));
                }
                else if(payload instanceof MCGPPacket)
                {
                    return List.of(create(DecodeEventType.CELLOCATOR, payload + " " + ipv4, timestamp, channel,
                        identifiers));
                }
                else if(payload instanceof LRRPPacket lrrp)
                {
                    return createLRRP(lrrp, ipv4, timestamp, channel, identifiers);
                }
                else if(payload instanceof WorkOrderPacket workOrder)
                {
                    //The payload can be long, so use the headers instead of repeating the payload with the IP packet
                    return List.of(create(getEventType(workOrder.getType()),
                        payload + " " + ipv4.getHeader() + " " + udp.getHeader(), timestamp, channel, identifiers));
                }

                return List.of(create(DecodeEventType.UDP_PACKET, ipv4.toString(), timestamp, channel, identifiers));
            }

            DecodeEventType type = ipv4.getPayload() instanceof ICMPPacket ? DecodeEventType.ICMP_PACKET :
                DecodeEventType.IP_PACKET;
            return List.of(create(type, ipv4.toString(), timestamp, channel, identifiers));
        }
        else if(packet instanceof UnknownPacket)
        {
            return List.of(create(DecodeEventType.UNKNOWN_PACKET, packet.toString(), timestamp, channel, identifiers));
        }

        return List.of();
    }

    private static DecodeEventType getEventType(WorkOrderPacketType type)
    {
        return switch(type)
        {
            case SESSION_START -> DecodeEventType.WORK_ORDER_SESSION_START;
            case ACKNOWLEDGE -> DecodeEventType.WORK_ORDER_ACKNOWLEDGE;
            case DETAILS -> DecodeEventType.WORK_ORDER_DETAILS;
            case DETAILS_CONTINUED -> DecodeEventType.WORK_ORDER_DETAILS_CONTINUED;
            case STATUS -> DecodeEventType.WORK_ORDER_STATUS;
            case UNKNOWN -> DecodeEventType.WORK_ORDER_UNKNOWN;
        };
    }

    private static List<IDecodeEvent> createLRRP(LRRPPacket lrrp, IPV4Packet ipv4, long timestamp,
                                                 IChannelDescriptor channel, MutableIdentifierCollection identifiers)
    {
        IDecodeEvent event = P25DecodeEvent.builder(DecodeEventType.LRRP, timestamp)
            .channel(channel)
            .details(lrrp + " " + ipv4)
            .identifiers(identifiers)
            .protocol(Protocol.LRRP)
            .build();
        GeoPosition position = PacketUtil.extractGeoPosition(lrrp);

        if(position == null)
        {
            return List.of(event);
        }

        return List.of(event, PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, timestamp)
            .channel(channel)
            .identifiers(identifiers)
            .protocol(Protocol.LRRP)
            .location(position)
            .build());
    }

    private static IDecodeEvent create(DecodeEventType type, String details, long timestamp,
                                       IChannelDescriptor channel, MutableIdentifierCollection identifiers)
    {
        return P25DecodeEvent.builder(type, timestamp)
            .channel(channel)
            .identifiers(identifiers)
            .details(details)
            .build();
    }
}
