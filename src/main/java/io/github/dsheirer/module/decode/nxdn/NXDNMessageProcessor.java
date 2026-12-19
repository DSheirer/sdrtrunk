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
package io.github.dsheirer.module.decode.nxdn;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelInformation;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHAssembler;
import io.github.dsheirer.module.decode.nxdn.layer2.SACCHFragment;
import io.github.dsheirer.module.decode.nxdn.layer3.broadcast.IChannelInformationReceiver;
import io.github.dsheirer.module.decode.nxdn.layer3.broadcast.Idle;
import io.github.dsheirer.module.decode.nxdn.layer3.broadcast.SiteInformation;
import io.github.dsheirer.module.decode.nxdn.layer3.call.Disconnect;
import io.github.dsheirer.module.decode.nxdn.layer3.call.IPacketHeader;
import io.github.dsheirer.module.decode.nxdn.layer3.call.ShortDataInitializationVector;
import io.github.dsheirer.module.decode.nxdn.layer3.call.UserData;
import io.github.dsheirer.module.decode.nxdn.layer3.data.PacketSequenceAssembler;
import io.github.dsheirer.module.decode.nxdn.layer3.proprietary.TalkerAlias;
import io.github.dsheirer.module.decode.nxdn.layer3.proprietary.TalkerAliasAssembler;
import io.github.dsheirer.module.decode.nxdn.layer3.type.ChannelAccessInformation;
import io.github.dsheirer.sample.Listener;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * NXDN Message Processor.
 *
 * Performs post-message creation processing and enrichment before the message is sent downstream.
 */
public class NXDNMessageProcessor implements Listener<IMessage>
{
    private final static Logger LOGGER = LoggerFactory.getLogger(NXDNMessageProcessor.class);
    /**
     * Half of a 384-bit (192 symbol) frame.  A sync loss of more than this is a lost frame.  A late sync detection (a
     * timing slip) is a few symbols.
     */
    private static final int HALF_FRAME_BITS = 192;
    private ChannelAccessInformation mChannelAccessInformation;
    private final Map<Integer, ChannelFrequency> mChannelFrequencyMap = new HashMap<>();
    private final PacketSequenceAssembler mPacketSequenceAssembler = new PacketSequenceAssembler();
    private final SACCHAssembler mSACCHAssembler = new SACCHAssembler();
    private final TalkerAliasAssembler mTalkerAliasAssembler;

    /**
     * Sets channel preload information.  This is used to preload a traffic channel with system channel information
     * from the control channel when a traffic channel is allocated, on startup.
     * @param data to preload
     */
    public void preload(NXDNChannelInfoPreloadData data)
    {
        ChannelInformation channelInformation = data.getData();
        if(mChannelAccessInformation == null)
        {
            mChannelAccessInformation = channelInformation.getChannelAccessInformation();
        }

        for(ChannelFrequency channelFrequency: channelInformation.getChannelFrequencies())
        {
            if(!mChannelFrequencyMap.containsKey(channelFrequency.getChannel()))
            {
                mChannelFrequencyMap.put(channelFrequency.getChannel(), channelFrequency);
            }
        }
    }

    /**
     * Downstream message listener
     */
    private Listener<IMessage> mMessageListener;

    /**
     * Constructs an instance
     * @param configNXDN that optionally contains a channel map for channel mode systems
     */
    public NXDNMessageProcessor(DecodeConfigNXDN configNXDN)
    {
        for(ChannelFrequency channelFrequency: configNXDN.getChannelMap())
        {
            mChannelFrequencyMap.put(channelFrequency.getChannel(), channelFrequency);
        }

        mTalkerAliasAssembler = new TalkerAliasAssembler(configNXDN.getEncoding());
    }

    /**
     * Processes the message for enrichment or reassembly of fragments and sends the enriched message and any additional
     * messages that were created during the enrichment to the registered message listener.
     * @param message to process
     */
    @Override
    public void receive(IMessage message)
    {
        List<NXDNMessage> additionalMessagesToDispatch = null;

        //A failed SACCH fragment or a sync loss that lost a frame breaks the SACCH superframe sequence.  Discard the
        //fragments held so far.  A late sync detection (timing slip of a few symbols) loses no frame.
        if(message instanceof SACCHFragment fragment && !fragment.isValid())
        {
            mSACCHAssembler.process(fragment);
        }
        else if(message instanceof SyncLossMessage syncLoss && syncLoss.getBitsProcessed() > HALF_FRAME_BITS)
        {
            mSACCHAssembler.reset();
        }

        if(message != null && message.isValid())
        {
            //Capture channel access information from Site Information message
            if(message instanceof SiteInformation siteInformation)
            {
                mChannelAccessInformation = siteInformation.getChannelAccessInformation();
            }

            //Enrich messages that carry channel information with the channel access info.
            if(mChannelAccessInformation != null && message instanceof IChannelInformationReceiver receiver)
            {
                receiver.receive(mChannelAccessInformation, mChannelFrequencyMap);
            }

            //SACCH fragments are either standalone 4/4, or a sequence of 4 in a superframe. Reassemble them.
            if(message instanceof SACCHFragment fragment)
            {
                dispatch(message);
                message = null;
                //Publish the completed SACCH message to this method so that it can be processed correctly and dispatch
                //the original fragment and nullify the message to ensure correct sequencing where fragment 4 is
                //dispatched first, and then the assembled SACCH message.
                receive(mSACCHAssembler.process(fragment));
            }

            if(message instanceof TalkerAlias fragment)
            {
                dispatch(message);
                //Assign the completed alias to the message to dispatch below, to ensure proper message output sequence
                message = mTalkerAliasAssembler.process(fragment);
            }
            else if(message instanceof Idle || message instanceof Disconnect)
            {
                //Clear any captured talker alias fragments at the end of the call or idle mode
                mTalkerAliasAssembler.reset();
            }
            else if(message instanceof IPacketHeader header)
            {
                mPacketSequenceAssembler.process(header);
            }
            else if(message instanceof UserData userDataBlock)
            {
                additionalMessagesToDispatch = mPacketSequenceAssembler.process(userDataBlock);
            }
            else if(message instanceof ShortDataInitializationVector iv)
            {
                mPacketSequenceAssembler.process(iv);
            }
        }

        dispatch(message);

        if(additionalMessagesToDispatch != null)
        {
            for(NXDNMessage additional: additionalMessagesToDispatch)
            {
                dispatch(additional);
            }
        }
    }

    /**
     * Post-process the message for frequency band details.
     * @param message to post process and dispatch
     */
    private void dispatch(IMessage message)
    {
        if(message != null && mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }

    /**
     * Prepares for disposal of this instance.
     */
    public void dispose()
    {
        mMessageListener = null;
    }

    /**
     * Sets the message listener to receive the output from this processor.
     * @param listener to receive output messages
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    /**
     * Clears a registered message listener.
     */
    public void removeMessageListener()
    {
        mMessageListener = null;
    }
}
