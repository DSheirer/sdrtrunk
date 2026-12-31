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

package io.github.dsheirer.module.decode.p25.phase2;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBand;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.motorola.MotorolaTDMADataChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for following the channels in the Motorola TDMA data channel announcement on a Phase 2 control channel.
 */
public class P25P2DecoderStateTDMADataChannelTest
{
    private static final int TIMESLOT = 1;
    private static final long CHANNEL_8_62 = 800_775_000L;
    private static final long CHANNEL_3_96 = 301_200_000L;
    //Channels 8-62 and 3-96, with 3-96 repeated
    private static final String ANNOUNCEMENT = "008B900FFF803EFF3060FF3060FF306000";
    private static final String NO_CHANNELS = "008B900FFFFFFFFFFFFFFFFFFFFFFFFF00";

    private final List<ChannelStartProcessingRequest> mRequests = new ArrayList<>();

    @Subscribe
    public void start(ChannelStartProcessingRequest request)
    {
        mRequests.add(request);
    }

    /**
     * Frequency band with a base frequency of 100 MHz times the identifier
     */
    private static IFrequencyBand band(int identifier)
    {
        return new IFrequencyBand()
        {
            @Override public boolean isValid() {return true;}
            @Override public int getIdentifier() {return identifier;}
            @Override public long getChannelSpacing() {return 12_500;}
            @Override public long getBaseFrequency() {return identifier * 100_000_000L;}
            @Override public int getBandwidth() {return 12_500;}
            @Override public long getTransmitOffset() {return 0;}
            @Override public long getDownlinkFrequency(int number) {return getBaseFrequency() + number * 12_500L;}
            @Override public long getUplinkFrequency(int number) {return getDownlinkFrequency(number);}
            @Override public boolean isTDMA() {return false;}
            @Override public int getTimeslotCount() {return 1;}
        };
    }

    /**
     * Receives the announcement twice and returns the frequencies of the traffic channels that were started.
     */
    private List<Long> started(Channel.ChannelType type, boolean ignoreDataCalls, long controlFrequency, String hex)
    {
        DecodeConfigP25Phase2 config = new DecodeConfigP25Phase2();
        config.setTrafficChannelPoolSize(3);
        config.setIgnoreDataCalls(ignoreDataCalls);
        Channel channel = new Channel("Test", type);
        channel.setDecodeConfiguration(config);
        P25TrafficChannelManager manager = new P25TrafficChannelManager(channel);
        EventBus eventBus = new EventBus();
        eventBus.register(this);
        manager.setInterModuleEventBus(eventBus);
        manager.setCurrentControlFrequency(controlFrequency, channel);
        P25P2DecoderState state = new P25P2DecoderState(channel, TIMESLOT, manager, new PatchGroupManager());

        for(int x = 0; x < 2; x++)
        {
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.loadHex(hex));
            MotorolaTDMADataChannel announcement = new MotorolaTDMADataChannel(message, 8);
            announcement.getActiveChannels().forEach(active ->
                active.setFrequencyBand(band(active.getValue().getDownlinkBandIdentifier())));
            state.receive(new MacMessage(TIMESLOT, DataUnitID.UNSCRAMBLED_LCCH, message, 1000L + x, announcement));
        }

        return mRequests.stream().map(request -> request.getChannelDescriptor().getDownlinkFrequency()).toList();
    }

    @Test
    void controlChannelFollowsEachChannelOnce()
    {
        assertEquals(List.of(CHANNEL_8_62, CHANNEL_3_96),
            started(Channel.ChannelType.STANDARD, false, 1L, ANNOUNCEMENT));

        for(ChannelStartProcessingRequest request : mRequests)
        {
            assertTrue(request.getChannel().isTrafficChannel());
            assertInstanceOf(DecodeConfigP25Phase2.class, request.getChannel().getDecodeConfiguration());
        }
    }

    @Test
    void ignoreDataCalls()
    {
        assertTrue(started(Channel.ChannelType.STANDARD, true, 1L, ANNOUNCEMENT).isEmpty());
    }

    @Test
    void trafficChannelDoesNotFollow()
    {
        assertTrue(started(Channel.ChannelType.TRAFFIC, false, 1L, ANNOUNCEMENT).isEmpty());
    }

    @Test
    void currentControlFrequencyIsNotFollowed()
    {
        assertEquals(List.of(CHANNEL_3_96),
            started(Channel.ChannelType.STANDARD, false, CHANNEL_8_62, ANNOUNCEMENT));
    }

    @Test
    void unusedChannelsAreNotFollowed()
    {
        assertTrue(started(Channel.ChannelType.STANDARD, false, 1L, NO_CHANNELS).isEmpty());
    }
}
