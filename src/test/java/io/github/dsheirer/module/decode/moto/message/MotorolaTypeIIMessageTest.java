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

package io.github.dsheirer.module.decode.moto.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.type.CallType;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import org.junit.jupiter.api.Test;

/**
 * Tests the fields that each message class parses from its words.  The field layouts are those of OP25
 * tk_smartnet.py.  Each test uses different values in each word, so that a field read from the wrong word fails.
 */
class MotorolaTypeIIMessageTest
{
    private static final int RADIO = 0xD94F;
    private static final int OTHER_RADIO = 0xC359;
    private static final int TALKGROUP = 0x81B0;

    private static OutboundSignallingWord word(int address, boolean group, int command)
    {
        return Words.word(address, group, command);
    }

    @Test
    void oneWordMessages()
    {
        SystemId systemId = new SystemId(0L, word(0x0D14, false, 0x32B));
        assertEquals(0x0D14, systemId.getSystem());
        assertEquals(MotorolaTypeIIMessageType.SYSTEM_ID, systemId.getMessageType());
        assertEquals("SYSTEM ID SYSTEM:0D14", systemId.toString());

        //The site is sent counting from 0
        assertEquals(1, new AutomaticMultipleSiteSelect(0L, word(0, true, 0x360)).getSite());
        assertEquals(5, new AutomaticMultipleSiteSelect(0L, word(0, true, 0x364)).getSite());
        assertEquals(64, new AutomaticMultipleSiteSelect(0L, word(0, true, 0x39F)).getSite());

        assertEquals(142, new ControlChannelBroadcast(0L, word(0x1FD4, false, 0x08E)).getChannelNumber());

        Roaming roaming = new Roaming(0L, word(RADIO, false, 0x32C));
        assertEquals(RADIO, roaming.getRadio().getValue());
        assertEquals(Role.FROM, roaming.getRadio().getRole());
        assertEquals(Role.FROM, new InterconnectReject(0L, word(RADIO, false, 0x324)).getRadio().getRole());
        assertEquals(Role.TO, new SendAffiliationRequest(0L, word(RADIO, true, 0x32A)).getRadio().getRole());

        Diagnostic diagnostic = new Diagnostic(0L, word(0x8A31, true, 0x3A0));
        assertEquals(0x8, diagnostic.getOpcode());
        assertEquals(0xA31, diagnostic.getData());
    }

    @Test
    void statusUpdates()
    {
        //Opcode 1 with connect tone index 4, received from a control channel
        NetworkStatus network = new NetworkStatus(0L, word(0x3080, true, 0x3BF));
        assertEquals(1, network.getOpcode());
        assertEquals(0x1080, network.getData());
        assertTrue(network.hasConnectTone());
        assertEquals(97.3, network.getConnectTone());
        assertEquals(MotorolaTypeIIMessageType.NETWORK_STATUS, network.getMessageType());

        SystemStatus system = new SystemStatus(0L, word(0x5B40, true, 0x3C0));
        assertEquals(2, system.getOpcode());
        assertEquals(0x1B40, system.getData());
        assertFalse(system.hasConnectTone());
        assertEquals(MotorolaTypeIIMessageType.SYSTEM_STATUS, system.getMessageType());

        //Each connect tone index
        double[] tones = {105.88, 76.60, 83.72, 90.00, 97.30, 116.13, 128.57, 138.46};

        for(int index = 0; index < tones.length; index++)
        {
            assertEquals(tones[index], new SystemStatus(0L, word(0x2000 | (index << 5), true, 0x3C0)).getConnectTone());
        }
    }

    @Test
    void busyQueued()
    {
        GroupBusyQueued one = new GroupBusyQueued(0L, word(TALKGROUP | 2, true, 0x300));
        assertFalse(one.hasSource());
        assertNull(one.getSource());
        assertEquals(TALKGROUP, one.getTalkgroup().getValue());
        assertEquals(1, one.getIdentifiers().size());

        GroupBusyQueued two = new GroupBusyQueued(0L, word(RADIO, true, 0x308), word(TALKGROUP, true, 0x300));
        assertTrue(two.hasSource());
        assertEquals(RADIO, two.getSource().getValue());
        assertEquals(TALKGROUP, two.getTalkgroup().getValue());
        assertEquals(MotorolaTypeIIMessageType.GROUP_BUSY_QUEUED, two.getMessageType());

        EmergencyBusyQueued emergency = new EmergencyBusyQueued(0L, word(RADIO, true, 0x308),
            word(TALKGROUP, true, 0x303));
        assertEquals(MotorolaTypeIIMessageType.EMERGENCY_BUSY_QUEUED, emergency.getMessageType());
        assertEquals(RADIO, emergency.getSource().getValue());

        //The first word is the calling radio, unlike the other radio to radio messages
        PrivateCallBusyQueued privateCall = new PrivateCallBusyQueued(0L, word(RADIO, false, 0x308),
            word(OTHER_RADIO, false, 0x302));
        assertEquals(RADIO, privateCall.getRadio().getValue());
        assertEquals(Role.FROM, privateCall.getRadio().getRole());
        assertEquals(OTHER_RADIO, privateCall.getTarget().getValue());
        assertEquals(Role.TO, privateCall.getTarget().getRole());
    }

    @Test
    void radioToRadioMessages()
    {
        //The first word is the called radio and the second word is the calling radio
        CallAlert alert = new CallAlert(0L, word(RADIO, false, 0x308), word(OTHER_RADIO, false, 0x319));
        assertEquals(RADIO, alert.getRadio().getValue());
        assertEquals(Role.TO, alert.getRadio().getRole());
        assertEquals(OTHER_RADIO, alert.getSource().getValue());
        assertEquals(Role.FROM, alert.getSource().getRole());
        assertEquals("CALL ALERT FM:" + OTHER_RADIO + " TO:" + RADIO, alert.toString());

        CallAlertAcknowledge acknowledge = new CallAlertAcknowledge(0L, word(RADIO, false, 0x308),
            word(OTHER_RADIO, false, 0x31A));
        assertEquals(MotorolaTypeIIMessageType.CALL_ALERT_ACKNOWLEDGE, acknowledge.getMessageType());
        assertEquals(OTHER_RADIO, acknowledge.getSource().getValue());

        PrivateCallRing clear = new PrivateCallRing(0L, word(RADIO, false, 0x308), word(OTHER_RADIO, false, 0x317));
        assertFalse(clear.isDigital());
        assertFalse(clear.isEncrypted());
        assertFalse(clear.isAcknowledge());

        PrivateCallRing encrypted = new PrivateCallRing(0L, word(RADIO, false, 0x321), word(OTHER_RADIO, false, 0x315));
        assertTrue(encrypted.isDigital());
        assertTrue(encrypted.isEncrypted());
        assertTrue(new PrivateCallRing(0L, word(RADIO, false, 0x308), word(OTHER_RADIO, false, 0x318)).isAcknowledge());

        DigitalPrivateCall call = new DigitalPrivateCall(0L, word(RADIO, false, 0x321), word(OTHER_RADIO, false, 0x0E4));
        assertTrue(call.isDigital());
        assertEquals(RADIO, call.getTarget().getValue());
        assertEquals(OTHER_RADIO, call.getSource().getValue());
        assertEquals(228, call.getChannelNumber());

        InterconnectCall interconnect = new InterconnectCall(0L, word(0, false, 0x308), word(RADIO, false, 0x0E4));
        assertEquals(RADIO, interconnect.getRadio().getValue());
        assertEquals(228, interconnect.getChannelNumber());
        assertFalse(interconnect.isDigital());
    }

    @Test
    void radioAndTalkgroupMessages()
    {
        //The low four bits of the second address are not part of the talkgroup
        DynamicRegroup regroup = new DynamicRegroup(0L, word(RADIO, false, 0x308), word(TALKGROUP, false, 0x30A));
        assertEquals(RADIO, regroup.getRadio().getValue());
        assertEquals(TALKGROUP, regroup.getTalkgroup().getValue());

        EmergencyPushToTalk emergency = new EmergencyPushToTalk(0L, word(RADIO, true, 0x308),
            word(TALKGROUP | 2, true, 0x32E));
        assertEquals(RADIO, emergency.getRadio().getValue());
        assertEquals(TALKGROUP, emergency.getTalkgroup().getValue());

        //Message numbers and status numbers are sent counting from 0
        PredefinedMessage message = new PredefinedMessage(0L, word(RADIO, false, 0x308),
            word(TALKGROUP | 0xF, false, 0x311));
        assertEquals(16, message.getMessageNumber());
        assertEquals(TALKGROUP, message.getTalkgroup().getValue());
        assertEquals(MotorolaTypeIIMessageType.PREDEFINED_MESSAGE, message.getMessageType());
        assertEquals(1, new PredefinedMessage(0L, word(RADIO, false, 0x308),
            word(TALKGROUP, false, 0x311)).getMessageNumber());

        Status status = new Status(0L, word(RADIO, false, 0x308), word(TALKGROUP | 3, false, 0x30D));
        assertEquals(3, status.getOpcode());
        assertFalse(status.isEmergencyAlarm());
        assertTrue(status.toString().endsWith("STATUS:4"));
        assertTrue(new Status(0L, word(RADIO, false, 0x308), word(TALKGROUP | 8, false, 0x30D)).isEmergencyAlarm());
        assertTrue(new Status(0L, word(RADIO, false, 0x308), word(TALKGROUP | 0xA, false, 0x30D)).toString()
            .endsWith("DYNAMIC REGROUP ACKNOWLEDGE"));

        StatusAcknowledge acknowledge = new StatusAcknowledge(0L, word(RADIO, false, 0x308),
            word(0x26E7, false, 0x30B));
        assertEquals(8, acknowledge.getStatus());
        assertEquals(RADIO, acknowledge.getRadio().getValue());
        assertEquals(1, new StatusAcknowledge(0L, word(RADIO, false, 0x308), word(0x26E0, false, 0x30B)).getStatus());

        OmniLinkTrespass trespass = new OmniLinkTrespass(0L, word(RADIO, false, 0x308), word(0x0D14, false, 0x31B));
        assertEquals(RADIO, trespass.getRadio().getValue());
        assertEquals(0x0D14, trespass.getSystem());
    }

    @Test
    void patchGroupAndMemberComeFromDifferentWords()
    {
        //Talkgroup 33200 is a member of patch group 39152.  The patch group is in the low 12 bits of the second word.
        Patch patch = new Patch(0L, word(TALKGROUP | 3, true, 0x308), word(0x198F, true, 0x340));
        assertEquals(39152, patch.getPatchGroup().getValue());
        assertEquals(33200, patch.getMemberTalkgroup());
        assertEquals(CallType.PATCH, patch.getCallType());
        assertEquals("PATCH GROUP:39152 MEMBER:33200", patch.toString());

        Patch multiselect = new Patch(0L, word(TALKGROUP | 7, true, 0x308), word(0x198F, true, 0x340));
        assertEquals(CallType.MULTISELECT, multiselect.getCallType());

        assertEquals(33200, new PatchCancel(0L, word(TALKGROUP | 3, true, 0x308),
            word(0x2021, true, 0x30B)).getPatchGroup().getValue());
    }

    @Test
    void dateTime()
    {
        //2026-11-30, a Monday, 23:59
        int date = ((2026 - 2000) << 9) | (11 << 5) | 30;
        int time = (1 << 13) | (23 << 8) | 59;
        DateTime dateTime = new DateTime(0L, word(date, true, 0x308), word(time, true, 0x322));
        assertEquals(2026, dateTime.getYear());
        assertEquals(11, dateTime.getMonth());
        assertEquals(30, dateTime.getDay());
        assertEquals(1, dateTime.getDayOfWeek());
        assertEquals(23, dateTime.getHour());
        assertEquals(59, dateTime.getMinute());
        assertEquals("DATE TIME 2026-11-30 23:59", dateTime.toString());
    }

    @Test
    void controlChannels()
    {
        //System ID in the first word, channel number in the low 10 bits of the second
        AlternateControlChannel alternate = new AlternateControlChannel(0L, word(0x0D14, true, 0x308),
            word(0x6000 | 181, false, 0x30B));
        assertEquals(0x0D14, alternate.getSystem());
        assertEquals(181, alternate.getChannelNumber());
        assertFalse(alternate.isAdjacentSite());
        assertTrue(new AlternateControlChannel(0L, word(0x0D14, true, 0x308),
            word(0x6000 | 181, true, 0x30B)).isAdjacentSite());

        //Site 5 (sent as 4), band 5, features 0x1C, received from a control channel
        SystemInformation information = new SystemInformation(0L, word(0x0D14, true, 0x308),
            word((4 << 10) | (5 << 7) | 0x1C, true, 0x320), word(0x6000 | 202, false, 0x30B));
        assertEquals(5, information.getSite());
        assertEquals(5, information.getBand());
        assertEquals(0x1C, information.getFeatures());
        assertEquals(202, information.getChannelNumber());
        assertFalse(information.isAdjacentSite());
    }
}
