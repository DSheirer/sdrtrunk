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

package io.github.dsheirer.module.decode.tetra;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.tetra.coding.TetraScrambler;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Following a call onto another carrier: the control channel's D-SETUP carries a channel allocation to timeslot 3 of
 * another carrier, the traffic channel manager starts a traffic channel for the carrier, and the traffic channel's
 * decoder states identify the call from the usage marker and update the call event of the control channel.
 */
public class TetraTrafficChannelManagerTest
{
    private static final int SCRAMBLING = TetraScrambler.extendedColourCode(302, 168, 26);
    private static final int GSSI = 1234;
    private static final int ISSI = 5678;
    private static final int USAGE_MARKER = 10;
    private static final int MAIN_CARRIER = 466;
    private static final int TRAFFIC_CARRIER = 470;
    //Frequency band 4 (400 MHz) and offset 3 (+12.5 kHz) of the cell
    private static final long TRAFFIC_FREQUENCY = 400_000_000L + TRAFFIC_CARRIER * 25_000L + 12_500;
    private static final int COMMON_CONTROL = 0x0249;
    //Access assignment header 1: downlink usage defined by field 1
    private static final int TRAFFIC = (1 << 12) | (USAGE_MARKER << 6);

    private static String sysinfo()
    {
        return new TetraBits().add(2, 2).add(0, 2).add(MAIN_CARRIER, 12).add(4, 4).add(3, 2).pad(124);
    }

    private static String sync(int frame)
    {
        return new TetraBits().add(2, 4).add(26, 6).add(0, 2).add(frame, 5).add(1, 6).add(0, 8)
            .add(302, 10).add(168, 14).add(0, 5).toString();
    }

    /**
     * Control channel: a group call D-SETUP on timeslot 2 with a channel allocation of timeslot 3 on the traffic carrier
     */
    private static TetraModulator controlChannel()
    {
        TetraBits setup = new TetraBits().add(2, 4).add(2, 3).add(7, 5).add(99, 14).add(3, 4).add(0, 2).add(0x04, 8)
            .add(1, 2).add(0, 1).add(0, 4).add(1, 1).add(0, 2).add(1, 1).add(1, 2).add(ISSI, 24).add(0, 1);
        //Replace allocation, timeslot 3, downlink and uplink, carrier, no extended carrier numbering, monitoring pattern 1
        TetraBits allocation = new TetraBits().add(0, 2).add(0b0010, 4).add(3, 2).add(0, 1).add(0, 1)
            .add(TRAFFIC_CARRIER, 12).add(0, 1).add(1, 2);
        //MAC-RESOURCE addressed by SSI and usage marker with a channel allocation
        int length = 16 + 30 + 3 + allocation.toString().length() + setup.toString().length();
        int octets = (length + 7) / 8;
        boolean fill = octets * 8 != length;
        TetraBits resource = new TetraBits().add(0, 2).add(fill ? 1 : 0, 1).add(0, 4).add(octets, 6).add(6, 3)
            .add(GSSI, 24).add(USAGE_MARKER, 6).add(0, 2).add(1, 1).add(allocation.toString()).add(setup.toString());

        if(fill)
        {
            resource.add("1").add("0".repeat(octets * 8 - length - 1));
        }

        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= 8; frame++)
        {
            modulator.synchronizationBurst(sync(frame), sysinfo(), COMMON_CONTROL, SCRAMBLING);

            if(frame <= 2)
            {
                modulator.normalBurst(resource.pad(268), COMMON_CONTROL, SCRAMBLING);
            }
            else
            {
                modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            }

            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
        }

        return modulator;
    }

    /**
     * Traffic carrier: traffic on timeslot 3 for frames 3 to 6, identified by the usage marker
     */
    private static TetraModulator trafficChannel()
    {
        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= 8; frame++)
        {
            modulator.synchronizationBurst(sync(frame), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);

            if(frame >= 3 && frame <= 6)
            {
                modulator.normalBurst("1".repeat(268), TRAFFIC, SCRAMBLING);
            }
            else
            {
                modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
            }

            modulator.normalBurst(sysinfo(), sysinfo(), COMMON_CONTROL, SCRAMBLING);
        }

        return modulator;
    }

    /**
     * Runs the signal through a TETRA decoder and the four decoder states of the channel
     */
    private static List<TetraDecoderState> run(TetraModulator modulator, Channel channel,
                                               TetraTrafficChannelManager manager, Set<IDecodeEvent> stateEvents,
                                               List<State> timeslot3States, TetraChannel carrier)
    {
        List<TetraDecoderState> decoderStates = new ArrayList<>();

        for(int timeslot = 1; timeslot <= 4; timeslot++)
        {
            TetraDecoderState state = new TetraDecoderState(channel, timeslot, manager.getNetworkState(), manager);
            state.setCurrentChannel(carrier);
            state.addDecodeEventListener(stateEvents::add);
            final int ts = timeslot;
            state.setDecoderStateListener(event ->
            {
                if(ts == 3 && event.getTimeslot() == 3)
                {
                    timeslot3States.add(event.getState());
                }
            });
            state.init();
            decoderStates.add(state);
        }

        TetraDecoder decoder = new TetraDecoder((DecodeConfigTetra)channel.getDecodeConfiguration());
        decoder.setSampleRate(50_000);
        decoder.setMessageListener(message -> decoderStates.forEach(state -> state.receive(message)));
        decoder.start();
        modulator.modulate(100, 100, 9).forEach(decoder::receive);
        return decoderStates;
    }

    public static class StartRequestCollector
    {
        private final List<ChannelStartProcessingRequest> mRequests = new ArrayList<>();

        @Subscribe
        public void receive(ChannelStartProcessingRequest request)
        {
            mRequests.add(request);
        }
    }

    @Test
    void callIsFollowedOntoTrafficCarrier()
    {
        Channel control = new Channel("Control", Channel.ChannelType.STANDARD);
        control.setDecodeConfiguration(new DecodeConfigTetra());
        TetraTrafficChannelManager manager = new TetraTrafficChannelManager(control);
        EventBus eventBus = new EventBus();
        StartRequestCollector collector = new StartRequestCollector();
        eventBus.register(collector);
        manager.setInterModuleEventBus(eventBus);
        Set<IDecodeEvent> managerEvents = new LinkedHashSet<>();
        manager.addDecodeEventListener(managerEvents::add);

        Set<IDecodeEvent> controlEvents = new LinkedHashSet<>();
        run(controlChannel(), control, manager, controlEvents, new ArrayList<>(), null);

        assertEquals(1, collector.mRequests.size(), "traffic channel start requests");
        ChannelStartProcessingRequest request = collector.mRequests.getFirst();
        assertTrue(request.getChannel().isTrafficChannel());
        TetraChannel carrier = (TetraChannel)request.getChannelDescriptor();
        assertEquals(TRAFFIC_CARRIER, carrier.carrier());
        assertEquals(TRAFFIC_FREQUENCY, carrier.getDownlinkFrequency());
        assertEquals(3, request.getIdentifierCollection().getTimeslot());
        //The traffic channel manager reports the call instead of the control channel
        assertFalse(controlEvents.stream().anyMatch(event -> event.getEventType() == DecodeEventType.CALL_GROUP),
            controlEvents.toString());
        assertEquals(1, managerEvents.size(), "call event from the channel allocation");

        Set<IDecodeEvent> trafficEvents = new LinkedHashSet<>();
        List<State> states = new ArrayList<>();
        run(trafficChannel(), request.getChannel(), manager, trafficEvents, states, carrier);

        assertFalse(trafficEvents.stream().anyMatch(event -> event.getEventType() == DecodeEventType.CALL_GROUP),
            trafficEvents.toString());
        assertEquals(1, managerEvents.size(), "the traffic updates the call event: " + managerEvents);
        DecodeEvent call = (DecodeEvent)managerEvents.iterator().next();
        assertEquals(DecodeEventType.CALL_GROUP, call.getEventType());
        assertEquals(3, call.getTimeslot());
        assertEquals(carrier, call.getChannelDescriptor());
        List<Identifier> identifiers = call.getIdentifierCollection().getIdentifiers();
        assertTrue(identifiers.stream().anyMatch(id -> id instanceof TetraTalkgroupIdentifier tg &&
            tg.getValue() == GSSI && tg.getMcc() == 302), identifiers.toString());
        assertTrue(identifiers.stream().anyMatch(id -> id instanceof TetraRadioIdentifier radio &&
            radio.getValue() == ISSI && radio.getRole() == Role.FROM), identifiers.toString());
        assertTrue(call.getDuration() > 100, "duration " + call.getDuration());
        //The traffic channel opens the audio squelch for the timeslot and never claims to be a control channel
        assertTrue(states.contains(State.CALL), states.toString());
        assertFalse(states.contains(State.CONTROL), states.toString());
    }

    @Test
    void ignoredEncryptedCallDoesNotStartTrafficChannel()
    {
        Channel control = new Channel("Control", Channel.ChannelType.STANDARD);
        DecodeConfigTetra config = new DecodeConfigTetra();
        config.setIgnoreEncryptedCalls(true);
        control.setDecodeConfiguration(config);
        TetraTrafficChannelManager manager = new TetraTrafficChannelManager(control);
        EventBus eventBus = new EventBus();
        StartRequestCollector collector = new StartRequestCollector();
        eventBus.register(collector);
        manager.setInterModuleEventBus(eventBus);
        TetraCall call = new TetraCall(0);
        call.setDestination(GSSI);
        call.setEncrypted(true);
        Set<IDecodeEvent> events = new LinkedHashSet<>();
        manager.addDecodeEventListener(events::add);

        manager.processChannelGrant(new TetraChannel(TRAFFIC_CARRIER, TRAFFIC_FREQUENCY), 3, call, List.of(), "CALL", 0);

        assertTrue(collector.mRequests.isEmpty());
        assertEquals(1, events.size());
        DecodeEvent event = (DecodeEvent)events.iterator().next();
        assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, event.getEventType());
        assertTrue(event.getDetails().startsWith("IGNORED ENCRYPTED"), event.getDetails());
    }
}
