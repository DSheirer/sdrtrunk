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
import io.github.dsheirer.channel.IChannelDescriptor;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.edac.CRCP25;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.identifier.patch.APCO25PatchGroup;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacPduType;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.EndPushToTalk;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.PushToTalk;
import io.github.dsheirer.module.decode.p25.reference.ServiceOptions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the TO of a Phase 2 voice channel transmission after a patched (supergroup) call: the MAC_PTT names
 * the transmission's group (TIA-102.BBAD-A 2.3.3.1), so the previous call's supergroup doesn't stay the TO of a later
 * call to another group on the same channel, whether the hangtime after the previous call's MAC_END_PTT added the
 * supergroup back or the MAC_END_PTT was missed.
 */
public class P25P2DecoderStatePatchGroupTest
{
    private static final int TIMESLOT = 1;
    private static final int SUPERGROUP = 5000;
    private static final int PATCHED_GROUP = 100;
    private static final int OTHER_GROUP = 200;
    private static final int RADIO_A = 0x12D687;
    private static final int RADIO_B = 0x12D688;
    private static final int[] PDU_TYPE = {0, 1, 2};
    //MAC_PTT fields (TIA-102.BBAD-A Figure 12 and Figure 13)
    private static final IntField PTT_ALGORITHM_ID = IntField.length8(80);
    private static final int CLEAR_ALGORITHM_ID = 0x80;
    private static final IntField PTT_SOURCE_ADDRESS = IntField.length24(104);
    private static final IntField PTT_GROUP_ADDRESS = IntField.length16(128);
    //MAC_END_PTT fields (TIA-102.BBAD-A Figure 14 and Figure 15)
    private static final IntField END_PTT_SOURCE_ADDRESS = IntField.length24(104);
    private static final IntField END_PTT_GROUP_ADDRESS = IntField.length16(128);
    private static final int[] SACCH_CRC = {168, 169, 170, 171, 172, 173, 174, 175, 176, 177, 178, 179};
    private static final int[] FACCH_CRC = {144, 145, 146, 147, 148, 149, 150, 151, 152, 153, 154, 155};

    private final List<Identifier> mTrafficChannelManagerTo = new ArrayList<>();
    private final MutableIdentifierCollection mMirror = new MutableIdentifierCollection(TIMESLOT);
    private P25P2DecoderState mDecoderState;

    /**
     * Traffic channel manager that records the TO it is given with each current user update.
     */
    private class RecordingManager extends P25TrafficChannelManager
    {
        RecordingManager(Channel channel)
        {
            super(channel);
        }

        @Override
        public IChannelDescriptor processP2TrafficCurrentUser(long frequency, int timeslot,
                                                              IChannelDescriptor channelDescriptor,
                                                              ServiceOptions serviceOptions, MacOpcode macOpcode,
                                                              IdentifierCollection ic, long timestamp,
                                                              String additionalDetails, String context)
        {
            mTrafficChannelManagerTo.add(ic.getToIdentifier());
            return null;
        }

        @Override
        public void processP2TrafficVoice(long frequency, int timeslot, long timestamp)
        {
            //Not needed for these tests
        }

        @Override
        public boolean processP2TrafficEndPushToTalk(long frequency, int timeslot, long timestamp, String context)
        {
            //The call event is complete, so the decoder state removes the call's identifiers
            return true;
        }
    }

    @BeforeEach
    public void setup()
    {
        Channel channel = new Channel("Test", Channel.ChannelType.TRAFFIC);
        PatchGroupManager patchGroupManager = new PatchGroupManager();
        PatchGroup patchGroup = new PatchGroup(APCO25Talkgroup.create(SUPERGROUP));
        patchGroup.addPatchedTalkgroup(APCO25Talkgroup.create(PATCHED_GROUP));
        patchGroupManager.addPatchGroup(APCO25PatchGroup.create(patchGroup), System.currentTimeMillis());
        mDecoderState = new P25P2DecoderState(channel, TIMESLOT, new RecordingManager(channel), patchGroupManager);
        mDecoderState.setDecoderStateListener(event -> {});
        //Mirrors the decoder state identifier collection, the same as the channel metadata and audio modules.  An
        //audio segment starts with the mirror's identifiers.
        mDecoderState.setIdentifierUpdateListener(mMirror);
    }

    /**
     * Sets the CRC-12 so that the PDU passes it.
     */
    private static void setCrc(CorrectedBinaryMessage pdu, boolean facch)
    {
        int[] field = facch ? FACCH_CRC : SACCH_CRC;

        for(int value = 0; value < 4096; value++)
        {
            pdu.setInt(value, field);

            if(facch ? CRCP25.crc12_FACCH(pdu) : CRCP25.crc12_SACCH(pdu))
            {
                return;
            }
        }
    }

    /**
     * Decodes a scrambled FACCH MAC_PTT PDU, clear voice, from the radio to the group.
     */
    private static MacMessage ptt(int radio, int group)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(156);
        pdu.setInt(MacPduType.MAC_1_PTT.ordinal(), PDU_TYPE);
        pdu.setInt(CLEAR_ALGORITHM_ID, PTT_ALGORITHM_ID);
        pdu.setInt(radio, PTT_SOURCE_ADDRESS);
        pdu.setInt(group, PTT_GROUP_ADDRESS);
        setCrc(pdu, true);

        List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, DataUnitID.SCRAMBLED_FACCH, pdu, System.currentTimeMillis(), 144);
        assertEquals(1, messages.size(), "Expected one MAC message: " + messages);
        assertInstanceOf(PushToTalk.class, messages.get(0).getMacStructure());
        return messages.get(0);
    }

    /**
     * Decodes a scrambled FACCH MAC_END_PTT PDU from the radio to the group.
     */
    private static MacMessage endPtt(int radio, int group)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(156);
        pdu.setInt(MacPduType.MAC_2_END_PTT.ordinal(), PDU_TYPE);
        pdu.setInt(radio, END_PTT_SOURCE_ADDRESS);
        pdu.setInt(group, END_PTT_GROUP_ADDRESS);
        setCrc(pdu, true);

        List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, DataUnitID.SCRAMBLED_FACCH, pdu, System.currentTimeMillis(), 144);
        assertEquals(1, messages.size(), "Expected one MAC message: " + messages);
        assertInstanceOf(EndPushToTalk.class, messages.get(0).getMacStructure());
        return messages.get(0);
    }

    /**
     * Decodes a scrambled SACCH MAC PDU of the type, carrying the structure.
     */
    private static MacMessage sacch(MacPduType type, int... structure)
    {
        CorrectedBinaryMessage pdu = new CorrectedBinaryMessage(180);
        pdu.setInt(type.ordinal(), PDU_TYPE);

        int offset = MacMessageFactory.DEFAULT_MAC_STRUCTURE_INDEX;

        for(int octet : structure)
        {
            pdu.setByte(offset, (byte)octet);
            offset += 8;
        }

        setCrc(pdu, false);

        List<MacMessage> messages = MacMessageFactory.create(TIMESLOT, DataUnitID.SCRAMBLED_SACCH, pdu, System.currentTimeMillis(), 168);
        assertEquals(1, messages.size(), "Expected one MAC structure: " + messages);
        return messages.get(0);
    }

    /**
     * Group voice channel user abbreviated (0x01, TIA-102.BBAD-A 3.1) in a MAC PDU of the type.
     */
    private static MacMessage groupUser(MacPduType type, int group, int radio)
    {
        return sacch(type, 0x01, 0x00, group >> 8, group & 0xFF, radio >> 16, (radio >> 8) & 0xFF, radio & 0xFF);
    }

    /**
     * Unit-to-unit voice channel user abbreviated (0x02, TIA-102.BBAD-A 3.2) in a MAC_ACTIVE PDU.
     */
    private static MacMessage unitToUnitUser(int target, int source)
    {
        return sacch(MacPduType.MAC_4_ACTIVE, 0x02, 0x00, target >> 16, (target >> 8) & 0xFF, target & 0xFF,
            source >> 16, (source >> 8) & 0xFF, source & 0xFF);
    }

    private void receive(MacMessage... messages)
    {
        for(MacMessage message : messages)
        {
            mDecoderState.receive(message);
        }
    }

    private static void assertSupergroup(Identifier to)
    {
        assertEquals(Form.PATCH_GROUP, to.getForm(), "patch group: " + to);
        assertEquals(SUPERGROUP, ((APCO25PatchGroup)to).getValue().getPatchGroup().getValue());
    }

    private void assertNoSupergroup(IdentifierCollection ic)
    {
        assertTrue(ic.getIdentifiers(Form.PATCH_GROUP).isEmpty(), "the supergroup is gone: " + ic);
    }

    @Test
    public void aPatchedCallIsTheSupergroup()
    {
        receive(ptt(RADIO_A, SUPERGROUP), groupUser(MacPduType.MAC_4_ACTIVE, SUPERGROUP, RADIO_A));
        assertSupergroup(mDecoderState.getIdentifierCollection().getToIdentifier());
        assertSupergroup(mTrafficChannelManagerTo.get(0));
        assertSupergroup(mTrafficChannelManagerTo.get(1));

        //The next transmission of the patched call
        receive(ptt(RADIO_B, SUPERGROUP));
        assertSupergroup(mDecoderState.getIdentifierCollection().getToIdentifier());
        assertSupergroup(mTrafficChannelManagerTo.get(2));
        assertEquals(1, mMirror.getIdentifiers(Form.PATCH_GROUP).size());
    }

    @Test
    public void aGroupCallAfterAPatchedCallWithAMissedEndPttIsTheGroup()
    {
        receive(ptt(RADIO_A, SUPERGROUP));
        assertSupergroup(mDecoderState.getIdentifierCollection().getToIdentifier());

        //The MAC_END_PTT is missed, and the next call on the channel is to another group
        receive(ptt(RADIO_B, OTHER_GROUP));
        assertEquals(APCO25Talkgroup.create(OTHER_GROUP), mDecoderState.getIdentifierCollection().getToIdentifier());
        assertEquals(APCO25Talkgroup.create(OTHER_GROUP), mTrafficChannelManagerTo.get(1),
            "the call event's TO");
        assertEquals(APCO25Talkgroup.create(OTHER_GROUP), mMirror.getToIdentifier(),
            "the TO that a new audio segment starts with");
        assertNoSupergroup(mDecoderState.getIdentifierCollection());
        assertNoSupergroup(mMirror);
    }

    @Test
    public void aGroupCallAfterAPatchedCallsHangtimeIsTheGroup()
    {
        //The MAC_END_PTT ends the call and removes its identifiers, but the channel user in the hangtime that follows
        //adds the supergroup back
        receive(ptt(RADIO_A, SUPERGROUP), groupUser(MacPduType.MAC_4_ACTIVE, SUPERGROUP, RADIO_A),
            endPtt(RADIO_A, SUPERGROUP), groupUser(MacPduType.MAC_6_HANGTIME, SUPERGROUP, 0));
        assertSupergroup(mDecoderState.getIdentifierCollection().getToIdentifier());

        receive(ptt(RADIO_B, OTHER_GROUP));
        assertEquals(APCO25Talkgroup.create(OTHER_GROUP), mMirror.getToIdentifier());
        assertEquals(APCO25Talkgroup.create(OTHER_GROUP), mTrafficChannelManagerTo.get(mTrafficChannelManagerTo.size() - 1));
        assertNoSupergroup(mMirror);
    }

    @Test
    public void aPatchedCallAfterAGroupCallIsTheSupergroup()
    {
        receive(ptt(RADIO_B, OTHER_GROUP));
        receive(ptt(RADIO_A, SUPERGROUP));
        assertSupergroup(mMirror.getToIdentifier());
        assertTrue(mMirror.getIdentifiers(Form.TALKGROUP).isEmpty(), "the previous group is gone: " + mMirror);
    }

    @Test
    public void aUnitToUnitCallAfterAPatchedCallIsTheTargetRadio()
    {
        receive(ptt(RADIO_A, SUPERGROUP), unitToUnitUser(RADIO_B, RADIO_A));
        assertEquals(APCO25RadioIdentifier.createTo(RADIO_B), mMirror.getToIdentifier());
        assertNoSupergroup(mMirror);
    }

    @Test
    public void aMacPttWithoutAGroupAddressKeepsTheUnitToUnitTarget()
    {
        receive(unitToUnitUser(RADIO_B, RADIO_A));

        //A group address of 0 isn't a valid target, so it doesn't replace the target radio
        receive(ptt(RADIO_A, 0));
        assertEquals(APCO25RadioIdentifier.createTo(RADIO_B), mMirror.getToIdentifier());
        assertEquals(APCO25RadioIdentifier.createTo(RADIO_B), mDecoderState.getIdentifierCollection().getToIdentifier());
    }
}
