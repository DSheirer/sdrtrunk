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

package io.github.dsheirer.module.decode.p25.hvd;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.identifier.patch.PatchGroupPreLoadDataContent;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.p25.P25DecodeEvent;
import io.github.dsheirer.module.decode.p25.P25PacketEventFactory;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Shows the data channel state while messages are decoded, and handles events the same way as the other P25 traffic
 * channels. Each radio's use of the channel is a data call, that the traffic channel manager tracks from start to end and
 * shows with the control channel's events. The user data messages are events of this channel.
 *
 * Voice grants for other channels are ignored, like they are on the other traffic channels. Only the control channel
 * follows them.
 */
public class HvdDecoderState extends DecoderState
{
    /** A radio's link is released 2 seconds after its last message. This is for a release that wasn't received. */
    private static final long LINK_TIMEOUT_MS = 3000;
    private final P25TrafficChannelManager mTrafficChannelManager;
    private final PatchGroupManager mPatchGroupManager = new PatchGroupManager();
    private final Map<Integer,Link> mLinks = new LinkedHashMap<>();
    private int mFrames;
    private int mMessages;
    private int mFailed;
    private int mPackets;
    private HvdPayload mIdle;

    /**
     * Constructs an instance
     * @param trafficChannelManager of the control channel, for a traffic channel, or of this channel
     */
    public HvdDecoderState(P25TrafficChannelManager trafficChannelManager)
    {
        mTrafficChannelManager = trafficChannelManager;
    }

    /**
     * Stores the control channel's patch groups when this channel is starting
     * @param content with an identifier collection that can have patch groups
     */
    @Subscribe
    public void process(PatchGroupPreLoadDataContent content)
    {
        for(Identifier identifier: content.getData().getIdentifiers(Role.TO))
        {
            if(identifier instanceof PatchGroupIdentifier patchGroup)
            {
                mPatchGroupManager.addPatchGroup(patchGroup, content.getTimestamp());
            }
        }
    }

    /** Counts frames. A sync alone doesn't keep a traffic channel running, only decoded messages do. */
    public void syncDetected()
    {
        mFrames++;
    }

    private void broadcastData()
    {
        broadcast(new DecoderStateEvent(this, DecoderStateEvent.Event.DECODE, State.DATA));
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof HvdMessage hvd)
        {
            mMessages++;

            if(hvd.getPayload() == null)
            {
                mFailed++;
            }
            else
            {
                if(hvd.getPayload().getRfssStatus() != null)
                {
                    mIdle = hvd.getPayload();
                }

                if(hvd.getPayload().getNAC() != null)
                {
                    getIdentifierCollection().update(hvd.getPayload().getNAC());
                }

                processLinks(hvd.getPayload(), hvd.getTimestamp());
                broadcastData();
            }
        }
        else if(message instanceof HvdPacketMessage packet && packet.isValid())
        {
            mPackets++;
            process(packet);
        }
    }

    /** Tracks the radios that are using the channel */
    private void processLinks(HvdPayload payload, long timestamp)
    {
        endLinks(link -> timestamp - link.mLast > LINK_TIMEOUT_MS);

        if(payload.getRadio() == null)
        {
            return;
        }

        int radio = payload.getRadio().getValue();

        if(payload.getType() == HvdPayload.Type.RELEASE)
        {
            Link link = mLinks.get(radio);

            if(link != null)
            {
                link.mLast = timestamp;
                endLinks(link::equals);
            }
        }
        else
        {
            Link link = mLinks.computeIfAbsent(radio, key -> new Link(payload.getRadio()));
            link.mLast = timestamp;
            link.mPaged |= payload.isPage();

            if(payload.getMessageNumber() != 0)
            {
                link.mMessageNumbers.add(payload.getMessageNumber());
            }

            getIdentifierCollection().update(link.mRadio);
            mTrafficChannelManager.processHVDTrafficDataCall(link.mRadio, getCurrentChannel(),
                getIdentifiers(List.of(link.mRadio), timestamp), link.getDetails(), timestamp);
        }
    }

    /** Ends the data call for each of the links that match */
    private void endLinks(Predicate<Link> filter)
    {
        boolean ended = mLinks.values().removeIf(link -> {
            if(filter.test(link))
            {
                mTrafficChannelManager.processHVDTrafficDataCallEnd(link.mRadio, link.mLast);
                return true;
            }

            return false;
        });

        if(ended && mLinks.isEmpty())
        {
            getIdentifierCollection().remove(IdentifierClass.USER);
        }
    }

    private void process(HvdPacketMessage message)
    {
        MutableIdentifierCollection identifiers = getIdentifiers(message.getIdentifiers(), message.getTimestamp());

        if(message.getSNDCPMessage() == null)
        {
            P25PacketEventFactory.create(message.getPacket(), message.getTimestamp(), getCurrentChannel(), identifiers)
                .forEach(this::broadcast);
            return;
        }

        DecodeEventType type = switch(message.getSNDCPMessage().getPDUType())
        {
            case OUTBOUND_SNDCP_ACTIVATE_TDS_CONTEXT_ACCEPT, OUTBOUND_SNDCP_ACTIVATE_TDS_CONTEXT_REJECT,
                OUTBOUND_SNDCP_DEACTIVATE_TDS_CONTEXT_ACCEPT -> DecodeEventType.RESPONSE;
            default -> DecodeEventType.REQUEST;
        };

        mTrafficChannelManager.getTalkerAliasManager().enrichMutable(identifiers);
        broadcast(P25DecodeEvent.builder(type, message.getTimestamp())
            .channel(getCurrentChannel())
            .identifiers(identifiers)
            .details("SNDCP " + message.getSNDCPMessage())
            .build());
    }

    /** Channel identifiers with the message's identifiers, where a patched talkgroup is replaced by its patch group */
    private MutableIdentifierCollection getIdentifiers(List<Identifier> identifiers, long timestamp)
    {
        MutableIdentifierCollection collection =
            new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers());
        collection.remove(IdentifierClass.USER);
        collection.update(mPatchGroupManager.update(identifiers, timestamp));
        return collection;
    }

    /** A radio's use of the channel */
    private static class Link
    {
        private final RadioIdentifier mRadio;
        private final Set<Integer> mMessageNumbers = new LinkedHashSet<>();
        private long mLast;
        private boolean mPaged;

        private Link(RadioIdentifier radio)
        {
            mRadio = radio;
        }

        private String getDetails()
        {
            return "HVD DATA CHANNEL" + (mPaged ? " PAGED" : "") + (mMessageNumbers.isEmpty() ? "" :
                " MESSAGES:" + mMessageNumbers.stream().map(String::valueOf).collect(Collectors.joining(",")));
        }
    }

    @Override
    public void stop()
    {
        endLinks(link -> true);
        super.stop();
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.P25_HVD;
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
        if(event.getEvent() == DecoderStateEvent.Event.REQUEST_RESET)
        {
            endLinks(link -> true);
            resetState();
        }
    }

    @Override
    public String getActivitySummary()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("P25 HVD\nFrame syncs ").append(mFrames);
        sb.append("\nBlock messages ").append(mMessages);
        sb.append("\nUncorrectable messages ").append(mFailed);
        sb.append("\nPackets ").append(mPackets);

        if(mIdle != null)
        {
            sb.append("\nNAC ").append(mIdle.getNAC());
            sb.append("\nSystem ").append(mIdle.getRfssStatus().getSystem());
            sb.append("\nRFSS ").append(mIdle.getRfssStatus().getRFSS());
            sb.append("\nSite ").append(mIdle.getRfssStatus().getSite());
            sb.append("\nControl channel ").append(mIdle.getRfssStatus().getChannel());
        }

        return sb.toString();
    }
}
