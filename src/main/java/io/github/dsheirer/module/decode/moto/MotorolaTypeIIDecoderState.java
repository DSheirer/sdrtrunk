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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.moto.channel.MotorolaTypeIIChannel;
import io.github.dsheirer.module.decode.moto.message.AlternateControlChannel;
import io.github.dsheirer.module.decode.moto.message.AutomaticMultipleSiteSelect;
import io.github.dsheirer.module.decode.moto.message.ChannelGrant;
import io.github.dsheirer.module.decode.moto.message.ControlChannel;
import io.github.dsheirer.module.decode.moto.message.GroupUpdate;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessage;
import io.github.dsheirer.module.decode.moto.message.StatusUpdate;
import io.github.dsheirer.module.decode.moto.message.SystemId;
import io.github.dsheirer.module.decode.moto.message.SystemInformation;

/**
 * Decoder state for a Motorola Type II control channel.  Sends the voice channel grants to the traffic channel
 * manager and tracks the system and site for the activity summary.
 */
public class MotorolaTypeIIDecoderState extends DecoderState
{
    private final MotorolaTypeIITrafficChannelManager mTrafficChannelManager;
    private final Bandplan mBandplan;
    private int mSystem;
    private final int mConfiguredSite;
    private int mSite;
    private int mSiteCandidate;
    private int mOtherSiteGrantCount;
    private double mConnectTone;
    private int mMessageCount;

    /**
     * Constructs an instance
     * @param config with the band plan of the system
     * @param trafficChannelManager to follow the voice channel grants
     */
    public MotorolaTypeIIDecoderState(DecodeConfigMotorolaTypeII config,
                                      MotorolaTypeIITrafficChannelManager trafficChannelManager)
    {
        mBandplan = new Bandplan(config);
        mConfiguredSite = config.getSite();
        mTrafficChannelManager = trafficChannelManager;
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.MOTOROLA_TYPE_II;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof MotorolaTypeIIMessage moto && moto.isValid())
        {
            mMessageCount++;

            switch(moto.getMessageType())
            {
                case ANALOG_GROUP_GRANT:
                case ANALOG_PRIVATE_CALL:
                case DIGITAL_GROUP_GRANT:
                case DIGITAL_PRIVATE_CALL:
                    if(moto instanceof ChannelGrant channelGrant)
                    {
                        if(isOtherSite())
                        {
                            mOtherSiteGrantCount++;
                        }
                        else
                        {
                            processChannelGrant(channelGrant);
                        }
                    }
                    break;
                case GROUP_UPDATE:
                    if(moto instanceof GroupUpdate groupUpdate && !isOtherSite())
                    {
                        mTrafficChannelManager.processGroupUpdate(groupUpdate,
                            new MotorolaTypeIIChannel(groupUpdate.getChannelNumber(), mBandplan));
                    }
                    break;
                case SYSTEM_ID:
                    if(moto instanceof SystemId systemId)
                    {
                        mSystem = systemId.getSystem();
                    }
                    break;
                case CONTROL_CHANNEL:
                    if(moto instanceof ControlChannel controlChannel)
                    {
                        mSystem = controlChannel.getSystem();
                    }
                    break;
                case ALTERNATE_CONTROL_CHANNEL:
                    if(moto instanceof AlternateControlChannel alternateControlChannel)
                    {
                        mSystem = alternateControlChannel.getSystem();
                    }
                    break;
                case SYSTEM_INFORMATION:
                    if(moto instanceof SystemInformation systemInformation)
                    {
                        mSystem = systemInformation.getSystem();

                        if(!systemInformation.isAdjacentSite())
                        {
                            siteAnnounced(systemInformation.getSite());
                        }
                    }
                    break;
                case AMSS:
                    if(moto instanceof AutomaticMultipleSiteSelect amss)
                    {
                        siteAnnounced(amss.getSite());
                    }
                    break;
                case NETWORK_STATUS:
                case SYSTEM_STATUS:
                    if(moto instanceof StatusUpdate statusUpdate && statusUpdate.hasConnectTone())
                    {
                        mConnectTone = statusUpdate.getConnectTone();
                    }
                    break;
                default:
                    //Telephone interconnect calls are not followed
                    break;
            }

            //The control channel stays in the control state.  The call state is for the traffic channels.
            broadcast(new DecoderStateEvent(this, Event.CONTINUATION, State.CONTROL));
        }
    }

    /**
     * Site that the control channel announces, or 0 when it has not announced one yet.
     */
    int getSite()
    {
        return mSite;
    }

    /**
     * Indicates that a site is set for this channel and the control channel announces another one, so the calls on
     * it are not followed.
     */
    boolean isOtherSite()
    {
        return mConfiguredSite != DecodeConfigMotorolaTypeII.SITE_ANY && mSite != 0 && mSite != mConfiguredSite;
    }

    /**
     * Processes a site announcement.  The first one is used as it is.  After that, a different site has to be
     * announced twice in a row before it replaces the current one, so that a single misread word can't switch the
     * calls off or on.
     * @param site announced by the control channel
     */
    private void siteAnnounced(int site)
    {
        if(site == mSite)
        {
            mSiteCandidate = 0;
        }
        else if(mSite == 0 || site == mSiteCandidate)
        {
            mSite = site;
            mSiteCandidate = 0;
        }
        else
        {
            mSiteCandidate = site;
        }
    }

    /**
     * Processes a voice channel grant.
     * @param channelGrant for a group call or a private call
     */
    private void processChannelGrant(ChannelGrant channelGrant)
    {
        MutableIdentifierCollection identifiers = new MutableIdentifierCollection(getIdentifierCollection().getIdentifiers());
        identifiers.remove(IdentifierClass.USER);
        identifiers.update(channelGrant.getIdentifiers());
        mTrafficChannelManager.processChannelGrant(channelGrant, identifiers,
            new MotorolaTypeIIChannel(channelGrant.getChannelNumber(), mBandplan));
    }

    @Override
    public void init()
    {
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("Motorola Type II");
        summary.section("Site");
        summary.field("System ID", mSystem != 0 ? String.format("%04X", mSystem) : null);
        summary.field("Site", mSite != 0 ? mSite : null);

        if(mConfiguredSite != DecodeConfigMotorolaTypeII.SITE_ANY)
        {
            summary.field("Site Set For This Channel", mConfiguredSite);

            if(isOtherSite())
            {
                summary.field("Calls Not Followed (Other Site)", mOtherSiteGrantCount);
            }
        }
        summary.field("Connect Tone", mConnectTone != 0 ? mConnectTone + " Hz" : null);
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
}
