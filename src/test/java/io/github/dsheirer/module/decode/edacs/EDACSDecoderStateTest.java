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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessageFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests which control channel messages the decoder state follows to a traffic channel.
 */
class EDACSDecoderStateTest
{
    private static final int TALKGROUP = 1234;
    private static final int SOURCE = 5678;
    private final List<ChannelStartProcessingRequest> mStartRequests = new ArrayList<>();
    private EDACSDecoderState mDecoderState;

    @BeforeEach
    void setUp()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setLcnFrequencies("851175000,851225000,851425000,851475000,851937500");
        Channel channel = new Channel("EDACS", Channel.ChannelType.STANDARD);
        channel.setDecodeConfiguration(config);

        EDACSTrafficChannelManager manager = new EDACSTrafficChannelManager(4);
        manager.createTrafficChannels(channel, config);
        EventBus eventBus = new EventBus();
        eventBus.register(this);
        manager.setInterModuleEventBus(eventBus);
        mStartRequests.clear();
        mDecoderState = new EDACSDecoderState(channel, manager);
    }

    @Subscribe
    public void start(ChannelStartProcessingRequest request)
    {
        mStartRequests.add(request);
    }

    private void receive(int word1, int word2)
    {
        mDecoderState.receive(EDACSMessageFactory.create(EDACSTestFrames.control(word1, word2), false,
            System.currentTimeMillis()));
    }

    @Test
    void followsADigitalGroupCall()
    {
        receive((0x03 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        assertEquals(1, mStartRequests.size());
        assertEquals(851937500L, mStartRequests.getFirst().getChannelDescriptor().getDownlinkFrequency());
    }

    @Test
    void followsAnAnalogGroupCallAnAllCallAndAnIndividualCall()
    {
        receive((0x06 << 23) | (1 << 17) | TALKGROUP, SOURCE);
        receive((0x16 << 23) | (2 << 17), SOURCE);
        receive((0x10 << 23) | 4321, (3 << 20) | SOURCE);
        assertEquals(3, mStartRequests.size());
    }

    @Test
    void doesNotFollowATdmaOrDataGroupCall()
    {
        receive((0x01 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        receive((0x02 << 23) | (5 << 17) | TALKGROUP, SOURCE);
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void doesNotFollowACallWithoutAChannel()
    {
        //LCN 29 is the call queued status and LCN 0 is not a channel
        receive((0x03 << 23) | (29 << 17) | TALKGROUP, SOURCE);
        receive((0x03 << 23) | TALKGROUP, SOURCE);

        //A system test call is an individual call with no target and no source
        receive(0x10 << 23, 3 << 20);
        assertTrue(mStartRequests.isEmpty());
    }

    @Test
    void summaryReportsTheSiteFromSystemInformationAndSiteId()
    {
        //System ID 0x1A2B with control channel LCN 11, then site 1 in area 9
        receive(0xFC00000 | 0x1A2B, 11);
        receive(0xFD60121, 0);
        String summary = mDecoderState.getActivitySummary();
        assertTrue(summary.contains("0x1A2B"), summary);
        assertTrue(summary.matches("(?s).*Control Channel LCN\\W+11\\b.*"), summary);
        assertTrue(summary.matches("(?s).*Site ID\\W+1\\b.*"), summary);
        assertTrue(summary.matches("(?s).*Area\\W+9\\b.*"), summary);
    }
}
