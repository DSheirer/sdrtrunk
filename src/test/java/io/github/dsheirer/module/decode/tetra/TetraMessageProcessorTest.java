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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSetup;
import io.github.dsheirer.module.decode.tetra.message.llc.AlFinal;
import io.github.dsheirer.module.decode.tetra.message.llc.AlUData;
import io.github.dsheirer.module.decode.tetra.message.llc.AlUFinal;
import io.github.dsheirer.module.decode.tetra.message.llc.AlXFinal;
import io.github.dsheirer.module.decode.tetra.message.llc.BlUData;
import io.github.dsheirer.module.decode.tetra.message.mac.ChannelAllocation;
import io.github.dsheirer.module.decode.tetra.message.mac.MacEnd;
import io.github.dsheirer.module.decode.tetra.phy.TetraBlock;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Downlink MAC and LLC processing: the address of a fragmented TM-SDU's MAC-END and the LLC frame check sequence
 */
public class TetraMessageProcessorTest
{
    private static final int GSSI = 1234;
    private static final int ISSI = 5678;
    private static final int USAGE_MARKER = 10;
    private static final int CALL_IDENTIFIER = 99;
    private static final int TRAFFIC_CARRIER = 470;
    private static final int TIMESLOT = 2;

    /**
     * Layer 3 D-SETUP of a clear group speech call from the ISSI
     */
    private static String setup()
    {
        return new TetraBits().add(2, 3).add(7, 5).add(CALL_IDENTIFIER, 14).add(3, 4).add(0, 2).add(0x04, 8)
            .add(1, 2).add(0, 1).add(0, 4).add(1, 1).add(0, 2).add(1, 1).add(1, 2).add(ISSI, 24).add(0, 1).toString();
    }

    /**
     * Replace allocation of timeslot 3 on the traffic carrier, downlink and uplink
     */
    private static String allocation()
    {
        return new TetraBits().add(0, 2).add(0b0010, 4).add(3, 2).add(0, 1).add(0, 1).add(TRAFFIC_CARRIER, 12)
            .add(0, 1).add(1, 2).toString();
    }

    private static TetraBlock block(String bits, int frame)
    {
        return new TetraBlock(TetraLogicalChannel.SCH_F, new TetraBits().add(bits).message(), 1, TIMESLOT, frame, 1,
            1000L + frame * 57L, null);
    }

    /**
     * Processes the SCH/F blocks of the timeslot
     */
    private static List<IMessage> process(String... blocks)
    {
        List<IMessage> messages = new ArrayList<>();
        TetraMessageProcessor processor = new TetraMessageProcessor(null);
        processor.setMessageListener(messages::add);

        for(int x = 0; x < blocks.length; x++)
        {
            processor.receive(block(blocks[x], x + 1));
        }

        return messages;
    }

    private static <T> List<T> find(List<IMessage> messages, Class<T> type)
    {
        return messages.stream().filter(type::isInstance).map(type::cast).toList();
    }

    private static void assertSetup(List<IMessage> messages, int destination)
    {
        List<DSetup> setups = find(messages, DSetup.class);
        assertEquals(1, setups.size(), messages.toString());
        DSetup setup = setups.getFirst();
        assertTrue(setup.isValid());
        assertEquals(CALL_IDENTIFIER, setup.getCallIdentifier());
        assertEquals(ISSI, setup.getCallingPartySsi());
        assertEquals(destination, setup.getContext().address().ssi());
    }

    /**
     * A D-SETUP split across a MAC-RESOURCE and a MAC-END that carries the channel allocation
     */
    private static List<IMessage> fragmented(int encryptionMode)
    {
        String sdu = new TetraBits().add(2, 4).add(setup()).toString();
        return process(TetraBits.macResourceFragmentStart(GSSI, USAGE_MARKER, encryptionMode, sdu.substring(0, 40), 268),
            TetraBits.macEnd(allocation(), sdu.substring(40), 268));
    }

    @Test
    void macEndHasAddressOfFragmentStart()
    {
        List<IMessage> messages = fragmented(0);

        List<MacEnd> ends = find(messages, MacEnd.class);
        assertEquals(1, ends.size(), messages.toString());
        MacEnd end = ends.getFirst();
        TetraAddress address = end.getContext().address();
        assertEquals(TetraAddress.AddressType.SSI_AND_USAGE_MARKER, address.type());
        assertEquals(GSSI, address.ssi());
        assertEquals(USAGE_MARKER, address.usageMarker());
        assertFalse(end.getContext().isEncrypted());
        assertEquals(TIMESLOT, end.getTimeslot());
        assertEquals(2, end.getContext().frame());
        ChannelAllocation allocation = end.getChannelAllocation();
        assertNotNull(allocation);
        assertEquals(TRAFFIC_CARRIER, allocation.getCarrierNumber());
        assertEquals(0b0010, allocation.getTimeslotBitmap());
        assertTrue(allocation.hasTimeslot(3));
        assertEquals(3, allocation.getUpDownlinkAssigned());
        assertSetup(messages, GSSI);
    }

    @Test
    void encryptedMacEndHasNoChannelAllocation()
    {
        List<IMessage> messages = fragmented(1);

        List<MacEnd> ends = find(messages, MacEnd.class);
        assertEquals(1, ends.size(), messages.toString());
        MacEnd end = ends.getFirst();
        assertEquals(GSSI, end.getContext().address().ssi());
        assertEquals(USAGE_MARKER, end.getContext().address().usageMarker());
        assertTrue(end.getContext().isEncrypted());
        assertEquals(1, end.getContext().encryptionMode());
        //The channel allocation element is ciphertext
        assertNull(end.getChannelAllocation());
        assertNull(end.getTmSdu());
        assertTrue(find(messages, DSetup.class).isEmpty(), messages.toString());
    }

    @Test
    void macEndWithoutFragmentStartHasNoAddress()
    {
        String sdu = new TetraBits().add(2, 4).add(setup()).toString();
        List<IMessage> messages = process(TetraBits.macEnd(allocation(), sdu.substring(40), 268));

        List<MacEnd> ends = find(messages, MacEnd.class);
        assertEquals(1, ends.size(), messages.toString());
        assertEquals(TetraAddress.NONE, ends.getFirst().getContext().address());
        assertTrue(find(messages, DSetup.class).isEmpty(), messages.toString());
    }

    /**
     * BL-UDATA with a frame check sequence carrying the D-SETUP
     */
    private static String basicLink(boolean error)
    {
        String sdu = setup() + TetraBits.fcs(setup());
        return new TetraBits().add(6, 4).add(error ? TetraBits.flip(sdu, 20) : sdu).toString();
    }

    @Test
    void basicLinkFrameCheckSequencePasses()
    {
        List<IMessage> messages = process(TetraBits.macResource(GSSI, basicLink(false), 268));

        List<BlUData> llc = find(messages, BlUData.class);
        assertEquals(1, llc.size(), messages.toString());
        assertTrue(llc.getFirst().hasFcs());
        assertTrue(llc.getFirst().isValid());
        assertEquals(setup().length(), llc.getFirst().getSdu().size());
        assertSetup(messages, GSSI);
    }

    @Test
    void basicLinkFrameCheckSequenceFailureIsInvalid()
    {
        List<IMessage> messages = process(TetraBits.macResource(GSSI, basicLink(true), 268));

        List<BlUData> llc = find(messages, BlUData.class);
        assertEquals(1, llc.size(), messages.toString());
        assertTrue(llc.getFirst().hasFcs());
        assertFalse(llc.getFirst().isValid());
        assertTrue(llc.getFirst().toString().contains("[INVALID]"), llc.getFirst().toString());
        assertTrue(find(messages, DSetup.class).isEmpty(), messages.toString());
    }

    /**
     * AL-UFINAL: the only segment of a TL-SDU, N(S) 5 and S(S) 0, carrying the D-SETUP and its frame check sequence
     */
    private static String advancedLink(boolean error)
    {
        String sdu = setup() + TetraBits.fcs(setup());
        return new TetraBits().add(10, 4).add(1, 1).add(5, 8).add(0, 8).add(error ? TetraBits.flip(sdu, 20) : sdu).toString();
    }

    @Test
    void advancedLinkFrameCheckSequencePasses()
    {
        List<IMessage> messages = process(TetraBits.macResource(GSSI, advancedLink(false), 268));

        List<AlUFinal> llc = find(messages, AlUFinal.class);
        assertEquals(1, llc.size(), messages.toString());
        assertEquals(5, llc.getFirst().getNS());
        assertEquals(0, llc.getFirst().getSS());
        assertSetup(messages, GSSI);
    }

    @Test
    void advancedLinkFrameCheckSequenceFailureIsDropped()
    {
        List<IMessage> messages = process(TetraBits.macResource(GSSI, advancedLink(true), 268));

        List<AlUFinal> llc = find(messages, AlUFinal.class);
        assertEquals(1, llc.size(), messages.toString());
        assertFalse(llc.getFirst().isValid());
        assertTrue(find(messages, DSetup.class).isEmpty(), messages.toString());
    }

    /**
     * AL-UDATA segment 0 and AL-UFINAL segment 1 of a TL-SDU with N(S) 7, carrying the D-SETUP and its frame check
     * sequence.  The first segment ends 16 bits into the frame check sequence.
     */
    private static List<IMessage> twoSegments(boolean error)
    {
        String sdu = setup() + TetraBits.fcs(setup());
        sdu = error ? TetraBits.flip(sdu, 20) : sdu;
        int split = setup().length() + 16;
        String first = new TetraBits().add(10, 4).add(0, 1).add(7, 8).add(0, 8).add(sdu.substring(0, split)).toString();
        String last = new TetraBits().add(10, 4).add(1, 1).add(7, 8).add(1, 8).add(sdu.substring(split)).toString();
        return process(TetraBits.macResource(GSSI, first, 268), TetraBits.macResource(GSSI, last, 268));
    }

    @Test
    void advancedLinkFrameCheckSequenceAcrossSegmentsPasses()
    {
        List<IMessage> messages = twoSegments(false);

        List<AlUData> first = find(messages, AlUData.class);
        assertEquals(1, first.size(), messages.toString());
        assertEquals(7, first.getFirst().getNS());
        assertEquals(0, first.getFirst().getSS());
        List<AlUFinal> last = find(messages, AlUFinal.class);
        assertEquals(1, last.size(), messages.toString());
        assertEquals(7, last.getFirst().getNS());
        assertEquals(1, last.getFirst().getSS());
        assertTrue(last.getFirst().isValid());
        assertSetup(messages, GSSI);
    }

    @Test
    void advancedLinkFrameCheckSequenceAcrossSegmentsFailureIsInvalid()
    {
        List<IMessage> messages = twoSegments(true);

        List<AlUFinal> last = find(messages, AlUFinal.class);
        assertEquals(1, last.size(), messages.toString());
        assertFalse(last.getFirst().isValid());
        assertTrue(last.getFirst().toString().contains("[INVALID]"), last.getFirst().toString());
        assertTrue(find(messages, AlUData.class).getFirst().isValid());
        assertTrue(find(messages, DSetup.class).isEmpty(), messages.toString());
    }

    @Test
    void emptyExtendedFinalSegmentCompletesTlSdu()
    {
        String sdu = setup() + TetraBits.fcs(setup());
        //AL-X-DATA on advanced link 1 with N(S) 3 and S(S) 0 carries the TL-SDU and the whole frame check sequence
        String data = new TetraBits().add(13, 4).add(0, 2).add(0, 1).add(0, 1).add(1, 2).add(3, 5).add(0, 8)
            .add(sdu).toString();
        //AL-X-FINAL S(S) 1 with the FCS flag set and nothing after it
        String last = new TetraBits().add(13, 4).add(0, 2).add(1, 1).add(0, 1).add(1, 2).add(3, 5).add(1, 8)
            .add(1, 1).toString();
        List<IMessage> messages = process(TetraBits.macResource(GSSI, data, 268), TetraBits.macResource(GSSI, last, 268));

        List<AlXFinal> finals = find(messages, AlXFinal.class);
        assertEquals(1, finals.size(), messages.toString());
        AlXFinal end = finals.getFirst();
        assertEquals(1, end.getAdvancedLinkNumber());
        assertEquals(3, end.getNS());
        assertEquals(1, end.getSS());
        assertTrue(end.hasFcs());
        assertTrue(end.isValid());
        assertEquals(24, end.length());
        assertSetup(messages, GSSI);
    }

    @Test
    void emptyFinalSegmentCompletesTlSdu()
    {
        String sdu = setup() + TetraBits.fcs(setup());
        //AL-DATA with N(S) 2 and S(S) 0 carries the TL-SDU and the whole frame check sequence, AL-FINAL S(S) 1 nothing
        String data = new TetraBits().add(9, 4).add(0, 1).add(0, 1).add(2, 3).add(0, 8).add(sdu).toString();
        String last = new TetraBits().add(9, 4).add(1, 1).add(0, 1).add(2, 3).add(1, 8).toString();
        List<IMessage> messages = process(TetraBits.macResource(GSSI, data, 268), TetraBits.macResource(GSSI, last, 268));

        List<AlFinal> finals = find(messages, AlFinal.class);
        assertEquals(1, finals.size(), messages.toString());
        assertEquals(2, finals.getFirst().getNS());
        assertEquals(1, finals.getFirst().getSS());
        assertTrue(finals.getFirst().isValid());
        assertEquals(17, finals.getFirst().length());
        assertSetup(messages, GSSI);
    }

    /**
     * Fragmented D-SETUP with a failed block of the logical channel on the timeslot between its MAC-RESOURCE and
     * its MAC-END
     */
    private static List<IMessage> fragmentedWithFailedBlock(TetraLogicalChannel channel, int timeslot)
    {
        String sdu = new TetraBits().add(2, 4).add(setup()).toString();
        List<IMessage> messages = new ArrayList<>();
        TetraMessageProcessor processor = new TetraMessageProcessor(null);
        processor.setMessageListener(messages::add);
        processor.receive(block(TetraBits.macResourceFragmentStart(GSSI, USAGE_MARKER, 0, sdu.substring(0, 40), 268),
            1));
        processor.blockFailed(channel, timeslot, 1000L + 2 * 57L);
        processor.receive(block(TetraBits.macEnd(allocation(), sdu.substring(40), 268), 3));
        return messages;
    }

    @Test
    void failedControlBlockDiscardsFragment()
    {
        for(TetraLogicalChannel channel: List.of(TetraLogicalChannel.SCH_F, TetraLogicalChannel.SCH_HD))
        {
            List<IMessage> messages = fragmentedWithFailedBlock(channel, TIMESLOT);

            List<MacEnd> ends = find(messages, MacEnd.class);
            assertEquals(1, ends.size(), messages.toString());
            assertEquals(TetraAddress.NONE, ends.getFirst().getContext().address());
            assertTrue(find(messages, DSetup.class).isEmpty(), channel + " " + messages);
        }
    }

    @Test
    void failedBlockOfAnotherTimeslotOrStealingChannelKeepsFragment()
    {
        for(List<IMessage> messages: List.of(fragmentedWithFailedBlock(TetraLogicalChannel.SCH_F, TIMESLOT + 1),
            fragmentedWithFailedBlock(TetraLogicalChannel.STCH, TIMESLOT)))
        {
            List<MacEnd> ends = find(messages, MacEnd.class);
            assertEquals(1, ends.size(), messages.toString());
            assertEquals(GSSI, ends.getFirst().getContext().address().ssi());
            assertSetup(messages, GSSI);
        }
    }
}
