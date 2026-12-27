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

package io.github.dsheirer.module.decode.aprs;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.aprs.identifier.APRSCallsignIdentifier;
import io.github.dsheirer.module.decode.aprs.message.APRSMessageType;
import io.github.dsheirer.module.decode.aprs.message.AX25Address;
import io.github.dsheirer.module.decode.aprs.message.AX25Message;
import io.github.dsheirer.module.decode.aprs.message.ILocatedMessage;
import io.github.dsheirer.module.decode.aprs.message.ThirdParty;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.protocol.Protocol;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * APRS decoder state.  Each packet is an event, where a message with a position is a GPS event that can be mapped.
 */
public class APRSDecoderState extends DecoderState
{
    /**
     * Digipeaters repeat a packet, so the same packet from a station within this time isn't a new event.
     */
    private static final long DUPLICATE_INTERVAL_MS = 30_000;
    private final Map<String,Long> mRecentPackets = new HashMap<>();
    private final Map<String,Integer> mStationPacketCounts = new TreeMap<>();
    private final Set<String> mObjects = new TreeSet<>();
    private final Set<String> mRepeaters = new TreeSet<>();

    /**
     * Constructs an instance
     */
    public APRSDecoderState()
    {
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.APRS;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!(message instanceof AX25Message ax25) || !ax25.isValid())
        {
            return;
        }

        broadcast(new DecoderStateEvent(this, Event.DECODE, State.DATA));

        for(AX25Address repeater : ax25.getRepeaters())
        {
            if(repeater.isRepeated())
            {
                mRepeaters.add(repeater.toString());
            }
        }

        //A gateway station transmits third party messages, so the event is for the station that sent the message
        AX25Message content = ax25 instanceof ThirdParty thirdParty && thirdParty.getThirdPartyMessage() != null ?
            thirdParty.getThirdPartyMessage() : ax25;

        if(!isDuplicate(content))
        {
            mStationPacketCounts.merge(content.getSource().toString(), 1, Integer::sum);
            processEvent(content, content != ax25 ? " GATEWAY:" + ax25.getSource() : "");
        }
    }

    /**
     * Indicates if the same packet was received recently, either from the station or from a repeater.
     */
    private boolean isDuplicate(AX25Message message)
    {
        long timestamp = message.getTimestamp();
        mRecentPackets.values().removeIf(received -> Math.abs(timestamp - received) > DUPLICATE_INTERVAL_MS);

        StringBuilder key = new StringBuilder();
        key.append(message.getSource()).append('>').append(message.getDestination()).append(':')
            .append(message.getMessageType()).append(':');

        if(message.getInformation().length() == 0)
        {
            //Connected mode supervisory frames only have the control field
            key.append(message.getDetails());
        }

        for(int octet = 0; octet < message.getInformation().length(); octet++)
        {
            key.append((char)message.getInformation().getOctet(octet));
        }

        return mRecentPackets.putIfAbsent(key.toString(), timestamp) != null;
    }

    /**
     * Creates the event for a message
     * @param message content
     * @param suffix for the details
     */
    private void processEvent(AX25Message message, String suffix)
    {
        getIdentifierCollection().remove(IdentifierClass.USER);

        for(Identifier identifier : message.getIdentifiers())
        {
            getIdentifierCollection().update(identifier);
        }

        String details = message.getMessageType() + ": " + message.getDetails() + suffix;

        if(message instanceof ILocatedMessage located && located.hasPosition())
        {
            //An object or item is what's at the position, instead of the station that reports it.
            String name = located.getLocatedName();

            if(name != null && !name.isBlank())
            {
                mObjects.add(name);
                getIdentifierCollection().update(APRSCallsignIdentifier.createFrom(name));
                details += " BY:" + message.getSource();
            }

            broadcast(PlottableDecodeEvent.plottableBuilder(DecodeEventType.GPS, message.getTimestamp())
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.APRS)
                .details(details)
                .location(located.getGeoPosition())
                .heading(located.getCourse())
                .speed(located.getSpeedKph())
                .build());
        }
        else
        {
            broadcast(DecodeEvent.builder(getEventType(message.getMessageType()), message.getTimestamp())
                .channel(getCurrentChannel())
                .identifiers(getIdentifierCollection().copyOf())
                .protocol(Protocol.APRS)
                .details(details)
                .build());
        }
    }

    /**
     * Event type for a message without a position
     */
    private static DecodeEventType getEventType(APRSMessageType type)
    {
        return switch(type)
        {
            case TEXT_MESSAGE -> DecodeEventType.TEXT_MESSAGE;
            case ACKNOWLEDGE, REJECT -> DecodeEventType.ACKNOWLEDGE;
            case ANNOUNCEMENT, BULLETIN, GROUP_BULLETIN, NWS_BULLETIN -> DecodeEventType.ANNOUNCEMENT;
            case DIRECTED_QUERY, QUERY -> DecodeEventType.QUERY;
            case STATION_CAPABILITIES, STATUS -> DecodeEventType.STATUS;
            default -> DecodeEventType.DATA_PACKET;
        };
    }

    @Override
    public void reset()
    {
        super.reset();
        mRecentPackets.clear();
        mStationPacketCounts.clear();
        mObjects.clear();
        mRepeaters.clear();
        resetState();
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        getIdentifierCollection().remove(IdentifierClass.USER);
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == Event.REQUEST_RESET)
        {
            resetState();
        }
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("APRS");
        summary.section("Repeaters");
        summary.text(mRepeaters.isEmpty() ? ActivitySummary.NONE : String.join(", ", mRepeaters));
        summary.section("Objects and Items");
        summary.text(mObjects.isEmpty() ? ActivitySummary.NONE : String.join(", ", mObjects));
        summary.section("Stations");
        ActivitySummary.Table table = summary.table("Station", "Packets");
        mStationPacketCounts.forEach((station, count) -> table.row(station, count));
        return summary.toString();
    }
}
