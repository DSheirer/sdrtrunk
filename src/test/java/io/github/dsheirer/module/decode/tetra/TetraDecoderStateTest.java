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

import io.github.dsheirer.channel.state.State;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Call tracking across the timeslot decoder states: call set-up on timeslot 1 assigns a usage marker and the traffic
 * on timeslot 3 is attributed to that call
 */
public class TetraDecoderStateTest
{
    private static final int SCRAMBLING = TetraScrambler.extendedColourCode(302, 168, 26);
    private static final int GSSI = 1234;
    private static final int ISSI = 5678;
    private static final int USAGE_MARKER = 10;
    private static final int COMMON_CONTROL = 0x0249;
    //Access assignment header 1: downlink usage defined by field 1
    private static final int TRAFFIC = (1 << 12) | (USAGE_MARKER << 6);

    /**
     * Runs a group call set-up on timeslot 2 followed by traffic on timeslot 3 through the decoder states
     * @param basicServiceInformation of the D-SETUP
     * @param events to receive the decode events
     * @param states to receive the timeslot 3 decoder state events
     */
    private static void runCall(int basicServiceInformation, Set<IDecodeEvent> events, List<State> states)
    {
        String sysinfo = new TetraBits().add(2, 2).add(0, 2).add(466, 12).add(4, 4).add(3, 2).pad(124);
        TetraBits setup = new TetraBits().add(2, 4).add(2, 3).add(7, 5).add(99, 14).add(3, 4).add(0, 2).add(basicServiceInformation, 8)
            .add(1, 2).add(0, 1).add(0, 4).add(1, 1).add(0, 2).add(1, 1).add(1, 2).add(ISSI, 24).add(0, 1);
        //MAC-RESOURCE addressed by SSI and usage marker
        int length = 16 + 30 + 3 + setup.toString().length();
        int octets = (length + 7) / 8;
        boolean fill = octets * 8 != length;
        TetraBits resource = new TetraBits().add(0, 2).add(fill ? 1 : 0, 1).add(0, 4).add(octets, 6).add(6, 3)
            .add(GSSI, 24).add(USAGE_MARKER, 6).add(0, 3).add(setup.toString());

        if(fill)
        {
            resource.add("1").add("0".repeat(octets * 8 - length - 1));
        }

        TetraModulator modulator = new TetraModulator();

        for(int frame = 1; frame <= 8; frame++)
        {
            String sync = new TetraBits().add(2, 4).add(26, 6).add(0, 2).add(frame, 5).add(1, 6).add(0, 8)
                .add(302, 10).add(168, 14).add(0, 5).toString();
            modulator.synchronizationBurst(sync, sysinfo, COMMON_CONTROL, SCRAMBLING);

            if(frame <= 2)
            {
                modulator.normalBurst(resource.pad(268), COMMON_CONTROL, SCRAMBLING);
            }
            else
            {
                modulator.normalBurst(sysinfo, sysinfo, COMMON_CONTROL, SCRAMBLING);
            }

            //Timeslot 3 carries the traffic for frames 3 to 6
            if(frame >= 3 && frame <= 6)
            {
                modulator.normalBurst("1".repeat(268), TRAFFIC, SCRAMBLING);
            }
            else
            {
                modulator.normalBurst(sysinfo, sysinfo, COMMON_CONTROL, SCRAMBLING);
            }

            modulator.normalBurst(sysinfo, sysinfo, COMMON_CONTROL, SCRAMBLING);
        }

        TetraNetworkState networkState = new TetraNetworkState();
        List<TetraDecoderState> decoderStates = new ArrayList<>();

        for(int timeslot = 1; timeslot <= 4; timeslot++)
        {
            TetraDecoderState state = new TetraDecoderState(timeslot, networkState);
            state.addDecodeEventListener(events::add);

            if(timeslot == 3)
            {
                state.setDecoderStateListener(event -> states.add(event.getState()));
            }

            decoderStates.add(state);
        }

        TetraDecoder decoder = new TetraDecoder(new DecodeConfigTetra());
        decoder.setSampleRate(50_000);
        decoder.setMessageListener(message -> decoderStates.forEach(state -> state.receive(message)));
        decoder.start();
        modulator.modulate(100, 100, 9).forEach(decoder::receive);
    }

    @Test
    void callIsTrackedFromSetupToTraffic()
    {
        Set<IDecodeEvent> events = new LinkedHashSet<>();
        List<State> states = new ArrayList<>();
        //Speech TCH/S, clear, point to multipoint
        runCall(0x04, events, states);

        List<DecodeEvent> calls = events.stream().map(DecodeEvent.class::cast)
            .filter(event -> event.getEventType() == DecodeEventType.CALL_GROUP).toList();
        assertEquals(1, calls.stream().filter(event -> event.getTimeslot() == 2).count(), "call set-up event");
        List<DecodeEvent> traffic = calls.stream().filter(event -> event.getTimeslot() == 3).toList();
        assertEquals(1, traffic.size(), "traffic call event");
        List<Identifier> identifiers = traffic.getFirst().getIdentifierCollection().getIdentifiers();
        assertTrue(identifiers.stream().anyMatch(id -> id instanceof TetraTalkgroupIdentifier tg &&
            tg.getValue() == GSSI && tg.getMcc() == 302), identifiers.toString());
        assertTrue(identifiers.stream().anyMatch(id -> id instanceof TetraRadioIdentifier radio &&
            radio.getValue() == ISSI && radio.getRole() == Role.FROM), identifiers.toString());
        //Three frames of traffic after the confirming frame
        assertTrue(traffic.getFirst().getDuration() > 100, "duration " + traffic.getFirst().getDuration());
        //The CALL state opens the audio squelch for the timeslot
        assertTrue(states.contains(State.CALL), states.toString());
    }

    @Test
    void dataCallDoesNotOpenAudioSquelch()
    {
        Set<IDecodeEvent> events = new LinkedHashSet<>();
        List<State> states = new ArrayList<>();
        //Circuit mode data TCH/7.2, clear, point to multipoint
        runCall(0x24, events, states);

        assertTrue(events.stream().map(DecodeEvent.class::cast).anyMatch(event -> event.getTimeslot() == 3 &&
            event.getEventType() == DecodeEventType.DATA_CALL), "traffic data call event");
        assertTrue(states.contains(State.DATA), states.toString());
        assertTrue(!states.contains(State.CALL), states.toString());
    }
}
