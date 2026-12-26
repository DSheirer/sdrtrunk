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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.Bandplan;
import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.module.decode.moto.type.ExtendedFunctionType;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the assembly of outbound signalling words into messages.  The words of the first tests are words received
 * from a control channel.
 */
class MotorolaTypeIIMessageFactoryTest
{
    private static final Bandplan BANDPLAN = new Bandplan(BandplanType.EIGHT_HUNDRED_REBANDED, 0, 0, 0);
    private static final OutboundSignallingWord IDLE = Words.word(0x1234, false, 0x2F8);
    private static final OutboundSignallingWord STATUS = Words.word(0x5B40, true, 0x3C0);
    private static final OutboundSignallingWord MISSED = OutboundSignallingWord.MISSED;

    /**
     * Adds the words to a queue one at a time, as the decoder does, then enough idle words to process them all.
     */
    private static List<MotorolaTypeIIMessage> assemble(OutboundSignallingWord... words)
    {
        OswQueue queue = new OswQueue();
        List<MotorolaTypeIIMessage> messages = new ArrayList<>();
        List<OutboundSignallingWord> all = new ArrayList<>(List.of(words));

        for(int x = 0; x < MotorolaTypeIIMessageFactory.WORDS_REQUIRED; x++)
        {
            all.add(IDLE);
        }

        for(OutboundSignallingWord word : all)
        {
            queue.add(word);
            MotorolaTypeIIMessage message = MotorolaTypeIIMessageFactory.create(queue, BANDPLAN, 0L);

            if(message != null)
            {
                messages.add(message);
            }
        }

        return messages;
    }

    private static List<MotorolaTypeIIMessageType> types(List<MotorolaTypeIIMessage> messages)
    {
        return messages.stream().map(MotorolaTypeIIMessage::getMessageType).toList();
    }

    @Test
    void analogGroupGrant()
    {
        List<MotorolaTypeIIMessage> messages = assemble(Words.word(0x9B19, true, 0x308), Words.word(0x98F3, true, 0x0E4));
        assertEquals(1, messages.size());
        AnalogGroupGrant grant = assertInstanceOf(AnalogGroupGrant.class, messages.get(0));
        assertEquals(39705, grant.getSource().getValue());
        assertEquals(39152, grant.getTalkgroup().getValue());
        assertEquals(228, grant.getChannelNumber());
        assertEquals("PATCH", grant.getCallOptions());
        assertFalse(grant.isEncrypted());
        assertFalse(grant.isDigital());
        assertEquals(2, grant.getIdentifiers().size());
        assertEquals("ANALOG GROUP GRANT FM:39705 TO:39152 CHAN:228 PATCH", grant.toString());
    }

    @Test
    void groupUpdate()
    {
        GroupUpdate update = assertInstanceOf(GroupUpdate.class, assemble(Words.word(0x81B0, true, 0x0EE)).get(0));
        assertEquals(33200, update.getTalkgroup().getValue());
        assertEquals(238, update.getChannelNumber());
        assertEquals("", update.getCallOptions());
    }

    @Test
    void statusBitsAreNotPartOfTheTalkgroup()
    {
        for(int status = 0; status <= 0xF; status++)
        {
            GroupUpdate update = assertInstanceOf(GroupUpdate.class,
                assemble(Words.word(0x81B0 | status, true, 0x0EE)).get(0));
            assertEquals(33200, update.getTalkgroup().getValue(), "status " + status);
            assertEquals(status >= 8, update.isEncrypted());
        }
    }

    @Test
    void callOptionsDescribeTheStatusBits()
    {
        assertEquals("", options(0));
        assertEquals("EMERGENCY", options(2));
        assertEquals("PATCH", options(3));
        assertEquals("ENCRYPTED", options(8));
        assertEquals("ENCRYPTED EMERGENCY", options(10));
    }

    private static String options(int status)
    {
        return ((GroupUpdate)assemble(Words.word(0x81B0 | status, true, 0x0EE)).get(0)).getCallOptions();
    }

    @Test
    void privateCallIsNeverFlaggedEncrypted()
    {
        //A private call is addressed to a radio, which has no status bits.  The first word is not a group.
        AnalogPrivateCall call = assertInstanceOf(AnalogPrivateCall.class,
            assemble(Words.word(0xD94F, false, 0x308), Words.word(0x81B8, false, 0x0E4)).get(0));
        assertFalse(call.isEncrypted());
        assertEquals(0xD94F, call.getTarget().getValue());
        assertEquals(0x81B8, call.getSource().getValue());
    }

    @Test
    void digitalGroupGrant()
    {
        DigitalGroupGrant grant = assertInstanceOf(DigitalGroupGrant.class,
            assemble(Words.word(0x9B19, true, 0x321), Words.word(0x81B0, true, 0x0E4)).get(0));
        assertTrue(grant.isDigital());
    }

    @Test
    void affiliation()
    {
        Affiliation affiliation = assertInstanceOf(Affiliation.class,
            assemble(Words.word(0xCF0C, false, 0x308), Words.word(0x83FC, false, 0x310)).get(0));
        assertEquals(53004, affiliation.getRadio().getValue());
        assertEquals(33776, affiliation.getTalkgroup().getValue());
    }

    @Test
    void patch()
    {
        //Received from a control channel: the patch group listed as a member of itself
        Patch patch = assertInstanceOf(Patch.class,
            assemble(Words.word(0x98F3, true, 0x308), Words.word(0x198F, true, 0x340)).get(0));
        assertEquals(39152, patch.getPatchGroup().getValue());
        assertEquals(39152, patch.getMemberTalkgroup());

        //A first word without patch or multiselect status bits is not a patch
        assertTrue(assemble(Words.word(0x98F0, true, 0x308), Words.word(0x198F, true, 0x340)).isEmpty());
    }

    @Test
    void controlChannelOfThreeWords()
    {
        List<MotorolaTypeIIMessage> messages = assemble(Words.word(0x0D14, true, 0x308),
            Words.word(0x288E, true, 0x30B), Words.word(0x1FD4, false, 0x08E));
        assertEquals(1, messages.size());
        ControlChannel controlChannel = assertInstanceOf(ControlChannel.class, messages.get(0));
        assertEquals(3, controlChannel.getWordCount());
        assertEquals(0x0D14, controlChannel.getSystem());
        assertEquals(142, controlChannel.getChannelNumber());
    }

    @Test
    void controlChannelOfTwoWords()
    {
        List<MotorolaTypeIIMessage> messages = assemble(Words.word(0x0D14, true, 0x308),
            Words.word(0x288E, true, 0x30B), STATUS);
        assertEquals(List.of(MotorolaTypeIIMessageType.CONTROL_CHANNEL, MotorolaTypeIIMessageType.SYSTEM_STATUS),
            types(messages));
        assertEquals(142, ((ControlChannel)messages.get(0)).getChannelNumber());

        ControlChannel broadcast = assertInstanceOf(ControlChannel.class,
            assemble(Words.word(0x0D14, true, 0x308), Words.word(0x1FD4, false, 0x08E)).get(0));
        assertEquals(142, broadcast.getChannelNumber());
    }

    @Test
    void systemInformation()
    {
        SystemInformation information = assertInstanceOf(SystemInformation.class,
            assemble(Words.word(0x0D14, true, 0x308), Words.word(0x569C, true, 0x320),
                Words.word(0x611A, true, 0x30B)).get(0));
        assertEquals(0x0D14, information.getSystem());
        assertEquals(22, information.getSite());
        assertEquals(282, information.getChannelNumber());
        assertTrue(information.isAdjacentSite());
    }

    @Test
    void extendedFunctions()
    {
        assertInstanceOf(Deaffiliation.class,
            assemble(Words.word(0xC359, false, 0x308), Words.word(0x261C, false, 0x30B)).get(0));
        assertInstanceOf(RadioCheck.class,
            assemble(Words.word(0x8AFE, false, 0x308), Words.word(0x261B, false, 0x30B)).get(0));
        assertInstanceOf(PatchCancel.class,
            assemble(Words.word(0x81B7, true, 0x308), Words.word(0x2021, true, 0x30B)).get(0));
        ExtendedFunction denied = assertInstanceOf(ExtendedFunction.class,
            assemble(Words.word(0xB523, false, 0x308), Words.word(0x2C4A, false, 0x30B)).get(0));
        assertEquals(ExtendedFunctionType.DENIED_FORBIDDEN_ON_SITE, denied.getExtendedFunctionType());
        assertEquals(46371, denied.getRadio().getValue());
        assertEquals(Role.FROM, denied.getRadio().getRole());
        assertEquals("EXTENDED FUNCTION FM:46371 DENIED FORBIDDEN ON SITE OPCODE:2C4A", denied.toString());

        //A command to a radio, a denial that is not listed and an opcode that is not known
        ExtendedFunction inhibit = assertInstanceOf(ExtendedFunction.class,
            assemble(Words.word(0xB523, false, 0x308), Words.word(0x8317, false, 0x30B)).get(0));
        assertEquals(Role.TO, inhibit.getRadio().getRole());
        assertEquals(ExtendedFunctionType.DENIED, ((ExtendedFunction)assemble(Words.word(0xB523, false, 0x308),
            Words.word(0x2C99, false, 0x30B)).get(0)).getExtendedFunctionType());
        assertEquals(ExtendedFunctionType.UNKNOWN, ((ExtendedFunction)assemble(Words.word(0xB523, false, 0x308),
            Words.word(0x1234, false, 0x30B)).get(0)).getExtendedFunctionType());

        //A function for a talkgroup
        GroupExtendedFunction group = assertInstanceOf(GroupExtendedFunction.class,
            assemble(Words.word(0x81B0, true, 0x308), Words.word(0x2022, true, 0x30B)).get(0));
        assertEquals(33200, group.getTalkgroup().getValue());
    }

    @Test
    void messageBeforeATwoWordMessageIsNotLost()
    {
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_STATUS, MotorolaTypeIIMessageType.ANALOG_GROUP_GRANT,
            MotorolaTypeIIMessageType.GROUP_UPDATE), types(assemble(STATUS, Words.word(0x9B19, true, 0x308),
            Words.word(0x98F3, true, 0x0E4), Words.word(0x81B0, true, 0x0EE))));
    }

    @Test
    void idleWordInsideAMessageIsRemoved()
    {
        //Between the two words of an affiliation
        assertEquals(List.of(MotorolaTypeIIMessageType.AFFILIATION), types(assemble(Words.word(0xCF0C, false, 0x308),
            IDLE, Words.word(0x83FC, false, 0x310))));

        //Between the last two words of a control channel message
        assertEquals(List.of(MotorolaTypeIIMessageType.CONTROL_CHANNEL), types(assemble(Words.word(0x0D14, true, 0x308),
            Words.word(0x288E, true, 0x30B), IDLE, Words.word(0x1FD4, false, 0x08E))));
        assertEquals(3, assemble(Words.word(0x0D14, true, 0x308), Words.word(0x288E, true, 0x30B), IDLE,
            Words.word(0x1FD4, false, 0x08E)).get(0).getWordCount());
    }

    @Test
    void twoWordIdleIsNotAMessage()
    {
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_STATUS), types(assemble(Words.word(0xCF0C, false, 0x308),
            IDLE, STATUS)));
    }

    @Test
    void messageIsNotAssembledAcrossAMissedWord()
    {
        //The channel word alone is a group update
        assertEquals(List.of(MotorolaTypeIIMessageType.GROUP_UPDATE), types(assemble(Words.word(0x9B19, true, 0x308),
            MISSED, Words.word(0x98F3, true, 0x0E4))));
    }

    @Test
    void wordsBeforeAndAfterAMissedWordAreProcessed()
    {
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_STATUS, MotorolaTypeIIMessageType.ANALOG_GROUP_GRANT,
            MotorolaTypeIIMessageType.AFFILIATION), types(assemble(STATUS, Words.word(0x9B19, true, 0x308),
            Words.word(0x98F3, true, 0x0E4), MISSED, MISSED, Words.word(0xCF0C, false, 0x308),
            Words.word(0x83FC, false, 0x310))));
    }

    @Test
    void wordThatStartsNoMessageIsDiscardedAndTheNextWordIsProcessed()
    {
        //The analog command followed by a status update is not a message.  The status update is.
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_STATUS), types(assemble(Words.word(0xCF0C, false, 0x308),
            STATUS)));
    }

    @Test
    void digitalMessages()
    {
        //A ring for a digital private call, and an idle word between its two words
        OutboundSignallingWord first = Words.word(0xD94F, false, 0x321);
        OutboundSignallingWord ring = Words.word(0xC359, false, 0x317);
        PrivateCallRing direct = assertInstanceOf(PrivateCallRing.class, assemble(first, ring).get(0));
        assertTrue(direct.isDigital());
        assertEquals(List.of(MotorolaTypeIIMessageType.PRIVATE_CALL_RING), types(assemble(first, IDLE, ring)));

        //The digital command and an idle word, with no continuation, is an idle message of two words
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_STATUS), types(assemble(first, IDLE, STATUS)));

        assertInstanceOf(DigitalPrivateCall.class,
            assemble(first, Words.word(0xC359, false, 0x0E4)).get(0));
    }

    @Test
    void interleavedTwoWordIdle()
    {
        //An idle message of two words with the first word of an affiliation between them
        assertEquals(List.of(MotorolaTypeIIMessageType.AFFILIATION), types(assemble(Words.word(0x1234, false, 0x308),
            Words.word(0xCF0C, false, 0x308), IDLE, Words.word(0x83FC, false, 0x310))));
    }

    @Test
    void oneWordMessagesByCommand()
    {
        assertEquals(List.of(MotorolaTypeIIMessageType.SYSTEM_ID, MotorolaTypeIIMessageType.AMSS,
            MotorolaTypeIIMessageType.NETWORK_STATUS, MotorolaTypeIIMessageType.ROAMING,
            MotorolaTypeIIMessageType.INTERCONNECT_REJECT, MotorolaTypeIIMessageType.SEND_AFFILIATION_REQUEST,
            MotorolaTypeIIMessageType.DIAGNOSTIC, MotorolaTypeIIMessageType.GROUP_BUSY_QUEUED,
            MotorolaTypeIIMessageType.EMERGENCY_BUSY_QUEUED, MotorolaTypeIIMessageType.CONTROL_CHANNEL_BROADCAST),
            types(assemble(Words.word(0x0D14, false, 0x32B), Words.word(0, true, 0x364),
                Words.word(0x3080, true, 0x3BF), Words.word(0xDC65, false, 0x32C), Words.word(0xDC65, false, 0x324),
                Words.word(0xDC65, true, 0x32A), Words.word(0x8A31, true, 0x3A0), Words.word(0x81B0, true, 0x300),
                Words.word(0x81B0, true, 0x303), Words.word(0x1FD4, false, 0x08E))));

        //The group flag is part of the test for some commands
        assertTrue(assemble(Words.word(0x0D14, true, 0x32B)).isEmpty(), "system ID with the group flag");
        assertTrue(assemble(Words.word(0x81B0, false, 0x300)).isEmpty(), "group busy without the group flag");
    }

    @Test
    void twoWordMessagesByCommand()
    {
        OutboundSignallingWord radio = Words.word(0xD94F, false, 0x308);
        OutboundSignallingWord group = Words.word(0xD94F, true, 0x308);
        assertInstanceOf(DynamicRegroup.class, assemble(radio, Words.word(0x81B0, false, 0x30A)).get(0));
        assertInstanceOf(Status.class, assemble(radio, Words.word(0x81B3, false, 0x30D)).get(0));
        assertInstanceOf(PredefinedMessage.class, assemble(radio, Words.word(0x81B3, false, 0x311)).get(0));
        assertInstanceOf(PrivateCallRing.class, assemble(radio, Words.word(0xC359, false, 0x315)).get(0));
        assertInstanceOf(CallAlert.class, assemble(radio, Words.word(0xC359, false, 0x319)).get(0));
        assertInstanceOf(CallAlertAcknowledge.class, assemble(radio, Words.word(0xC359, false, 0x31A)).get(0));
        assertInstanceOf(OmniLinkTrespass.class, assemble(radio, Words.word(0x0D14, false, 0x31B)).get(0));
        assertInstanceOf(StatusAcknowledge.class, assemble(radio, Words.word(0x26E3, false, 0x30B)).get(0));
        assertInstanceOf(PrivateCallBusyQueued.class, assemble(radio, Words.word(0xC359, false, 0x302)).get(0));
        assertInstanceOf(GroupBusyQueued.class, assemble(radio, Words.word(0x81B0, true, 0x300)).get(0));
        assertInstanceOf(EmergencyBusyQueued.class, assemble(radio, Words.word(0x81B0, true, 0x303)).get(0));
        assertInstanceOf(DateTime.class, assemble(group, Words.word(0x373B, true, 0x322)).get(0));
        assertInstanceOf(EmergencyPushToTalk.class, assemble(group, Words.word(0x81B2, true, 0x32E)).get(0));
        assertInstanceOf(AlternateControlChannel.class, assemble(group, Words.word(0x60B5, false, 0x30B)).get(0));
        assertInstanceOf(InterconnectCall.class,
            assemble(Words.word(0, false, 0x308), Words.word(0xD94F, false, 0x0E4)).get(0));

        //The radio messages need both words to be for a radio, and the group messages both for a group
        assertTrue(assemble(group, Words.word(0x81B0, false, 0x30A)).isEmpty());
        assertTrue(assemble(radio, Words.word(0x373B, true, 0x322)).isEmpty());
    }

    @Test
    void nothingIsProducedUntilTheQueueHoldsEnoughWords()
    {
        OswQueue queue = new OswQueue();

        for(int x = 0; x < MotorolaTypeIIMessageFactory.WORDS_REQUIRED - 1; x++)
        {
            queue.add(STATUS);
            assertNull(MotorolaTypeIIMessageFactory.create(queue, BANDPLAN, 0L));
        }

        queue.add(STATUS);
        assertInstanceOf(SystemStatus.class, MotorolaTypeIIMessageFactory.create(queue, BANDPLAN, 0L));
    }
}
