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
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.edacs.EDACSTestFrames;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.standard.*;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the Standard and Networked control channel messages.  The words are made by this test from the field masks of
 * DSD-FME edacs-fme.c.  They were not captured from a live system.
 */
class EDACSStandardMessageTest
{
    private static final int MT_B = 7 << 25;
    private static final int MT_D = MT_B | (7 << 22);

    private static <T> T create(Class<T> type, int word1, int word2)
    {
        EDACSStandardMessage message = EDACSMessageFactory.createStandard(EDACSTestFrames.control(word1, word2), false, 0);
        assertTrue(message.isValid());
        assertFalse(message.toString().isEmpty());
        return assertInstanceOf(type, message);
    }

    @Test
    void groupCall()
    {
        //Logical ID 9999: the high 7 bits are in word 1 and the low 7 bits in word 2
        int source = 9999;
        int word1 = ((source >> 7) << 18) | (5 << 12) | (1 << 11) | 457;
        int word2 = (source & 0x7F) << 17;

        for(int type = 0; type < 4; type++)
        {
            StandardGroupCall message = create(StandardGroupCall.class, (type << 25) | word1, word2);
            assertEquals(type >= 2, message.isDigital());
            assertEquals(type % 2 == 1, message.isEmergency());
            assertEquals(5, message.getLcn());
            assertEquals(457, message.getGroup().getValue());
            assertEquals("03-091", message.getGroup().getAfs());
            assertEquals(source, message.getSource().getValue());
            assertEquals(Role.FROM, message.getSource().getRole());
            assertTrue(message.isTransmissionTrunked());
            assertFalse(message.isUpdate());
            assertTrue(message.hasVoiceChannel());
            assertEquals(2, message.getIdentifiers().size());
        }
    }

    @Test
    void callStatusIsNotAVoiceChannel()
    {
        assertFalse(create(StandardGroupCall.class, (29 << 12) | 457, 0).hasVoiceChannel());
        assertFalse(create(StandardGroupCall.class, 457, 0).hasVoiceChannel());
    }

    @Test
    void groupCallUpdate()
    {
        StandardGroupCallUpdate message = create(StandardGroupCallUpdate.class,
            MT_B | (3 << 22) | (1 << 20) | (17 << 15) | (1 << 13) | 457, 0);
        assertTrue(message.isDigital());
        assertFalse(message.isTransmissionTrunked());
        assertTrue(message.isEmergency());
        assertTrue(message.isUpdate());
        assertEquals(17, message.getLcn());
        assertEquals(List.of(message.getGroup()), message.getIdentifiers(), "an update does not name the radio");
        assertEquals(457, message.getGroup().getValue());
    }

    @Test
    void individualCallAndUpdate()
    {
        StandardIndividualCall update = create(StandardIndividualCall.class,
            MT_B | (3 << 22) | (3 << 20) | (17 << 15) | (1 << 14) | 12345, 9999);
        assertTrue(update.isUpdate());
        assertTrue(update.isDigital());

        StandardIndividualCall call = create(StandardIndividualCall.class, MT_B | (5 << 22) | (17 << 15) | (1 << 14) |
            12345, 9999);
        assertFalse(call.isUpdate());
        assertTrue(call.isDigital());
        assertFalse(create(StandardIndividualCall.class, MT_B | (5 << 22) | (17 << 15) | 12345, 9999).isDigital());

        for(StandardIndividualCall message : List.of(update, call))
        {
            assertEquals(17, message.getLcn());
            assertEquals(12345, message.getTarget().getValue());
            assertEquals(Role.TO, message.getTarget().getRole());
            assertEquals(9999, message.getSource().getValue());
            assertEquals(DecodeEventType.CALL_UNIT_TO_UNIT, message.getCallEventType());
            assertTrue(message.hasVoiceChannel());
        }

        StandardIndividualCall test = create(StandardIndividualCall.class, MT_B | (5 << 22) | (17 << 15), 0);
        assertTrue(test.isTestCall());
        assertFalse(test.hasVoiceChannel());
        assertTrue(test.getIdentifiers().isEmpty());
    }

    @Test
    void interconnectCall()
    {
        StandardInterconnectCall message = create(StandardInterconnectCall.class,
            MT_B | (1 << 22) | (2 << 20) | (4 << 15) | (1 << 14) | 12345, 0);
        assertTrue(message.isDigital());
        assertEquals(4, message.getLcn());
        assertEquals(12345, assertInstanceOf(EDACSRadio.class, message.getTarget()).getValue());
        assertEquals(DecodeEventType.CALL_INTERCONNECT, message.getCallEventType());

        message = create(StandardInterconnectCall.class, MT_B | (1 << 22) | (4 << 15) | 457, 0);
        assertFalse(message.isDigital());
        assertEquals(457, assertInstanceOf(EDACSStandardTalkgroup.class, message.getTarget()).getValue());
    }

    @Test
    void allCall()
    {
        //Logical ID 9999: the low 7 bits are in word 1 and the high 7 bits in word 2
        StandardAllCall message = create(StandardAllCall.class,
            MT_D | (0x0F << 17) | (6 << 12) | (1 << 11) | (1 << 10) | (9999 & 0x7F), (9999 >> 7) << 1);
        assertEquals(6, message.getLcn());
        assertTrue(message.isDigital());
        assertTrue(message.isUpdate());
        assertEquals(9999, message.getSource().getValue());
        assertEquals(EDACSTalkgroup.ALLCALL_TALKGROUP, message.getGroup().getValue());
    }

    @Test
    void dataCall()
    {
        StandardDataCall message = create(StandardDataCall.class,
            (5 << 25) | (1 << 24) | (1 << 23) | (5 << 20) | (4 << 15) | (1 << 14) | 12345, 3 << 20);
        assertTrue(message.isIndividualCall());
        assertTrue(message.isFromRadio());
        assertEquals(43, message.getPort());
        assertEquals(4, message.getLcn());
        assertEquals(12345, assertInstanceOf(EDACSRadio.class, message.getParty()).getValue());
        assertEquals(Role.FROM, message.getParty().getRole());
        assertEquals(457, assertInstanceOf(EDACSStandardTalkgroup.class,
            create(StandardDataCall.class, (5 << 25) | 457, 0).getParty()).getValue());
    }

    @Test
    void loginAndStatus()
    {
        StandardLogin login = create(StandardLogin.class, (6 << 25) | (457 << 14) | 12345, 0);
        assertEquals(457, login.getGroup().getValue());
        assertEquals(12345, login.getSource().getValue());

        StandardStatusMessage status = create(StandardStatusMessage.class, MT_B | (77 << 14) | 12345, 0);
        assertEquals(77, status.getStatus());
        assertEquals(12345, status.getRadio().getValue());
        assertEquals(Role.FROM, status.getRadio().getRole());

        StandardStatusMessage request = create(StandardStatusMessage.class, MT_B | (248 << 14) | 12345, 0);
        assertTrue(request.isStatusRequest());
        assertEquals(Role.TO, request.getRadio().getRole());
    }

    @Test
    void systemAssignedIdAndConsole()
    {
        StandardSystemAssignedId patch = create(StandardSystemAssignedId.class, MT_B | (4 << 22) | (1234 << 11) | 457, 0);
        assertEquals(1234, patch.getSystemAssignedGroup());
        assertEquals(457, patch.getGroup().getValue());

        StandardConsole console = create(StandardConsole.class, MT_B | (6 << 22) | (1 << 19) | (9 << 14) | 12345, 0);
        assertTrue(console.isDrop());
        assertEquals(9, console.getLcn());
        assertEquals(12345, console.getRadio().getValue());
    }

    @Test
    void siteId()
    {
        //Four MT-D values are all the site ID message
        for(int type = 0x08; type <= 0x0B; type++)
        {
            StandardSiteId message = create(StandardSiteId.class,
                MT_D | (type << 17) | (3 << 12) | (5 << 9) | (1 << 6) | 19, 0);
            assertEquals(3, message.getControlChannelLcn());
            assertEquals(5, message.getPriority());
            assertEquals(19, message.getSite());
            assertTrue(message.isFailsoft());
            assertFalse(message.isScat());
            assertFalse(message.isAuxiliary());
        }

        assertTrue(create(StandardSiteId.class, MT_D | (0x08 << 17) | (1 << 7), 0).isScat());
        assertTrue(create(StandardSiteId.class, MT_D | (0x08 << 17) | (1 << 5), 0).isAuxiliary());
    }

    @Test
    void adjacentSite()
    {
        StandardAdjacentSite site = create(StandardAdjacentSite.class, MT_D | (1 << 17) | (7 << 12) | (2 << 9) | (21 << 4),
            0);
        assertEquals(7, site.getControlChannelLcn());
        assertEquals(2, site.getIndex());
        assertEquals(21, site.getSite());
        assertFalse(site.isReset());
        assertTrue(create(StandardAdjacentSite.class, MT_D | (1 << 17), 0).isReset());
        assertFalse(create(StandardAdjacentSite.class, MT_D | (1 << 17) | (3 << 9), 0).isReset(), "list length");
    }

    @Test
    void dynamicRegroup()
    {
        StandardDynamicRegroup message = create(StandardDynamicRegroup.class,
            MT_D | (0x10 << 17) | (6 << 14) | 12345, (9 << 17) | (1 << 15) | (4 << 12) | 457);
        assertEquals(6, message.getFleetBits());
        assertEquals(12345, message.getTarget().getValue());
        assertEquals(9, message.getPlan());
        assertEquals(1, message.getType());
        assertEquals(5, message.getKnobPosition());
        assertEquals(457, message.getGroup().getValue());

        StandardCancelDynamicRegroup cancel = create(StandardCancelDynamicRegroup.class, MT_D | (4 << 14) | 12345, 0);
        assertEquals(5, cancel.getKnobPosition());
        assertEquals(12345, cancel.getTarget().getValue());

        StandardDynamicRegroupPlan plan = create(StandardDynamicRegroupPlan.class,
            MT_D | (4 << 17) | (1 << 16) | (0xA5 << 8) | 0x3C, 0);
        assertEquals(1, plan.getBank());
        assertEquals(0xA5, plan.getResidentPlans());
        assertEquals(0x3C, plan.getActivePlans());
    }

    @Test
    void otherSiteMessages()
    {
        StandardExtendedSiteOptions options = create(StandardExtendedSiteOptions.class,
            MT_D | (2 << 17) | (5 << 13) | 0x1234, 0);
        assertEquals(5, options.getNumber());
        assertEquals(0x1234, options.getData());

        StandardAuxiliaryControlChannel auxiliary = create(StandardAuxiliaryControlChannel.class,
            MT_D | (5 << 17) | (8 << 12) | 457, 0);
        assertEquals(8, auxiliary.getControlChannelLcn());
        assertEquals(457, auxiliary.getGroup().getValue());

        StandardInitiateTestCall test = create(StandardInitiateTestCall.class, MT_D | (6 << 17) | (8 << 12) | (9 << 7), 0);
        assertEquals(8, test.getControlChannelLcn());
        assertEquals(9, test.getWorkingChannelLcn());

        StandardUnitEnableDisable unit = create(StandardUnitEnableDisable.class, MT_D | (7 << 17) | (2 << 14) | 12345, 0);
        assertEquals(2, unit.getQualifier());
        assertEquals(12345, unit.getTarget().getValue());
    }

    @Test
    void reservedTypesAreUnknown()
    {
        create(StandardUnknownMessage.class, 4 << 25, 0);
        create(StandardUnknownMessage.class, MT_B | (2 << 22), 0);
        create(StandardUnknownMessage.class, MT_D | (0x1F << 17), 0);
    }

    @Test
    void eskMaskIsRemoved()
    {
        int mask = EDACSTestFrames.ESK_MASK;
        StandardLogin login = assertInstanceOf(StandardLogin.class, EDACSMessageFactory.createStandard(
            EDACSTestFrames.control(((6 << 25) | (457 << 14) | 12345) ^ mask, mask), true, 0));
        assertTrue(login.isValid());
        assertEquals(457, login.getGroup().getValue());
    }

    @Test
    void addressingSelectsTheMessages()
    {
        assertInstanceOf(EDACSStandardMessage.class,
            EDACSMessageFactory.create(EDACSTestFrames.control(457, 0), Addressing.STANDARD, false, 0));
        assertInstanceOf(EDACSExtendedAddressingMessage.class,
            EDACSMessageFactory.create(EDACSTestFrames.control(457, 0), Addressing.EXTENDED, false, 0));
    }
}
