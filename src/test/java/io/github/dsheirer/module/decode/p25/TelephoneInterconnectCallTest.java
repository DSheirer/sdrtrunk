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

package io.github.dsheirer.module.decode.p25;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.audio.broadcast.AudioRecording;
import io.github.dsheirer.audio.broadcast.broadcastify.BroadcastifyCallBroadcaster;
import io.github.dsheirer.audio.broadcast.broadcastify.BroadcastifyCallConfiguration;
import io.github.dsheirer.audio.broadcast.openmhz.OpenMHzBroadcaster;
import io.github.dsheirer.audio.broadcast.openmhz.OpenMHzConfiguration;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerBroadcaster;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerConfiguration;
import io.github.dsheirer.audio.broadcast.AbstractAudioBroadcaster;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.identifier.channel.P25Channel;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.identifier.telephone.APCO25TelephoneNumber;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.IFrequencyBand;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWordFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.standard.LCTelephoneInterconnectVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.TelephoneInterconnectVoiceChannelGrant;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.TelephoneInterconnectVoiceChannelGrantUpdate;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.TelephoneInterconnectVoiceChannelGrantUpdateImplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.TelephoneInterconnectVoiceChannelUser;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Telephone interconnect calls.  The voice channel grants, grant updates and channel users carry only the radio's
 * address, which is the "Source/Target Address" or "Any Address" (TIA-102.AABC-D 4.2.6, 4.2.9; TIA-102.AABF-D
 * 7.3.6; TIA-102.BBAD-A 3.4, 3.44, 3.45): the radio is a role ANY identifier, and the call's TO is the telephone side,
 * "TEL:".
 */
public class TelephoneInterconnectCallTest
{
    private static final long BASE = 851_000_000L;
    private static final long SPACING = 12_500L;
    private static final int RADIO = 0x123456;
    private static final int OTHER_RADIO = 0x654321;

    private static CorrectedBinaryMessage hex(String hex)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(hex.length() * 4);

        for(int x = 0; x < hex.length(); x++)
        {
            message.load(x * 4, 4, Character.digit(hex.charAt(x), 16));
        }

        return message;
    }

    private static CorrectedBinaryMessage octets(int... octets)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(octets.length * 8);

        for(int x = 0; x < octets.length; x++)
        {
            message.load(x * 8, 8, octets[x]);
        }

        return message;
    }

    /**
     * TSBK 0x08 TELE_INT_CH_GRANT (AABC-D 4.2.6): service options, channel 1-100, call timer, source/target address.
     */
    private static TelephoneInterconnectVoiceChannelGrant grant(int radio)
    {
        return new TelephoneInterconnectVoiceChannelGrant(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1,
            hex(String.format("08000010640064%06X0000", radio)), 0x3C0, 0L);
    }

    /**
     * TSBK 0x09 TELE_INT_CH_GRANT_UPDT (AABC-D 4.2.9): the same fields, with the Any Address.
     */
    private static TelephoneInterconnectVoiceChannelGrantUpdate update(int radio)
    {
        return new TelephoneInterconnectVoiceChannelGrantUpdate(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1,
            hex(String.format("09000010640064%06X0000", radio)), 0x3C0, 0L);
    }

    /**
     * LCO 0x06 Telephone Interconnect Voice Channel User (AABF-D 7.3.6): service options octet 2, call timer octets
     * 4-5, source/target address octets 6-8.
     */
    private static LCTelephoneInterconnectVoiceChannelUser linkControl(int radio)
    {
        return assertInstanceOf(LCTelephoneInterconnectVoiceChannelUser.class, LinkControlWordFactory.create(
            octets(0x06, 0x00, 0x00, 0x00, 0x00, 0x64, (radio >> 16) & 0xFF, (radio >> 8) & 0xFF, radio & 0xFF),
            0, false));
    }

    private static void assertInterconnect(List<Identifier> identifiers, int radio)
    {
        Identifier any = identifiers.stream().filter(i -> i.getForm() == Form.RADIO).findFirst().orElseThrow();
        assertEquals(radio, any.getValue());
        assertEquals(Role.ANY, any.getRole());
        assertTrue(identifiers.stream().noneMatch(i -> i.getForm() == Form.TALKGROUP), "no talkgroup");
        assertTrue(identifiers.contains(APCO25TelephoneNumber.createInterconnectTo()), "TEL: as TO");
        assertEquals("TEL:", APCO25TelephoneNumber.createInterconnectTo().toString());
    }

    @Test
    void phase1MessagesCarryTheRadioAsAnyAndTelephoneAsTo()
    {
        assertInterconnect(grant(RADIO).getIdentifiers(), RADIO);
        assertInterconnect(update(RADIO).getIdentifiers(), RADIO);
        assertInterconnect(linkControl(RADIO).getIdentifiers(), RADIO);
    }

    @Test
    void phase2MessagesCarryTheRadioAsAnyAndTelephoneAsTo()
    {
        //BBAD-A 3.4: MCO 0x03, service options, call timer, source/target address
        TelephoneInterconnectVoiceChannelUser user = new TelephoneInterconnectVoiceChannelUser(
            octets(0x03, 0x00, 0x00, 0x64, 0x12, 0x34, 0x56), 0);
        assertInterconnect(user.getIdentifiers(), RADIO);

        //BBAD-A 3.45: MCO 0x49, length, service options, channel 1-100, call timer, source/target address
        TelephoneInterconnectVoiceChannelGrantUpdateImplicit update = new TelephoneInterconnectVoiceChannelGrantUpdateImplicit(
            octets(0x49, 10, 0x00, 0x10, 0x64, 0x00, 0x64, 0x12, 0x34, 0x56), 0);
        assertInterconnect(update.getIdentifiers(), RADIO);
    }

    @Test
    void theRadioIsTheFromIdentifierAndTheCallIsAnInterconnect()
    {
        MutableIdentifierCollection mic = new MutableIdentifierCollection(linkControl(RADIO).getIdentifiers());
        assertEquals(APCO25RadioIdentifier.createAny(RADIO), mic.getFromIdentifier(), "radio, not TEL:");
        assertEquals(APCO25TelephoneNumber.createInterconnectTo(), mic.getToIdentifier());
        assertTrue(mic.isTelephoneInterconnect());

        MutableIdentifierCollection group = new MutableIdentifierCollection();
        group.update(APCO25Talkgroup.create(100));
        group.update(APCO25RadioIdentifier.createFrom(RADIO));
        assertFalse(group.isTelephoneInterconnect());
        assertEquals(APCO25RadioIdentifier.createFrom(RADIO), group.getFromIdentifier());

        assertNull(new MutableIdentifierCollection(List.of(APCO25TelephoneNumber.createInterconnectTo()))
            .getFromIdentifier(), "a TO telephone number is not the caller");
    }

    private static APCO25Channel fdma(int channelNumber)
    {
        P25Channel channel = new P25Channel(1, channelNumber);
        channel.setFrequencyBand(new IFrequencyBand()
        {
            @Override public boolean isValid() {return true;}
            @Override public int getIdentifier() {return 1;}
            @Override public long getChannelSpacing() {return SPACING;}
            @Override public long getBaseFrequency() {return BASE;}
            @Override public int getBandwidth() {return 12500;}
            @Override public long getTransmitOffset() {return 0;}
            @Override public long getDownlinkFrequency(int number) {return BASE + number * SPACING;}
            @Override public long getUplinkFrequency(int number) {return getDownlinkFrequency(number);}
            @Override public boolean isTDMA() {return false;}
            @Override public int getTimeslotCount() {return 1;}
        });
        return new APCO25Channel(channel);
    }

    private static P25TrafficChannelManager manager(Map<IDecodeEvent, Boolean> events)
    {
        Channel parent = new Channel("interconnect");
        parent.setDecodeConfiguration(new DecodeConfigP25Phase1());
        P25TrafficChannelManager manager = new P25TrafficChannelManager(parent);
        manager.addDecodeEventListener(event -> events.put(event, Boolean.TRUE));
        return manager;
    }

    /**
     * A grant, then 20 rounds of control channel grant update and traffic channel link control, is one call event.
     */
    @Test
    void anInterconnectCallIsOneEvent()
    {
        Map<IDecodeEvent, Boolean> events = new IdentityHashMap<>();
        P25TrafficChannelManager manager = manager(events);
        APCO25Channel channel = fdma(100);
        long time = 1_000;

        manager.processP1ControlDirectedChannelGrant(channel, new VoiceServiceOptions(0),
            new MutableIdentifierCollection(grant(RADIO).getIdentifiers()), Opcode.OSP_TELEPHONE_INTERCONNECT_VOICE_CHANNEL_GRANT,
            time, "grant");

        for(int x = 0; x < 20; x++)
        {
            time += 500;
            manager.processP1ControlAnnouncedTrafficUpdate(channel, new VoiceServiceOptions(0),
                new MutableIdentifierCollection(update(RADIO).getIdentifiers()),
                Opcode.OSP_TELEPHONE_INTERCONNECT_VOICE_CHANNEL_GRANT_UPDATE, time, "update");
            manager.processP1TrafficCurrentUser(channel.getDownlinkFrequency(), channel,
                DecodeEventType.CALL_INTERCONNECT, new VoiceServiceOptions(0),
                new MutableIdentifierCollection(linkControl(RADIO).getIdentifiers()), time + 100, null, "lc");
        }

        assertEquals(1, events.size(), "one event for the whole call");
        IDecodeEvent event = events.keySet().iterator().next();
        IdentifierCollection ic = event.getIdentifierCollection();
        assertEquals(APCO25RadioIdentifier.createAny(RADIO), ic.getFromIdentifier());
        assertEquals("TEL:", ic.getToIdentifier().toString());
    }

    /**
     * The TO is "TEL:" for every interconnect call, so the radio tells one call from the next on the same channel.
     */
    @Test
    void anotherRadiosInterconnectCallIsANewEvent()
    {
        Map<IDecodeEvent, Boolean> events = new IdentityHashMap<>();
        P25TrafficChannelManager manager = manager(events);
        APCO25Channel channel = fdma(100);

        manager.processP1ControlDirectedChannelGrant(channel, new VoiceServiceOptions(0),
            new MutableIdentifierCollection(grant(RADIO).getIdentifiers()), Opcode.OSP_TELEPHONE_INTERCONNECT_VOICE_CHANNEL_GRANT,
            1_000, "grant");
        manager.processP1ControlAnnouncedTrafficUpdate(channel, new VoiceServiceOptions(0),
            new MutableIdentifierCollection(update(OTHER_RADIO).getIdentifiers()),
            Opcode.OSP_TELEPHONE_INTERCONNECT_VOICE_CHANNEL_GRANT_UPDATE, 1_500, "update");

        assertEquals(2, events.size());
        List<IDecodeEvent> list = new ArrayList<>(events.keySet());
        assertNotSame(list.get(0), list.get(1));
        assertTrue(list.stream().anyMatch(e -> APCO25RadioIdentifier.createAny(OTHER_RADIO)
            .equals(e.getIdentifierCollection().getFromIdentifier())));
    }

    @Test
    void theInterconnectRadioIsTheSameTalkerWithAnAnyOrAFromRole()
    {
        MutableIdentifierCollection eventIdentifiers = new MutableIdentifierCollection();
        eventIdentifiers.update(APCO25TelephoneNumber.createInterconnectTo());
        eventIdentifiers.update(APCO25RadioIdentifier.createFrom(RADIO));
        P25ChannelEventTracker tracker = new P25ChannelEventTracker(P25ChannelGrantEvent.builder(
            DecodeEventType.CALL_INTERCONNECT, 1_000, new VoiceServiceOptions(0)).identifiers(eventIdentifiers).build());

        assertTrue(tracker.isSameCallCheckingToAndFrom(
            new MutableIdentifierCollection(linkControl(RADIO).getIdentifiers()), 1_500), "ANY radio = FROM radio");
        assertFalse(tracker.isDifferentTalker(APCO25RadioIdentifier.createAny(RADIO)));
        assertTrue(tracker.isDifferentTalker(APCO25RadioIdentifier.createAny(OTHER_RADIO)));
    }

    @Test
    void aChannelUserMessageReplacesThePreviousCallTarget()
    {
        MutableIdentifierCollection mic = new MutableIdentifierCollection();
        mic.update(APCO25Talkgroup.create(100));
        mic.update(APCO25RadioIdentifier.createFrom(OTHER_RADIO));

        List<Identifier> interconnect = linkControl(RADIO).getIdentifiers();
        mic.removeReplacedCallTarget(interconnect);
        mic.update(interconnect);
        assertTrue(mic.getIdentifiers(Form.TALKGROUP).isEmpty());
        assertTrue(mic.isTelephoneInterconnect());

        List<Identifier> group = List.of(APCO25Talkgroup.create(200), APCO25RadioIdentifier.createFrom(OTHER_RADIO));
        mic.removeReplacedCallTarget(group);
        mic.update(group);
        assertTrue(mic.getIdentifiers(Form.TELEPHONE_NUMBER).isEmpty(), "TEL: is gone");
        assertNull(mic.getIdentifier(io.github.dsheirer.identifier.IdentifierClass.USER, Form.RADIO, Role.ANY),
            "and so is the interconnect radio");
        assertEquals(200, mic.getToIdentifier().getValue());

        //A message without a TO, such as a talker alias, removes nothing
        mic.removeReplacedCallTarget(List.of(APCO25RadioIdentifier.createFrom(RADIO)));
        assertEquals(200, mic.getToIdentifier().getValue());

        //Nor does a TO that isn't valid, which isn't added
        mic.removeReplacedCallTarget(List.of(APCO25Talkgroup.create(0)));
        assertEquals(200, mic.getToIdentifier().getValue());
    }

    /**
     * Recording assigned to the broadcaster, as BroadcastModel does before the broadcaster receives it.
     */
    private static AudioRecording recording(AbstractAudioBroadcaster<?> broadcaster, List<Identifier> identifiers)
    {
        AudioRecording recording = new AudioRecording(null, List.of(), new MutableIdentifierCollection(identifiers),
            System.currentTimeMillis(), 1000);
        recording.addBroadcaster(broadcaster, "test");
        return recording;
    }

    private static void assertSkippedUnlessIncluded(AbstractAudioBroadcaster<?> broadcaster, Runnable include)
    {
        AudioRecording interconnect = recording(broadcaster, linkControl(RADIO).getIdentifiers());
        broadcaster.receive(interconnect);
        assertEquals(0, broadcaster.getAudioQueueSize(), "skipped by default");
        assertFalse(interconnect.hasPendingReplays(), "and released");

        AudioRecording group = recording(broadcaster, List.of(APCO25Talkgroup.create(100),
            APCO25RadioIdentifier.createFrom(RADIO)));
        broadcaster.receive(group);
        assertEquals(1, broadcaster.getAudioQueueSize(), "a talkgroup call is queued");

        include.run();
        AudioRecording included = recording(broadcaster, linkControl(RADIO).getIdentifiers());
        broadcaster.receive(included);
        assertEquals(2, broadcaster.getAudioQueueSize(), "queued once the option is on");
        assertTrue(included.hasPendingReplays());
    }

    @Test
    void uploadersSkipInterconnectCallsUnlessTheOptionIsOn()
    {
        BroadcastifyCallConfiguration broadcastify = new BroadcastifyCallConfiguration();
        assertFalse(broadcastify.isIncludeTelephoneInterconnect(), "off by default");
        assertSkippedUnlessIncluded(new BroadcastifyCallBroadcaster(broadcastify, null, null, null),
            () -> broadcastify.setIncludeTelephoneInterconnect(true));

        RdioScannerConfiguration rdio = new RdioScannerConfiguration();
        assertFalse(rdio.isIncludeTelephoneInterconnect(), "off by default");
        assertSkippedUnlessIncluded(new RdioScannerBroadcaster(rdio, null, null, null),
            () -> rdio.setIncludeTelephoneInterconnect(true));

        OpenMHzConfiguration openMHz = new OpenMHzConfiguration();
        assertFalse(openMHz.isIncludeTelephoneInterconnect(), "off by default");
        assertSkippedUnlessIncluded(new OpenMHzBroadcaster(openMHz, null, null, null),
            () -> openMHz.setIncludeTelephoneInterconnect(true));
    }

    @Test
    void theOptionIsCopied()
    {
        BroadcastifyCallConfiguration broadcastify = new BroadcastifyCallConfiguration();
        broadcastify.setIncludeTelephoneInterconnect(true);
        assertTrue(((BroadcastifyCallConfiguration)broadcastify.copyOf()).isIncludeTelephoneInterconnect());

        RdioScannerConfiguration rdio = new RdioScannerConfiguration();
        rdio.setIncludeTelephoneInterconnect(true);
        assertTrue(((RdioScannerConfiguration)rdio.copyOf()).isIncludeTelephoneInterconnect());

        OpenMHzConfiguration openMHz = new OpenMHzConfiguration();
        openMHz.setIncludeTelephoneInterconnect(true);
        assertTrue(((OpenMHzConfiguration)openMHz.copyOf()).isIncludeTelephoneInterconnect());
    }
}
