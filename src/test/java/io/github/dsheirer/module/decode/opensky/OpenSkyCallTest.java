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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.channel.state.StateMachine;
import io.github.dsheirer.channel.state.StateMonitoringSquelchController;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.map.PlottableEntityModel;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.opensky.identifier.OpenSkyRadioIdentifier;
import io.github.dsheirer.module.decode.opensky.message.NeighborListBroadcast;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.stream.IntStream;
import jmbe.frame.CorrectedAMBEFrame;
import jmbe.frame.ICorrectedFrame;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Call headers, voice packets, link frames and call events, with packets from the DART recordings. */
class OpenSkyCallTest
{
    private static final String HEADER = "e588b0224523054dd940e6c7275b63883da949f2837f33198ffffffffffffffffff" +
        "75e1a716b6f72729710d69176bb";
    private static final String OTHER_HEADER = "e588b02801273d0dd82636c727536ac83da949f2837f33198ffffffffffffffffff" +
        "c5f3d16f9ed41b518976e267dc1";
    private static final String VOICE = "7a433d7acabeba63fb1199fba206626045882dc90aefcc68e8646fa6b093e83d55fe522a8414d99f3ed92f38169930";
    private static final String OTHER_VOICE = "168d302a16d2b046af22320b37536e189da949f2837f33198f110b970cee742459cbbf" +
        "1b0c767f7f78f93d7652c7f6";
    /** Completes the neighbor broadcast that starts in the control packet */
    private static final String CONTROL_END = "a28c311a7ad2b046add630a995f1ccba3f0beb5021dd91bb2db3a935ae4cd686fb6" +
        "fe59aa677fb947173866b73bfaf";
    //Three packets from calls with each vocoder
    private static final String OLDER_FRAMES = "c504365811a0 e954ba97a790 398e7b1c4180 3993a995c280 3865492dd1b0 386cb9b7a480 384c5b6951c0 b8b9494382e0 " +
        "d90aa3151810 e4d5a6c6aaa0 3849893f9c80 384ba9675310 384e88fb5aa0 b51ae2849c50 39086beb2510 d475a1379e00 " +
        "384845bfdb00 384c99353cb0";
    private static final String AMBE_PLUS_2_FRAMES = "d31926c781a1 d718ac75be32 9b1cadfb65b9 aedb85807226 5e9b32f9e979 e293a455089d 4ad348443bc2 ded715507a87 " +
        "f6db44c08d27 8ad8bdc13ca6 dee04f630784 ef638f149829 c362cfc427aa db62ce8631ab eea336c3883d 917d6de7009e " +
        "952c41a71aba 9f3bec51a81d";
    private static final String CONTROL = "aca7f0fa033a8de2ab9b82897b68ee249d981f812dc82a49ce1d0aa6a0ee74245b3" +
        "c7e9a67cdcaddf9dc92a78fdaf7";

    private static OpenSkyPacketCode.Result packet(String hex)
    {
        return OpenSkyPacketCode.correct(HexFormat.of().parseHex(hex));
    }

    @Test
    void callHeader()
    {
        OpenSkyCallHeader header = OpenSkyCallHeader.parse(packet(HEADER));
        assertEquals(new OpenSkyCallHeader(2101, "2142000376", "SPR-0376"), header);
        assertEquals("CALL TO:2101 FROM:214-200-0376 SPR-0376", header.toString());
        assertEquals(new OpenSkyCallHeader(2101, "2142000061", "LRV113B"),
            OpenSkyCallHeader.parse(packet(OTHER_HEADER)));
        assertNull(OpenSkyCallHeader.parse(packet(VOICE)));
        assertNull(OpenSkyCallHeader.parse(packet(CONTROL)));
        assertNull(OpenSkyCallHeader.parse(null));
        assertNull(OpenSkyCallHeader.parse(new OpenSkyPacketCode.Result(new byte[47], -1)));
    }

    @Test
    void radioIdentifier()
    {
        OpenSkyRadioIdentifier radio = OpenSkyRadioIdentifier.createFrom("9990010042");
        assertEquals(999, radio.getRegion());
        assertEquals(1, radio.getAgency());
        assertEquals(42, radio.getUnit());
        assertEquals("999-001-0042", radio.toString());
        assertEquals(radio, OpenSkyRadioIdentifier.createFrom("9990010042"));
        assertNotEquals(radio, OpenSkyRadioIdentifier.createFrom("2140010042"));

        //Aliases match the agency and unit
        AliasList aliases = new AliasList("OpenSky");
        Alias alias = new Alias("Unit 42");
        alias.addAliasID(new Radio(Protocol.OPENSKY, 10042));
        aliases.addAlias(alias);
        assertEquals(List.of(alias), aliases.getAliases(radio));
    }

    @Test
    void voicePacket()
    {
        OpenSkyVoicePacket voice = OpenSkyVoicePacket.parse(packet(VOICE));
        assertEquals(6, voice.getCallNumber());
        //Expected frames were calculated separately, from the documented layout
        String[] expected = "46a064b40f3a 1ea047f543aa 06a049c6c32b 82e05592b99a 76e04b525b90 cee041a7612c".split(" ");

        for(int x = 0; x < OpenSkyVoicePacket.FRAMES; x++)
        {
            assertEquals(expected[x], HexFormat.of().formatHex(voice.getFrame(x)));
        }

        OpenSkyVoicePacket silence = OpenSkyVoicePacket.parse(packet(OTHER_VOICE));
        assertEquals(11, silence.getCallNumber());

        for(int x = 0; x < OpenSkyVoicePacket.FRAMES; x++)
        {
            assertEquals("000000000000", HexFormat.of().formatHex(silence.getFrame(x)));
        }

        assertNull(OpenSkyVoicePacket.parse(packet(HEADER)));
        assertNull(OpenSkyVoicePacket.parse(packet(CONTROL)));
        assertNull(OpenSkyVoicePacket.parse(null));
    }

    @Test
    void linkFrames()
    {
        assertLink("AE137F", 5513, OpenSkyLinkFrame.Type.SABME, true, -1, -1, "");
        assertLink("1ACD53", 870, OpenSkyLinkFrame.Type.DISC, true, -1, -1, "");
        assertLink("0082C573", 8418, OpenSkyLinkFrame.Type.UA, true, -1, -1, "");
        assertLink("E0FB0105", 7293, OpenSkyLinkFrame.Type.RR, true, -1, 2, "");
        assertLink("02968D02014100000000", 9670, OpenSkyLinkFrame.Type.I, true, 1, 0, "4100000000");
        assertLink("03030F02A401", 0, OpenSkyLinkFrame.Type.UI, false, -1, -1, "0F02A401");
        HexFormat hex = HexFormat.of();
        assertNull(OpenSkyLinkFrame.parse(new byte[0]));
        assertNull(OpenSkyLinkFrame.parse(hex.parseHex("AE12")), "Address doesn't end");
        assertNull(OpenSkyLinkFrame.parse(hex.parseHex("AE13")), "No control field");
        assertNull(OpenSkyLinkFrame.parse(hex.parseHex("AE1301")), "No sequence number");
        assertNull(OpenSkyLinkFrame.parse(hex.parseHex("AE137F00")), "Information in a SABME frame");
        assertNull(OpenSkyLinkFrame.parse(hex.parseHex("AE1323")), "Unknown control field");
        OpenSkyLinkFrame broadcast = OpenSkyLinkFrame.parse(hex.parseHex("01032A204A1F02DA0700F20300"));
        assertEquals(OpenSkyLinkFrame.BROADCAST, broadcast.getTei());
        assertInstanceOf(NeighborListBroadcast.class, broadcast.getMessage());
        assertEquals("SITE 8010 NEIGHBORS [2010, 1010]", broadcast.toString());
    }

    private static void assertLink(String data, int tei, OpenSkyLinkFrame.Type type, boolean pollFinal, int send,
                                   int receive, String information)
    {
        OpenSkyLinkFrame frame = OpenSkyLinkFrame.parse(HexFormat.of().parseHex(data));
        assertNotNull(frame, data);
        assertEquals(tei, frame.getTei());
        assertEquals(type, frame.getType());
        assertEquals(pollFinal, frame.isPollFinal());
        assertEquals(send, frame.getSendSequence());
        assertEquals(receive, frame.getReceiveSequence());
        assertEquals(information, HexFormat.of().withUpperCase().formatHex(frame.getInformation()));
        assertEquals(information.isEmpty(), frame.getMessage() == null);
    }

    @Test
    void shortLinkFrameBetweenFlags()
    {
        OpenSkyControlFramer framer = new OpenSkyControlFramer();
        List<OpenSkyLinkFrame> frames = new ArrayList<>();
        //A zero is stuffed after five ones: the control octet 7F is 11111 0 11 0, least significant bit first
        for(char bit : ("01111110" + "01110101" + "11001000" + "111110110" + "01111110").toCharArray())
        {
            framer.receiveBit(bit - '0', frames);
        }

        assertEquals(1, frames.size());
        assertEquals("LINK TEI:5513 SABME P/F", frames.get(0).toString());
    }

    @Test
    void callEvents()
    {
        Calls calls = new Calls();
        //The header starts the call and the voice continues it, in one timeslot of four
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        IDecodeEvent event = calls.mEvents.get(0);
        assertEquals(DecodeEventType.CALL_GROUP, event.getEventType());
        assertEquals(Protocol.OPENSKY, event.getProtocol());
        assertEquals("CALL NUMBER:6 UNIT:SPR-0376", event.getDetails());
        IdentifierCollection identifiers = event.getIdentifierCollection();
        assertEquals(2101, identifiers.getToIdentifier().getValue());
        OpenSkyRadioIdentifier radio = assertInstanceOf(OpenSkyRadioIdentifier.class, identifiers.getFromIdentifier());
        assertEquals(2000376, radio.getValue());
        assertEquals("214-200-0376", radio.toString());
        assertFalse(identifiers.isTelephoneInterconnect());
        //A simultaneous call in another timeslot, without a header
        calls.feed(null, OTHER_VOICE, null, VOICE, null, OTHER_VOICE);
        assertEquals(2, calls.mEvents.size());
        assertEquals(DecodeEventType.CALL, calls.mEvents.get(1).getEventType());
        assertEquals("CALL NUMBER:11", calls.mEvents.get(1).getDetails());
        assertTrue(calls.mEvents.get(1).getTimeslot() != event.getTimeslot());
        //A header from another unit replaces the call
        calls.feed(null, OTHER_HEADER);
        assertEquals(3, calls.mEvents.size());
        assertEquals("NO VOICE UNIT:LRV113B", calls.mEvents.get(2).getDetails());
        assertTrue(calls.mStates.stream().anyMatch(s -> s.getActivitySummary().contains("214-200-0061 LRV113B")));
    }

    @Test
    void singleVoicePacketIsNotACall()
    {
        Calls calls = new Calls();
        calls.feed(null, VOICE, null, null, null, null, null, null, null);
        assertTrue(calls.mEvents.isEmpty());
        //Nor does a different call number in the middle of a call end the call
        calls.feed(VOICE, null, null, null, VOICE, null, null, null, OTHER_VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        assertEquals("CALL NUMBER:6", calls.mEvents.get(0).getDetails());
    }

    @Test
    void callsEndAfterTimeoutAndSyncLoss()
    {
        Calls calls = new Calls();
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(1, calls.mEvents.size());
        calls.feed(new String[27]);
        calls.feed(HEADER);
        assertEquals(2, calls.mEvents.size());
        calls.receive(new SyncLossMessage(calls.mTimestamp, 100, Protocol.OPENSKY));
        calls.feed(null, null, null, HEADER);
        assertEquals(3, calls.mEvents.size());
    }

    @Test
    void ambeFrame()
    {
        long frame = Long.parseLong("46a064b40f3a", 16);
        //The 42-bit group, then the 6-bit group, and the bit that isn't sent
        String bits = Long.toBinaryString(1L << 48 | frame).substring(1);
        bits = bits.substring(6) + bits.substring(0, 6) + "0";
        CorrectedAMBEFrame corrected = CorrectedAMBEFrame.correct(OpenSkyAmbeFrame.convert(frame));
        assertEquals(0, corrected.getErrorCountTotal());
        assertEquals(Integer.parseInt(bits.substring(0, 12), 2), corrected.getC0().getInt(0, 11));
        assertEquals(Integer.parseInt(bits.substring(12, 24), 2), corrected.getC1().getInt(0, 11));
        assertEquals(Integer.parseInt(bits.substring(24, 35), 2), corrected.getC2().getInt(0, 10));
        assertEquals(Integer.parseInt(bits.substring(35), 2), corrected.getC3().getInt(0, 13));
        assertFalse(OpenSkyAmbeFrame.isSilence(frame));
        assertTrue(OpenSkyAmbeFrame.isSilence(0));
        assertTrue(OpenSkyAmbeFrame.isSilence(Long.parseLong("03e0157c0000", 16)), "Fill after the speech");
    }

    @Test
    void vocoder()
    {
        assertEquals(OpenSkyVocoderDetector.Vocoder.OLDER, vocoder(OLDER_FRAMES));
        assertEquals(OpenSkyVocoderDetector.Vocoder.AMBE_PLUS_2, vocoder(AMBE_PLUS_2_FRAMES));
        OpenSkyVocoderDetector detector = new OpenSkyVocoderDetector();

        for(int x = 0; x < 100; x++)
        {
            detector.add(x < 50 ? 0 : 1);
        }

        assertEquals(OpenSkyVocoderDetector.Vocoder.UNKNOWN, detector.getVocoder(), "Silence and repeated frames");
    }

    private static OpenSkyVocoderDetector.Vocoder vocoder(String frames)
    {
        OpenSkyVocoderDetector detector = new OpenSkyVocoderDetector();
        String[] split = frames.split(" ");

        for(int x = 0; x < split.length; x++)
        {
            assertEquals(x < 16 ? OpenSkyVocoderDetector.Vocoder.UNKNOWN : detector.getLikely(), detector.getVocoder());
            detector.add(Long.parseLong(split[x], 16));
        }

        return detector.getVocoder();
    }

    @Test
    void siteLocation()
    {
        PlottableEntityModel map = new PlottableEntityModel(new AliasModel());
        Calls calls = new Calls();
        calls.mStates.forEach(state -> state.addDecodeEventListener(event -> {
            if(event instanceof PlottableDecodeEvent plottable)
            {
                map.receive(plottable);
            }
        }));
        //The call's unit isn't the source of the location
        calls.feed(HEADER, CONTROL, CONTROL_END);
        List<PlottableDecodeEvent> events = calls.locations();
        assertEquals(1, events.size(), "One timeslot sends the location");
        assertEquals(DecodeEventType.GPS, events.get(0).getEventType());
        assertEquals(1, map.getAll().size());
        assertEquals("OpenSky Site 2010", map.getAll().get(0).getIdentifier().toString());
        assertEquals(32.7799, map.getAll().get(0).getLatestPosition().getLatitude(), 1E-6);
        assertEquals(-96.8023, map.getAll().get(0).getLatestPosition().getLongitude(), 1E-6);
        calls.feed(CONTROL, CONTROL_END);
        assertEquals(1, calls.locations().size(), "Unchanged location");
        calls.mTimestamp += OpenSkyDecoderState.LOCATION_INTERVAL;
        calls.feed(CONTROL, CONTROL_END);
        assertEquals(2, calls.locations().size());
        assertEquals(1, map.getAll().size());
    }

    @Test
    void audio()
    {
        //The third voice packet determines the vocoder
        AudioCalls calls = new AudioCalls();
        calls.feed(HEADER, null, null, null, VOICE, null, null, null, VOICE);
        assertEquals(0, calls.mAudio.mFrames);
        calls.feed(null, null, VOICE);
        assertEquals(18, calls.mAudio.mFrames);
        calls.feed(null, null, VOICE);
        assertEquals(24, calls.mAudio.mFrames);
        assertEquals(1, calls.mSegments.size());
        assertFalse(calls.mSegments.get(0).isComplete());
        assertEquals(2101, calls.mSegments.get(0).getIdentifierCollection().getToIdentifier().getValue());
        assertEquals(2000376, calls.mSegments.get(0).getIdentifierCollection().getFromIdentifier().getValue());
        //The call times out
        calls.feed(new String[27]);
        assertTrue(calls.mSegments.get(0).isComplete());
        assertEquals(2101, calls.mSegments.get(0).getIdentifierCollection().getToIdentifier().getValue());
        //A call without a header includes the packet that came before it was confirmed, and it's too short to be certain
        calls.feed(null, null, VOICE, null, null, null, VOICE);
        assertEquals(24, calls.mAudio.mFrames);
        calls.feed(new String[27]);
        assertEquals(36, calls.mAudio.mFrames);
        assertEquals(2, calls.mSegments.size());
        assertTrue(calls.mSegments.get(1).isComplete());
        assertNull(calls.mSegments.get(1).getIdentifierCollection().getToIdentifier());
    }

    /** Adds an audio module for the timeslot of the first packet, without a JMBE library */
    private static class AudioCalls extends Calls
    {
        private final List<AudioSegment> mSegments = new ArrayList<>();
        private TestAudioModule mAudio;

        @Override
        protected void receive(IMessage message)
        {
            if(mAudio == null && message instanceof OpenSkyMessage slot && slot.getCallHeader() != null)
            {
                mAudio = new TestAudioModule(slot.getTimeslot());
                mAudio.setAudioSegmentListener(mSegments::add);
                OpenSkyDecoderState state = mStates.get(slot.getTimeslot() - 1);
                StateMachine machine = new StateMachine(slot.getTimeslot(), State.MULTI_CHANNEL_ACTIVE_STATES);
                machine.setFadeTimeoutBufferMilliseconds(100000);
                StateMonitoringSquelchController squelch = new StateMonitoringSquelchController(slot.getTimeslot());
                squelch.setSquelchStateListener(mAudio.getSquelchStateListener());
                machine.addListener(squelch);
                state.setDecoderStateListener(event -> machine.setState(event.getState()));
                state.setIdentifierUpdateListener(mAudio.getIdentifierUpdateListener());
            }

            super.receive(message);

            if(mAudio != null)
            {
                mAudio.receive(message);
            }
        }
    }

    private static class TestAudioModule extends OpenSkyAudioModule
    {
        private int mFrames;

        private TestAudioModule(int timeslot)
        {
            super(new Settings(), new AliasList("OpenSky"), timeslot);
        }

        @Override
        protected boolean hasAudioCodec()
        {
            return true;
        }

        @Override
        protected float[] getAudio(byte[] frame, ICorrectedFrame correctedFrame)
        {
            assertEquals(9, frame.length);
            mFrames++;
            return new float[160];
        }
    }

    /** Feeds packets, one for each slot, through the slot assembler to the decoder state. */
    private static class Calls
    {
        protected final List<OpenSkyDecoderState> mStates = IntStream.rangeClosed(1, 4).mapToObj(OpenSkyDecoderState::new)
            .toList();
        private final List<IDecodeEvent> mEvents = new ArrayList<>();
        private final OpenSkySlotAssembler mAssembler = new OpenSkySlotAssembler(this::receive);
        private int[] mSlot = slot(0);
        private int mCount;
        private long mTimestamp = 1000;

        private Calls()
        {
            for(OpenSkyDecoderState state : mStates)
            {
                state.addDecodeEventListener(event -> {
                    if(mEvents.stream().noneMatch(e -> e == event))
                    {
                        mEvents.add(event);
                    }
                });
                state.start();
            }
        }

        private List<PlottableDecodeEvent> locations()
        {
            return mEvents.stream().filter(PlottableDecodeEvent.class::isInstance).map(PlottableDecodeEvent.class::cast)
                .toList();
        }

        protected void receive(IMessage message)
        {
            mStates.forEach(state -> state.receive(message));
        }

        /** Adds slots that end with each packet, or with random content for null. */
        protected void feed(String... packets)
        {
            for(String packet : packets)
            {
                int[] next = slot(mCount + 1);

                if(packet != null)
                {
                    place(HexFormat.of().parseHex(packet), mSlot, next);
                }

                mAssembler.start(0, mTimestamp);

                for(int level : mSlot)
                {
                    mAssembler.receive(level, mTimestamp);
                }

                mTimestamp += 29;
                mSlot = next;
                mCount++;
            }

            //Complete the last packet's slot
            mAssembler.start(0, mTimestamp);

            for(int level : mSlot)
            {
                mAssembler.receive(level, mTimestamp);
            }

            mTimestamp += 29;
            mSlot = slot(++mCount);
        }

        private static int[] slot(int number)
        {
            int[] levels = OpenSkyTestSignal.slots(1, 1000 + number);
            levels[OpenSkySlot.TYPE] = number % 2 == 0 ? 0 : 3;
            return levels;
        }

        private static void place(byte[] packed, int[] previous, int[] current)
        {
            int position = 0;

            for(int[] range : new int[][]{{183, 185}, {186, 215}, {217, 249}, {251, 280}})
            {
                position = place(packed, position, previous, range);
            }

            for(int[] range : new int[][]{{79, 110}, {113, 145}, {147, 180}})
            {
                position = place(packed, position, current, range);
            }

            assertEquals(4 * packed.length, position);
        }

        private static int place(byte[] packed, int position, int[] slot, int[] range)
        {
            for(int x = range[0]; x < range[1]; x++, position++)
            {
                slot[x] = (packed[position / 4] >>> (6 - 2 * (position % 4))) & 3;
            }

            return position;
        }
    }
}
