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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.Channel.ChannelType;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.edacs.channel.EDACSChannel;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.Login;
import io.github.dsheirer.module.decode.edacs.message.ea.SiteId;
import io.github.dsheirer.module.decode.edacs.message.ea.SystemInformation;
import io.github.dsheirer.module.decode.edacs.message.ea.VoiceChannelGrant;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.protocol.Protocol;
import java.util.function.Consumer;

/**
 * Decoder state for an EDACS control channel or ProVoice working (traffic) channel.
 */
public class EDACSDecoderState extends DecoderState implements IMessageListener
{
    private final EDACSTrafficChannelManager mTrafficChannelManager;
    private final Channel mChannel;
    private final ChannelType mChannelType;
    private final DecodeConfigEDACS mDecodeConfig;
    private final EDACSProVoiceEncryptionTracker mEncryptionTracker = new EDACSProVoiceEncryptionTracker();

    /**
     * True once this traffic channel has asked for the ENCRYPTED state, which the channel state does not leave for
     * the CALL state
     */
    private boolean mChannelStateEncrypted;
    private volatile boolean mStopped;
    private int mSystemId;
    private int mSiteId;
    private int mArea;
    private int mControlChannelLcn;
    private boolean mSiteIdDecoded;
    private int mMessageCount;

    /**
     * Constructs an instance
     * @param channel configuration
     * @param trafficChannelManager of the control channel, which a traffic channel shares
     */
    public EDACSDecoderState(Channel channel, EDACSTrafficChannelManager trafficChannelManager)
    {
        mTrafficChannelManager = trafficChannelManager;
        mChannel = channel;
        mChannelType = channel.isTrafficChannel() ? ChannelType.TRAFFIC : ChannelType.STANDARD;

        mDecodeConfig = channel.getDecodeConfiguration() instanceof DecodeConfigEDACS config ? config : null;
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.EDACS;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof SyncLossMessage syncLoss)
        {
            processProVoiceEnd(syncLoss.getTimestamp());
        }
        else if(message instanceof EDACSMessage edacs && edacs.isValid())
        {
            mMessageCount++;

            switch(edacs.getMessageType())
            {
                case DIGITAL_GROUP_CALL:
                case ANALOG_GROUP_CALL:
                case ALL_CALL:
                case INDIVIDUAL_CALL:
                    if(edacs instanceof VoiceChannelGrant grant)
                    {
                        processChannelGrant(grant);
                    }
                    break;
                case LOGIN:
                    if(edacs instanceof Login login)
                    {
                        processLogin(login);
                    }
                    break;
                case SYSTEM_INFORMATION:
                    if(edacs instanceof SystemInformation systemInformation)
                    {
                        processSystemInformation(systemInformation);
                    }
                    break;
                case SITE_ID:
                    if(edacs instanceof SiteId siteId)
                    {
                        processSiteId(siteId);
                    }
                    break;
                case PROVOICE_VOICE:
                    if(edacs instanceof VoiceMessage voice)
                    {
                        processProVoiceVoice(voice);
                    }
                    break;
                case PROVOICE_SIGNALLING:
                    break;
                case PROVOICE_END_OF_TRANSMISSION:
                    processProVoiceChannelDrop(edacs.getTimestamp());
                    break;
                default:
                    broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));
                    break;
            }
        }
    }

    /**
     * Voice call assignment or update on the control channel.
     */
    private void processChannelGrant(VoiceChannelGrant message)
    {
        //The control channel stays in the CONTROL state.  The CALL state is for traffic channels.
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));

        if(!message.hasVoiceChannel())
        {
            return;
        }

        int lcn = message.getLcn();
        EDACSChannel edacsChannel = new EDACSChannel(lcn, mDecodeConfig != null ? mDecodeConfig.getFrequency(lcn) : 0);

        MutableIdentifierCollection ic = new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers());
        ic.remove(IdentifierClass.USER);
        ic.update(message.getIdentifiers());

        if(mTrafficChannelManager != null)
        {
            mTrafficChannelManager.processChannelGrant(message, ic, edacsChannel);
        }
    }

    /**
     * Reports activity of this traffic channel to the traffic channel manager, which owns the call event.  A report
     * that waited for the manager while it stopped this traffic channel is not made: the manager may have given the
     * traffic channel to the next call.
     * @param report to make to the manager
     */
    private void report(Consumer<EDACSTrafficChannelManager> report)
    {
        if(mTrafficChannelManager != null)
        {
            synchronized(mTrafficChannelManager)
            {
                if(!mStopped)
                {
                    report.accept(mTrafficChannelManager);
                }
            }
        }
    }

    /**
     * The voice frames of a ProVoice transmission stopped.  Ends the call event and asks for the ACTIVE state, which
     * a channel in the CALL state changes to.  The audio module closes the audio segment by itself.  The traffic
     * channel stays up for the next transmission of the call.  Whether that one is encrypted is found from its own
     * frames.
     */
    private void processProVoiceEnd(long timestamp)
    {
        if(mChannelType != ChannelType.TRAFFIC)
        {
            return;
        }

        report(manager -> manager.processTrafficCallEnd(mChannel, timestamp));
        mEncryptionTracker.reset();
        broadcast(new DecoderStateEvent(this, Event.DECODE, State.ACTIVE));
    }

    /**
     * The site dropped the working channel.  Ends the call event and broadcasts END, which stops the traffic channel
     * straight away instead of when the control channel's updates for the call go stale.
     */
    private void processProVoiceChannelDrop(long timestamp)
    {
        if(mChannelType != ChannelType.TRAFFIC)
        {
            return;
        }

        report(manager -> manager.processTrafficChannelDrop(mChannel, timestamp));
        mEncryptionTracker.reset();
        broadcast(new DecoderStateEvent(this, Event.END, State.FADE));
    }

    /**
     * ProVoice voice frame on a traffic channel.
     */
    private void processProVoiceVoice(VoiceMessage message)
    {
        if(mChannelType != ChannelType.TRAFFIC)
        {
            return;
        }

        boolean wasEncrypted = mEncryptionTracker.isEncrypted();
        boolean encrypted = mEncryptionTracker.process(message);
        boolean foundEncrypted = encrypted && !wasEncrypted;

        report(manager ->
        {
            if(foundEncrypted)
            {
                manager.processTrafficEncrypted(mChannel);
            }

            manager.processTrafficVoice(mChannel, message.getTimestamp());
        });

        //The channel state does not change from ENCRYPTED to CALL, and a state that it refuses does not renew its
        //fade timer.  So once ENCRYPTED has been reported, voice keeps reporting it.
        mChannelStateEncrypted |= encrypted;
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION,
            mChannelStateEncrypted ? State.ENCRYPTED : State.CALL));
    }

    /**
     * A radio logged in to a talkgroup.
     */
    private void processLogin(Login message)
    {
        MutableIdentifierCollection ic = new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers());
        ic.remove(IdentifierClass.USER);
        ic.update(message.getIdentifiers());

        broadcast(DecodeEvent.builder(DecodeEventType.REGISTER, message.getTimestamp())
            .channel(getCurrentChannel())
            .details("LOGIN")
            .identifiers(ic)
            .protocol(Protocol.EDACS)
            .build());
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));
    }

    /**
     * System ID and control channel number.  The message is sent without the control channel number at times, and a
     * system ID of zero is not a system ID.
     */
    private void processSystemInformation(SystemInformation message)
    {
        if(message.getControlChannelLcn() != 0)
        {
            mControlChannelLcn = message.getControlChannelLcn();

            if(message.getSystemId() != 0)
            {
                mSystemId = message.getSystemId();
            }
        }

        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));
    }

    /**
     * Site ID and area.
     */
    private void processSiteId(SiteId message)
    {
        mSiteId = message.getSite();
        mArea = message.getArea();
        mSiteIdDecoded = true;
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));
    }

    @Override
    public void init()
    {
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("EDACS");
        summary.section("Site");
        summary.field("System ID", mSystemId != 0 ? String.format("0x%04X", mSystemId) : null);
        summary.field("Site ID", mSiteIdDecoded ? mSiteId : null);
        summary.field("Area", mSiteIdDecoded ? mArea : null);
        summary.field("Control Channel LCN", mControlChannelLcn != 0 ? mControlChannelLcn : null);
        summary.section("Messages");
        summary.field("Decoded", mMessageCount);
        return summary.toString();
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
    public void reset()
    {
        super.reset();
        resetState();
    }

    @Override
    public void stop()
    {
        mStopped = true;
        super.stop();
    }

    @Override
    public void start()
    {
        mStopped = false;
        super.start();

        if(mChannelType == ChannelType.TRAFFIC)
        {
            broadcast(new DecoderStateEvent(this, Event.START, State.CALL));
        }
    }

    @Override
    protected void resetState()
    {
        super.resetState();
        mEncryptionTracker.reset();
        mChannelStateEncrypted = false;
    }
}
