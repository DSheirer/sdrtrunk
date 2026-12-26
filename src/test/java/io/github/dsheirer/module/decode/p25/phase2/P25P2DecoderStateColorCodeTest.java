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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCP25;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.ScrambleParameters;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacPduType;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.EndPushToTalk;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacRelease;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.NetworkStatusBroadcastExplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.NetworkStatusBroadcastImplicit;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * JUnit tests for co-channel rejection by color code on a Phase 2 channel: a MAC_END_PTT or MAC_Release with another
 * system's color code does not end the call (TIA-102.BBAD-A 4.10, Figure 14, Figure 90).
 */
public class P25P2DecoderStateColorCodeTest
{
    private static final int TIMESLOT = 1;
    private static final int COLOR_CODE = 0x293;
    private static final int OTHER_COLOR_CODE = 0x3A5;
    private static final int[] PDU_TYPE = {0, 1, 2};
    //MAC_END_PTT fields (TIA-102.BBAD-A Figure 14 and Figure 15)
    private static final IntField END_PTT_COLOR_CODE = IntField.length12(12);
    private static final IntField END_PTT_SOURCE_ADDRESS = IntField.length24(104);
    private static final IntField END_PTT_GROUP_ADDRESS = IntField.length16(128);
    private static final int SACCH_MAX_INDEX = 168;
    private static final int[] SACCH_CRC = {168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179};
    private static final int[] FACCH_CRC = {144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154, 155};

    /**
     * Traffic channel manager that records each call end it is asked for.
     */
    private static class RecordingManager extends P25TrafficChannelManager
    {
        private final List<String> mEnds = new ArrayList<>();

        RecordingManager(Channel channel)
        {
            super(channel);
        }

        @Override
        public boolean processP2TrafficEndPushToTalk(long frequency, int timeslot, long timestamp, String context)
        {
            mEnds.add(context);
            return false;
        }

        @Override
        public boolean processP2TrafficCallEnd(long frequency, int timeslot, long timestamp, String context)
        {
            mEnds.add(context);
            return false;
        }
    }

    /**
     * Decoder state for a traffic channel, with its traffic channel manager and state events.
     */
    private static class Fixture
    {
        private final RecordingManager mManager;
        private final P25P2DecoderState mDecoderState;
        private final List<DecoderStateEvent> mEvents = new ArrayList<>();

        /**
         * @param scrambleParameters the channel is started with, or null
         */
        Fixture(ScrambleParameters scrambleParameters)
        {
            Channel channel = new Channel("Test", Channel.ChannelType.TRAFFIC);
            DecodeConfigP25Phase2 config = new DecodeConfigP25Phase2();
            config.setScrambleParameters(scrambleParameters);
            channel.setDecodeConfiguration(config);
            mManager = new RecordingManager(channel);
            mDecoderState = new P25P2DecoderState(channel, TIMESLOT, mManager, new PatchGroupManager());
            mDecoderState.setDecoderStateListener(mEvents::add);
        }

        void receive(MacMessage message)
        {
            mDecoderState.receive(message);
        }

        /**
         * Resets the decoder state for reuse on another channel, and forgets the call end that the reset makes.
         */
        void reset()
        {
            mDecoderState.reset();
            mManager.mEnds.clear();
        }

        int ends()
        {
            return mManager.mEnds.size();
        }

        long teardowns()
        {
            return mEvents.stream().filter(event -> event.getState() == State.TEARDOWN).count();
        }
    }

    /**
     * Traffic channel started with the scramble parameters of a system with COLOR_CODE.
     */
    private static Fixture startedWithColorCode()
    {
        return new Fixture(new ScrambleParameters(0xBEE00, 0x3BB, COLOR_CODE));
    }

    /**
     * Sets the CRC-12 so that the PDU passes it.
     */
    private static void setCrc(CorrectedBinaryMessage pdu, int[] field, Predicate<CorrectedBinaryMessage> crc)
    {
        for(int value = 0; value < 4096; value++)
        {
            pdu.setInt(value, field);

            if(crc.test(pdu))
            {
                return;
            }
        }
    }

    /**
     * Decodes an unscrambled FACCH or SACCH MAC_END_PTT PDU with the color code.
     */
    private static MacMessage endPtt(DataUnitID dataUnitID, int colorCode)
    {
        boolean facch = dataUnitID.isFACCH();
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(facch ? 156 : 180);
        pdu.setInt(MacPduType.MAC_2_END_PTT.ordinal(), PDU_TYPE);
        pdu.setInt(colorCode, END_PTT_COLOR_CODE);
        pdu.setInt(1234567, END_PTT_SOURCE_ADDRESS);
        pdu.setInt(1001, END_PTT_GROUP_ADDRESS);

        if(facch)
        {
            setCrc(pdu, FACCH_CRC, CRCP25::crc12_FACCH);
        }
        else
        {
            setCrc(pdu, SACCH_CRC, CRCP25::crc12_SACCH);
        }

        List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, dataUnitID, pdu, 0L, facch ? 144 : 168);
        assertEquals(1, messages.size(), "Expected one MAC message: " + messages);
        EndPushToTalk endPtt = assertInstanceOf(EndPushToTalk.class, messages.get(0).getMacStructure());
        assertEquals(colorCode, endPtt.getNAC().getValue());
        return messages.get(0);
    }

    /**
     * Decodes an unscrambled SACCH MAC ACTIVE PDU carrying the structure.
     */
    private static MacMessage sacch(int... structure)
    {
        return sacch(TIMESLOT, DataUnitID.UNSCRAMBLED_SACCH, structure);
    }

    /**
     * Decodes a SACCH MAC ACTIVE PDU carrying the structure, on the timeslot.
     */
    private static MacMessage sacch(int timeslot, DataUnitID dataUnitID, int... structure)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(180);
        pdu.setInt(MacPduType.MAC_4_ACTIVE.ordinal(), PDU_TYPE);

        int offset = MacMessageFactory.DEFAULT_MAC_STRUCTURE_INDEX;

        for(int octet : structure)
        {
            pdu.setByte(offset, (byte)octet);
            offset += 8;
        }

        setCrc(pdu, SACCH_CRC, CRCP25::crc12_SACCH);

        List<MacMessage> messages = MacMessageFactory.create(timeslot, dataUnitID, pdu, 0L, SACCH_MAX_INDEX);
        assertEquals(1, messages.size(), "Expected one MAC structure: " + messages);
        return messages.get(0);
    }

    /**
     * MAC_Release (0x31) for a target with the color code (TIA-102.BBAD-A Figure 90).
     */
    private static MacMessage macRelease(int colorCode)
    {
        return macRelease(DataUnitID.UNSCRAMBLED_SACCH, colorCode);
    }

    /**
     * MAC_Release (0x31) for a target with the color code, on a scrambled or unscrambled SACCH.
     */
    private static MacMessage macRelease(DataUnitID dataUnitID, int colorCode)
    {
        MacMessage message = sacch(TIMESLOT, dataUnitID, 0x31, 0x80, 0x12, 0xD6, 0x87, (colorCode >> 8) & 0x0F,
            colorCode & 0xFF);
        MacRelease release = assertInstanceOf(MacRelease.class, message.getMacStructure());
        assertEquals(colorCode, release.getNac().getValue());
        return message;
    }

    /**
     * Network status broadcast implicit (0x7B) with the color code (TIA-102.BBAD-A Figure 67).
     */
    private static MacMessage networkStatusBroadcast(int colorCode)
    {
        return networkStatusBroadcast(TIMESLOT, colorCode);
    }

    /**
     * Network status broadcast implicit (0x7B) with the color code, on the timeslot.
     */
    private static MacMessage networkStatusBroadcast(int timeslot, int colorCode)
    {
        MacMessage message = sacch(timeslot, DataUnitID.UNSCRAMBLED_SACCH, 0x7B, 0x01, 0xBE, 0xE0, 0x03, 0xBB, 0x10, 0x64, 0x70,
            (colorCode >> 8) & 0x0F, colorCode & 0xFF);
        NetworkStatusBroadcastImplicit nsb = assertInstanceOf(NetworkStatusBroadcastImplicit.class,
            message.getMacStructure());
        assertEquals(colorCode, nsb.getNAC().getValue());
        return message;
    }

    /**
     * Network status broadcast explicit (0xFB) with the color code (TIA-102.BBAD-A Figure 68).
     */
    private static MacMessage networkStatusBroadcastExplicit(int colorCode)
    {
        MacMessage message = sacch(0xFB, 0x01, 0xBE, 0xE0, 0x03, 0xBB, 0x10, 0x64, 0x10, 0x65, 0x70,
            (colorCode >> 8) & 0x0F, colorCode & 0xFF);
        NetworkStatusBroadcastExplicit nsb = assertInstanceOf(NetworkStatusBroadcastExplicit.class,
            message.getMacStructure());
        assertEquals(colorCode, nsb.getNAC().getValue());
        return message;
    }

    @Test
    public void endPttOfAnotherColorCodeDoesNotEndTheCall()
    {
        Fixture test = startedWithColorCode();
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(0, test.ends(), "another system's END PTT ended the call");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, COLOR_CODE));
        assertEquals(1, test.ends(), "this system's END PTT did not end the call");
    }

    @Test
    public void facchEndPttsOfAnotherColorCodeDoNotTearDownTheChannel()
    {
        Fixture test = startedWithColorCode();
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_FACCH, OTHER_COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_FACCH, OTHER_COLOR_CODE));
        assertEquals(0, test.teardowns(), "another system's END PTTs tore the channel down");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_FACCH, COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_FACCH, COLOR_CODE));
        assertEquals(1, test.teardowns(), "this system's END PTTs did not tear the channel down");
    }

    @Test
    public void macReleaseOfAnotherColorCodeDoesNotEndTheCall()
    {
        Fixture test = startedWithColorCode();
        test.receive(macRelease(OTHER_COLOR_CODE));
        assertEquals(0, test.ends(), "another system's MAC Release ended the call");

        test.receive(macRelease(COLOR_CODE));
        assertEquals(1, test.ends(), "this system's MAC Release did not end the call");
    }

    @Test
    public void colorCodeFromTheChannelsNetworkStatusBroadcast()
    {
        //No scramble parameters at the start: the channel's color code is from its network status broadcast
        Fixture test = new Fixture(null);
        test.receive(networkStatusBroadcast(COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(0, test.ends(), "another system's END PTT ended the call");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, COLOR_CODE));
        assertEquals(1, test.ends(), "this system's END PTT did not end the call");
    }

    @Test
    public void anyEndPttEndsTheCallWhileTheColorCodeIsUnknown()
    {
        Fixture none = new Fixture(null);
        none.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(1, none.ends(), "END PTT did not end the call with no color code known");

        //Scramble parameters saved from the channel editor with no NAC
        Fixture test = new Fixture(new ScrambleParameters(0, 0, 0));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(1, test.ends(), "END PTT did not end the call with a NAC of zero");
    }

    @Test
    public void networkStatusBroadcastOutranksTheScrambleParameters()
    {
        //Started with a wrong NAC: the channel's own broadcast says otherwise
        Fixture test = new Fixture(new ScrambleParameters(0xBEE00, 0x3BB, OTHER_COLOR_CODE));
        test.receive(networkStatusBroadcast(COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(0, test.ends(), "END PTT of the configured NAC ended the call");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, COLOR_CODE));
        assertEquals(1, test.ends(), "END PTT of the broadcast color code did not end the call");
    }

    @Test
    public void networkStatusBroadcastOnTheOtherTimeslot()
    {
        //The color code is the channel's, as for the descrambler, whichever timeslot broadcasts it
        Fixture test = new Fixture(new ScrambleParameters(0xBEE00, 0x3BB, OTHER_COLOR_CODE));
        test.receive(networkStatusBroadcast(TIMESLOT + 1, COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, COLOR_CODE));
        assertEquals(1, test.ends(), "END PTT of the other timeslot's broadcast color code did not end the call");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(1, test.ends(), "END PTT of the configured NAC ended the call");
    }

    @Test
    public void colorCodeFromAnExplicitNetworkStatusBroadcast()
    {
        Fixture test = new Fixture(null);
        test.receive(networkStatusBroadcastExplicit(COLOR_CODE));
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(0, test.ends(), "another system's END PTT ended the call");

        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, COLOR_CODE));
        assertEquals(1, test.ends(), "this system's END PTT did not end the call");
    }

    @Test
    public void resetForgetsTheBroadcastColorCode()
    {
        Fixture test = new Fixture(null);
        test.receive(networkStatusBroadcast(COLOR_CODE));
        test.reset();
        test.receive(endPtt(DataUnitID.UNSCRAMBLED_SACCH, OTHER_COLOR_CODE));
        assertEquals(1, test.ends(), "END PTT did not end the call after a reset with no color code known");
    }

    @Test
    public void scrambledPdusAreNotCheckedByColorCode()
    {
        //A scrambled PDU that passes its CRC was descrambled with this channel's parameters (TIA-102.BBAD-A 4.10)
        Fixture test = startedWithColorCode();
        test.receive(macRelease(DataUnitID.SCRAMBLED_SACCH, 0));
        assertEquals(1, test.ends(), "a scrambled MAC Release did not end the call");

        test.receive(endPtt(DataUnitID.SCRAMBLED_FACCH, OTHER_COLOR_CODE));
        assertEquals(2, test.ends(), "a scrambled END PTT did not end the call");
    }
}
