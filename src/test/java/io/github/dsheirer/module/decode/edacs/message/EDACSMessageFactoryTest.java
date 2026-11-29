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

package io.github.dsheirer.module.decode.edacs.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.EDACSTestFrames;
import io.github.dsheirer.module.decode.edacs.message.ea.AdjacentSite;
import io.github.dsheirer.module.decode.edacs.message.ea.AllCall;
import io.github.dsheirer.module.decode.edacs.message.ea.AnalogGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.ChannelAssignment;
import io.github.dsheirer.module.decode.edacs.message.ea.DataGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.DynamicRegroupDetail;
import io.github.dsheirer.module.decode.edacs.message.ea.DynamicRegroupPlan;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.IndividualCall;
import io.github.dsheirer.module.decode.edacs.message.ea.InitiateTestCall;
import io.github.dsheirer.module.decode.edacs.message.ea.Login;
import io.github.dsheirer.module.decode.edacs.message.ea.SiteId;
import io.github.dsheirer.module.decode.edacs.message.ea.StatusMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.SystemInformation;
import io.github.dsheirer.module.decode.edacs.message.ea.TDMAGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.UnitEnableDisable;
import io.github.dsheirer.module.decode.edacs.message.ea.UnknownMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.FrameMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.SignallingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import org.junit.jupiter.api.Test;

/**
 * Tests the message factory and the message classes.  Where a comment says so, the words were captured from a live
 * Extended Addressing system, and DSD-FME's decode of the same words is quoted where it was the reference.
 */
class EDACSMessageFactoryTest
{
    private static EDACSExtendedAddressingMessage create(int word1, int word2)
    {
        return EDACSMessageFactory.create(EDACSTestFrames.control(word1, word2), false, 0);
    }

    @Test
    void digitalGroupCall()
    {
        //Captured from a live system: update for talkgroup 532 from radio 11313 on LCN 5, transmission trunked
        DigitalGroupCall message = assertInstanceOf(DigitalGroupCall.class, create(0x18B0214, 0x1A02C31));
        assertTrue(message.isValid());
        assertEquals(EDACSMessageType.DIGITAL_GROUP_CALL, message.getMessageType());
        assertEquals(5, message.getLcn());
        assertEquals(532, message.getGroup().getValue());
        assertEquals(11313, message.getSource().getValue());
        assertTrue(message.isDigital());
        assertTrue(message.isUpdate());
        assertTrue(message.isTransmissionTrunked());
        assertFalse(message.isEmergency());
        assertTrue(message.hasVoiceChannel());
        assertEquals(2, message.getIdentifiers().size());
        assertSame(message.getGroup(), message.getGroup(), "identifiers are created once");
        assertEquals(Role.TO, message.getGroup().getRole());
        assertEquals(Role.FROM, message.getSource().getRole());
    }

    @Test
    void analogGroupCallAssignment()
    {
        //MT1 0x06, LCN 7, assignment, talkgroup 1234, emergency, radio 5678
        AnalogGroupCall message = assertInstanceOf(AnalogGroupCall.class,
            create((0x06 << 23) | (7 << 17) | 1234, (1 << 20) | 5678));
        assertEquals(7, message.getLcn());
        assertEquals(1234, message.getGroup().getValue());
        assertEquals(5678, message.getSource().getValue());
        assertFalse(message.isDigital());
        assertFalse(message.isUpdate());
        assertFalse(message.isTransmissionTrunked());
        assertTrue(message.isEmergency());
    }

    @Test
    void groupCallWithoutAChannelIsNotFollowed()
    {
        //LCN values above 25 are call status values: 29 is call queued
        DigitalGroupCall queued = assertInstanceOf(DigitalGroupCall.class,
            create((0x03 << 23) | (29 << 17) | 1234, 5678));
        assertFalse(queued.hasVoiceChannel());
        assertTrue(queued.toString().contains("CALL QUEUED"));

        assertFalse(assertInstanceOf(DigitalGroupCall.class, create((0x03 << 23) | 1234, 5678)).hasVoiceChannel(),
            "LCN 0");
        assertFalse(assertInstanceOf(DigitalGroupCall.class, create((0x03 << 23) | (5 << 17), 5678)).hasVoiceChannel(),
            "talkgroup 0");
    }

    @Test
    void individualCall()
    {
        //MT1 0x10, digital, update, target 123456; LCN 9, source 654321
        IndividualCall message = assertInstanceOf(IndividualCall.class,
            create((0x10 << 23) | (1 << 21) | (1 << 20) | 123456, (9 << 20) | 654321));
        assertEquals(9, message.getLcn());
        assertEquals(123456, message.getTarget().getValue());
        assertEquals(654321, message.getSource().getValue());
        assertTrue(message.isDigital());
        assertTrue(message.isUpdate());
        assertFalse(message.isTestCall());
        assertTrue(message.hasVoiceChannel());
        assertEquals(Role.TO, message.getTarget().getRole());
    }

    @Test
    void testCallIsNotFollowed()
    {
        //An individual call with no target and no source is a system test call
        IndividualCall message = assertInstanceOf(IndividualCall.class, create(0x10 << 23, 9 << 20));
        assertTrue(message.isTestCall());
        assertFalse(message.hasVoiceChannel());
        assertTrue(message.getIdentifiers().isEmpty());
    }

    @Test
    void allCall()
    {
        //MT1 0x16, LCN 3, digital, assignment, source 4321
        AllCall message = assertInstanceOf(AllCall.class, create((0x16 << 23) | (3 << 17) | (1 << 16), 4321));
        assertEquals(3, message.getLcn());
        assertTrue(message.isDigital());
        assertFalse(message.isUpdate());
        assertEquals(0, message.getGroup().getValue());
        assertEquals(4321, message.getSource().getValue());
        assertTrue(message.hasVoiceChannel());
    }

    @Test
    void login()
    {
        Login message = assertInstanceOf(Login.class, create((0x19 << 23) | 532, 11313));
        assertEquals(532, message.getGroup().getValue());
        assertEquals(11313, message.getSource().getValue());
    }

    @Test
    void tdmaAndDataGroupCalls()
    {
        TDMAGroupCall tdma = assertInstanceOf(TDMAGroupCall.class, create((0x01 << 23) | (4 << 17) | 1234, 5678));
        assertEquals(4, tdma.getLcn());
        assertEquals(1234, tdma.getGroup().getValue());
        assertEquals(5678, tdma.getSource().getValue());
        assertEquals(2, tdma.getIdentifiers().size());

        DataGroupCall data = assertInstanceOf(DataGroupCall.class, create((0x02 << 23) | (6 << 17) | 4321, 8765));
        assertEquals(6, data.getLcn());
        assertEquals(4321, data.getGroup().getValue());
        assertEquals(8765, data.getSource().getValue());
    }

    @Test
    void channelAssignment()
    {
        ChannelAssignment message = assertInstanceOf(ChannelAssignment.class, create(0x12 << 23, (7 << 20) | 5678));
        assertEquals(7, message.getLcn());
        assertEquals(5678, message.getSource().getValue());
    }

    @Test
    void statusMessageAndRequest()
    {
        StatusMessage status = assertInstanceOf(StatusMessage.class, create(0xFA00000 | 17, 5678));
        assertEquals(17, status.getStatus());
        assertFalse(status.isStatusRequest());
        assertEquals(5678, status.getRadio().getValue());
        assertEquals(Role.FROM, status.getRadio().getRole());

        //Status value 248 is a request for the radio to send its status
        StatusMessage request = assertInstanceOf(StatusMessage.class, create(0xFA00000 | 248, 5678));
        assertTrue(request.isStatusRequest());
        assertEquals(Role.TO, request.getRadio().getRole());
    }

    @Test
    void unitEnableDisable()
    {
        UnitEnableDisable message = assertInstanceOf(UnitEnableDisable.class, create(0xFB80000, (2 << 22) | 5678));
        assertEquals(2, message.getQualifier());
        assertEquals(5678, message.getTarget().getValue());
        assertTrue(message.toString().contains("REVOKE LOGICAL ID"));
    }

    @Test
    void adjacentSiteAndInitiateTestCall()
    {
        //MT2 0x1: control channel LCN 9, index 3, site 77
        AdjacentSite site = assertInstanceOf(AdjacentSite.class, create(0xF880000 | (9 << 12) | (3 << 8) | 77, 0));
        assertEquals(9, site.getControlChannelLcn());
        assertEquals(3, site.getIndex());
        assertEquals(77, site.getSite());

        //DSD-FME: MSG_1 [F802180] MSG_2 [0000000] Initiate Test Call, control channel LCN 1, working channel LCN 3
        InitiateTestCall test = assertInstanceOf(InitiateTestCall.class, create(0xF802180, 0));
        assertEquals(1, test.getControlChannelLcn());
        assertEquals(3, test.getWorkingChannelLcn());
    }

    @Test
    void systemInformation()
    {
        //Captured from a live system: system ID 0, control channel LCN 11
        SystemInformation message = assertInstanceOf(SystemInformation.class, create(0xFC00000, 0x600C1CB));
        assertEquals(0, message.getSystemId());
        assertEquals(11, message.getControlChannelLcn());
    }

    @Test
    void siteId()
    {
        //Captured from a live system: site 1, area 9
        SiteId message = assertInstanceOf(SiteId.class, create(0xFD60121, 0xFD60121));
        assertEquals(1, message.getSite());
        assertEquals(9, message.getArea());

        //The site ID is split across two fields: high 3 bits 0x5, low 5 bits 0x13
        assertEquals((0x5 << 5) | 0x13, assertInstanceOf(SiteId.class, create(0xFD05013, 0)).getSite());
    }

    @Test
    void dynamicRegroupPlan()
    {
        //Captured from a live system: bank 0 and bank 1 with every plan resident and active
        DynamicRegroupPlan message = assertInstanceOf(DynamicRegroupPlan.class, create(0xFD8FFFF, 0xFD9FFFF));
        assertEquals(0, message.getBank(1));
        assertEquals(1, message.getBank(2));
        assertEquals(0xFF, message.getResidentPlans(1));
        assertEquals(0xFF, message.getActivePlans(2));
    }

    @Test
    void dynamicRegroupDetailActivePatch()
    {
        //DSD-FME: MSG_1 [FE700F5] MSG_2 [600531E] SP-WGID: 245; Target: 0021278; Patch Active; OPT: 7; SSN: 0C;
        DynamicRegroupDetail message = assertInstanceOf(DynamicRegroupDetail.class, create(0xFE700F5, 0x600531E));
        assertEquals(245, message.getSupergroup().getValue());
        assertEquals(21278, message.getMember());
        assertEquals(7, message.getOption());
        assertEquals(0x0C, message.getSsn());
        assertFalse(message.isDelete());

        //DSD-FME: MSG_1 [FE70051] MSG_2 [5000463] SP-WGID: 081; Target: 0001123; Patch Active; OPT: 7; SSN: 0A;
        message = assertInstanceOf(DynamicRegroupDetail.class, create(0xFE70051, 0x5000463));
        assertEquals(81, message.getSupergroup().getValue());
        assertEquals(1123, message.getMember());
        assertEquals(7, message.getOption());
        assertEquals(0x0A, message.getSsn());
    }

    @Test
    void dynamicRegroupDetailPatchDelete()
    {
        //DSD-FME edacs-fme.c: MSG_1 [FE00045] MSG_2 [FE00045] - the supergroup as its own target deletes the patch
        DynamicRegroupDetail message = assertInstanceOf(DynamicRegroupDetail.class, create(0xFE00045, 0xFE00045));
        assertEquals(69, message.getSupergroup().getValue());
        assertEquals(0, message.getOption());
        assertTrue(message.isDelete());
        assertTrue(message.toString().contains("PATCH DELETE"));
    }

    @Test
    void unknownMessageType()
    {
        //MT1 0x1F with MT2 0xF is not a message type the decoder recognizes
        UnknownMessage message = assertInstanceOf(UnknownMessage.class, create(0xFF80000, 0));
        assertEquals(EDACSMessageType.UNKNOWN, message.getMessageType());
        assertTrue(message.isValid());
        assertTrue(message.toString().contains("MT1:1F MT2:F"));
    }

    @Test
    void eskMaskIsRemoved()
    {
        //These words are masked by this test, not captured from an ESK system
        int mask = EDACSTestFrames.ESK_MASK;
        CorrectedBinaryMessage frame = EDACSTestFrames.control(0xFE700F5 ^ mask, 0x600531E ^ mask);
        DynamicRegroupDetail message = assertInstanceOf(DynamicRegroupDetail.class,
            EDACSMessageFactory.create(frame, true, 0));
        assertTrue(message.isValid());
        assertEquals(245, message.getSupergroup().getValue());
        assertEquals(21278, message.getMember());
        assertEquals(7, message.getOption());
        assertEquals(0x0C, message.getSsn());
    }

    @Test
    void wrongEskSettingDoesNotProduceGroupCalls()
    {
        int mask = EDACSTestFrames.ESK_MASK;
        int digitalGroupCall = (0x03 << 23) | (5 << 17) | 1234;
        int analogGroupCall = (0x06 << 23) | (5 << 17) | 1234;

        //ESK system with the setting off: MT1 0x03 is sent as 0x17, which is not a known message type
        assertEquals(EDACSMessageType.UNKNOWN, EDACSMessageFactory.create(
            EDACSTestFrames.control(digitalGroupCall ^ mask, 5678 ^ mask), false, 0).getMessageType());

        //ESK system with the setting off: MT1 0x06 is sent as 0x12, which reads as a channel assignment
        assertEquals(EDACSMessageType.CHANNEL_ASSIGNMENT, EDACSMessageFactory.create(
            EDACSTestFrames.control(analogGroupCall ^ mask, 5678 ^ mask), false, 0).getMessageType());

        //System without ESK with the setting on
        assertEquals(EDACSMessageType.UNKNOWN, EDACSMessageFactory.create(
            EDACSTestFrames.control(digitalGroupCall, 5678), true, 0).getMessageType());
    }

    @Test
    void votesOutACorruptedCopyOfAWord()
    {
        CorrectedBinaryMessage frame = EDACSTestFrames.control(0x18B0214, 0x1A02C31);

        //Corrupt two bits of the first copy of the first word: the other two copies outvote it
        frame.flip(3);
        frame.flip(17);
        DigitalGroupCall message = assertInstanceOf(DigitalGroupCall.class, EDACSMessageFactory.create(frame, false, 0));
        assertTrue(message.isValid());
        assertEquals(532, message.getGroup().getValue());
        assertEquals(2, message.getMessage().getCorrectedBitCount());
    }

    @Test
    void messageThatFailsTheParityCheckIsNotValid()
    {
        CorrectedBinaryMessage frame = EDACSTestFrames.control(0x18B0214, 0x1A02C31);

        //The same bit wrong in two of the three copies of the first word wins the vote and fails the parity check
        frame.flip(14);
        frame.flip(80 + 14);
        assertFalse(EDACSMessageFactory.create(frame, false, 0).isValid());
    }

    @Test
    void proVoiceFrameWithTheVoiceMarkerIsAVoiceMessage()
    {
        FrameMessage voice = EDACSMessageFactory.createProVoice(EDACSTestFrames.proVoice(0x2175,
            VoiceMessage.CLEAR_INITIALIZATION_VECTOR), 0x2175, 0);
        assertInstanceOf(VoiceMessage.class, voice);
        assertEquals(EDACSMessageType.PROVOICE_VOICE, voice.getMessageType());
        assertEquals(0x2175, voice.getMarker());
        assertEquals(VoiceMessage.CLEAR_INITIALIZATION_VECTOR, voice.getInitializationVector());

        //The signalling frames that start a transmission carry another value, 0xAA55 on one live system
        FrameMessage signalling = EDACSMessageFactory.createProVoice(EDACSTestFrames.proVoice(0xAA55, 0),
            0x2175, 0);
        assertInstanceOf(SignallingMessage.class, signalling);
        assertEquals(EDACSMessageType.PROVOICE_SIGNALLING, signalling.getMessageType());
    }

    @Test
    void voiceMarkerToleratesThreeBitErrors()
    {
        assertInstanceOf(VoiceMessage.class, EDACSMessageFactory.createProVoice(
            EDACSTestFrames.proVoice(0x2175 ^ 0x0111, 0), 0x2175, 0));
        assertInstanceOf(SignallingMessage.class, EDACSMessageFactory.createProVoice(
            EDACSTestFrames.proVoice(0x2175 ^ 0x1111, 0), 0x2175, 0));
    }

    @Test
    void everyFrameIsVoiceWithoutAVoiceMarker()
    {
        assertInstanceOf(VoiceMessage.class, EDACSMessageFactory.createProVoice(EDACSTestFrames.proVoice(0x1234, 0),
            FrameMessage.VOICE_MARKER_NONE, 0));
    }
}
