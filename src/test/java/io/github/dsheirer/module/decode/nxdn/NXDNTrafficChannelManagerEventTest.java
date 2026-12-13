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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.encryption.EncryptionKeyIdentifier;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.nxdn.channel.NXDNChannel;
import io.github.dsheirer.module.decode.nxdn.channel.NXDNChannelDFA;
import io.github.dsheirer.module.decode.nxdn.channel.NXDNChannelLookup;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNEncryptionKey;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNRadioIdentifier;
import io.github.dsheirer.module.decode.nxdn.identifier.NXDNTalkgroupIdentifier;
import io.github.dsheirer.module.decode.nxdn.layer3.type.Bandwidth;
import io.github.dsheirer.module.decode.nxdn.layer3.type.CallTimer;
import io.github.dsheirer.module.decode.nxdn.layer3.type.CallType;
import io.github.dsheirer.module.decode.nxdn.layer3.type.VoiceCallOption;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Call events from an NXDN control channel's call assignments (#2475): a call on a channel the channel map gives no
 * frequency for still makes an event, and a call the controller moves to another channel a moment after assigning it
 * stays one event.
 */
class NXDNTrafficChannelManagerEventTest
{
    private static final EncryptionKeyIdentifier CLEAR = EncryptionKeyIdentifier.create(Protocol.NXDN,
        NXDNEncryptionKey.create(0, 0));

    private static class Site
    {
        private final NXDNTrafficChannelManager mManager;
        private final Set<IDecodeEvent> mEvents = new LinkedHashSet<>();
        private final List<Long> mRequests = new ArrayList<>();

        Site()
        {
            Channel parent = new Channel("NXDN events");
            DecodeConfigNXDN config = new DecodeConfigNXDN();
            config.setTrafficChannelPoolSize(4);
            parent.setDecodeConfiguration(config);
            mManager = new NXDNTrafficChannelManager(parent);
            mManager.addDecodeEventListener(mEvents::add);
            EventBus eventBus = new EventBus();
            eventBus.register(this);
            mManager.setInterModuleEventBus(eventBus);
        }

        @Subscribe
        public void start(ChannelStartProcessingRequest request)
        {
            mRequests.add(request.getChannelDescriptor().getDownlinkFrequency());
        }

        /**
         * A control channel voice call assignment
         */
        void assign(NXDNChannel channel, int from, int talkgroup, long timestamp)
        {
            mManager.processVoiceCall(List.of(NXDNRadioIdentifier.createFrom(from),
                    NXDNTalkgroupIdentifier.createTo(talkgroup), CLEAR), channel, CallType.GROUP_BROADCAST, CLEAR,
                timestamp, new VoiceCallOption(0), CallTimer.UNSPECIFIED, true);
        }

        List<IDecodeEvent> events()
        {
            return new ArrayList<>(mEvents);
        }
    }

    /**
     * A channel the channel map gives a frequency for.
     */
    private static NXDNChannel channel(int number, long frequency)
    {
        NXDNChannelLookup channel = new NXDNChannelLookup(number);
        channel.receive(null, Map.of(number, new ChannelFrequency(number, frequency, 0)));
        return channel;
    }

    @Test
    void a_call_on_a_channel_the_channel_map_lacks_makes_one_event_per_call()
    {
        Site site = new Site();
        NXDNChannel unmapped40 = new NXDNChannelLookup(40);
        NXDNChannel unmapped41 = new NXDNChannelLookup(41);
        site.assign(unmapped40, 100, 91, 1_000);
        site.assign(unmapped40, 100, 91, 1_500);
        site.assign(unmapped41, 200, 92, 1_600);
        site.assign(unmapped40, 100, 91, 2_000);

        List<IDecodeEvent> events = site.events();
        assertEquals(2, events.size());
        assertSame(unmapped40, events.get(0).getChannelDescriptor());
        assertEquals(1_000, events.get(0).getDuration());
        assertSame(unmapped41, events.get(1).getChannelDescriptor());
        assertEquals(0, site.mRequests.size(), "no frequency to follow");
    }

    @Test
    void a_new_talker_on_an_unmapped_channel_is_a_new_event()
    {
        Site site = new Site();
        NXDNChannel unmapped = new NXDNChannelLookup(40);
        site.assign(unmapped, 100, 91, 1_000);
        site.assign(unmapped, 101, 91, 1_500);

        assertEquals(2, site.events().size());
    }

    @Test
    void a_call_the_controller_moves_to_another_channel_stays_one_event()
    {
        //Recorded (Mobiletech): two assignments on one channel, then 480 ms later the same call on another channel.
        Site site = new Site();
        NXDNChannel first = channel(10, 153_582_500L);
        NXDNChannel second = channel(11, 151_925_000L);
        site.assign(first, 2283, 278, 281_413);
        site.assign(first, 2283, 278, 281_453);
        site.assign(second, 2283, 278, 281_933);
        site.assign(second, 2283, 278, 282_053);

        List<IDecodeEvent> events = site.events();
        assertEquals(1, events.size());
        assertSame(second, events.get(0).getChannelDescriptor());
        assertEquals(281_413, events.get(0).getTimeStart());
        assertEquals(282_053, events.get(0).getTimeEnd());
        assertEquals(List.of(153_582_500L, 151_925_000L), site.mRequests, "follows the call to its new channel");
    }

    @Test
    void a_call_the_controller_moves_twice_stays_one_event()
    {
        //Recorded (Mobiletech): assigned to .925, then .865, then 153.5825.
        Site site = new Site();
        NXDNChannel a = channel(10, 151_925_000L);
        NXDNChannel b = channel(11, 151_865_000L);
        NXDNChannel c = channel(12, 153_582_500L);
        site.assign(c, 1015, 35, 406_304);
        site.assign(c, 1015, 35, 406_664);
        site.assign(a, 1015, 35, 416_584);
        site.assign(b, 1015, 35, 416_944);
        site.assign(b, 1015, 35, 416_984);
        site.assign(c, 1015, 35, 417_464);

        List<IDecodeEvent> events = site.events();
        assertEquals(2, events.size(), "the call 10 seconds before, and this one");
        assertSame(c, events.get(1).getChannelDescriptor());
        assertEquals(416_584, events.get(1).getTimeStart());
    }

    @Test
    void a_call_moved_onto_a_channel_with_another_call_stays_one_event()
    {
        Site site = new Site();
        NXDNChannel first = channel(10, 151_865_000L);
        NXDNChannel second = channel(11, 153_582_500L);
        site.assign(second, 500, 40, 1_000);
        site.assign(first, 1015, 35, 1_100);
        site.assign(first, 1015, 35, 1_140);
        site.assign(second, 500, 40, 1_300);
        site.assign(second, 1015, 35, 1_600);

        List<IDecodeEvent> events = site.events();
        assertEquals(2, events.size());
        assertEquals(1_100, events.get(1).getTimeStart());
        assertSame(second, events.get(1).getChannelDescriptor());
    }

    @Test
    void a_talker_keying_up_again_on_another_channel_is_a_new_event()
    {
        //A transmission that went on for a while, then the talker keys up again and gets another channel.
        Site site = new Site();
        NXDNChannel first = channel(10, 153_582_500L);
        NXDNChannel second = channel(11, 151_925_000L);
        site.assign(first, 4237, 278, 320_320);
        site.assign(first, 4237, 278, 321_500);
        site.assign(first, 4237, 278, 322_680);
        site.assign(second, 4237, 278, 323_200);

        assertEquals(2, site.events().size());
    }

    @Test
    void a_different_talker_on_another_channel_is_a_new_event()
    {
        Site site = new Site();
        site.assign(channel(10, 153_582_500L), 2283, 278, 1_000);
        site.assign(channel(11, 151_925_000L), 2284, 278, 1_400);

        assertEquals(2, site.events().size());
    }

    @Test
    void a_late_assignment_after_the_window_is_a_new_event()
    {
        Site site = new Site();
        site.assign(channel(10, 153_582_500L), 2283, 278, 1_000);
        site.assign(channel(11, 151_925_000L), 2283, 278,
            1_000 + NXDNTrafficChannelManager.MOVED_CALL_WINDOW_MS + 1);

        assertEquals(2, site.events().size());
    }

    @Test
    void a_channel_without_a_frequency_is_tracked_by_its_channel_number()
    {
        assertEquals(452_012_500L, NXDNTrafficChannelManager.getTrackerKey(channel(12, 452_012_500L)));
        assertEquals(-41L, NXDNTrafficChannelManager.getTrackerKey(new NXDNChannelLookup(40)));
        assertEquals(-6L, NXDNTrafficChannelManager.getTrackerKey(new NXDNChannelDFA(5, 6, Bandwidth.BW_12_5)));
        assertEquals(0L, NXDNTrafficChannelManager.getTrackerKey(null));
    }
}
