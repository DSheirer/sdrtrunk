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

package io.github.dsheirer.module.decode.p25.phase2.timeslot;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.Convolution;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.datch.DatchInboundSchedule;
import io.github.dsheirer.module.decode.p25.phase2.message.datch.DatchMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.motorola.MotorolaTDMADataHandleAssignment;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the Motorola TDMA data channel (DATCH) timeslot.
 */
public class DatchTimeslotTest
{
    //Transmitted (scrambled) timeslots from a Victoria Radio Network recording: superframe timeslots 0 and 2
    private static final int WACN = 781824;
    private static final int SYSTEM = 356;
    private static final int NAC = 353;
    private static final String CAPTURED_SCHEDULE = "880ED79EE890CC753D6238CB9280BBAF8D71D14A8F041D3A724C5E6F1A06D12E718A25C720F79A43";
    private static final String CAPTURED_SIGNALING = "90B26276128B0619EC6C92C5D51323A126E53B63A264B2F0363DA687A737122395DD9D3C2109ADD3";
    private static final IntField CRC = IntField.length16(136);

    private static BinaryMessage getScramblingSequence(int superframeTimeslot)
    {
        ScramblingSequence sequence = new ScramblingSequence();
        sequence.update(WACN, SYSTEM, NAC);
        return sequence.getTimeslotSequence(superframeTimeslot);
    }

    private static DatchTimeslot create(String hex, int superframeTimeslot)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.loadHex(hex));
        assertEquals(DataUnitID.SCRAMBLED_DATCH, Timeslot.getDuid(message));
        return new DatchTimeslot(message, getScramblingSequence(superframeTimeslot), 1, 0L);
    }

    /**
     * Encodes 17 octets as an unscrambled timeslot.  This interleaves with its own arithmetic, so that it's a check of
     * the timeslot's deinterleaver.
     */
    private static DatchTimeslot encode(String hex)
    {
        BinaryMessage octets = BinaryMessage.loadHex(hex);
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(156);

        for(int x = octets.nextSetBit(0); x >= 0; x = octets.nextSetBit(x + 1))
        {
            message.set(x);
        }

        int crc = 0;

        for(int x = 0; x < 136; x++)
        {
            boolean feedback = ((crc & 0x8000) != 0) ^ message.get(x);
            crc = (crc << 1) & 0xFFFF;
            crc ^= feedback ? 0x1021 : 0;
        }

        message.setInt(crc ^ 0xFFFF, CRC);
        CorrectedBinaryMessage encoded = Convolution.encode(message);
        CorrectedBinaryMessage timeslot = new CorrectedBinaryMessage(320);
        int pointer = 0;

        for(int column = 0; column < 18; column++)
        {
            for(int row = 0; row * 18 + column < 312; row++)
            {
                int index = row * 18 + column + 2; //DUID bits 0, 1
                index += index >= 74 ? 2 : 0; //DUID bits 74, 75
                index += index >= 244 ? 2 : 0; //DUID bits 244, 245

                if(encoded.get(pointer++))
                {
                    timeslot.set(index);
                }
            }
        }

        return new DatchTimeslot(timeslot, new BinaryMessage(320), 2, 0L);
    }

    @Test
    void capturedInboundSchedule()
    {
        DatchTimeslot timeslot = create(CAPTURED_SCHEDULE, 0);
        assertFalse(timeslot.hasMacMessages());
        DatchInboundSchedule schedule = assertInstanceOf(DatchInboundSchedule.class, timeslot.getDatchMessage());
        assertTrue(schedule.isValid());
        assertEquals(0, schedule.getMessage().getCorrectedBitCount());

        for(int x = 0; x < 10; x++)
        {
            assertEquals(0x3C, schedule.getHandle(x));
            assertTrue(schedule.isReserved(x));
        }

        assertFalse(schedule.isReserved(10));
        assertFalse(schedule.isReserved(11));
        assertEquals("TS1 DATCH-S INBOUND SCHEDULE HANDLES:3C 3C 3C 3C 3C 3C 3C 3C 3C 3C -- -- " +
                "RECEIVED:111111111001111111100001 UNK:68", schedule.toString());
    }

    @Test
    void capturedSignaling()
    {
        DatchTimeslot timeslot = create(CAPTURED_SIGNALING, 2);
        List<MacMessage> messages = timeslot.getMacMessages();
        assertEquals(1, messages.size());
        assertTrue(messages.getFirst().isValid());
        assertEquals(DataUnitID.SCRAMBLED_DATCH, messages.getFirst().getDataUnitID());
        assertEquals(MacOpcode.MOTOROLA_81_GROUP_REGROUP_ADD, messages.getFirst().getMacStructure().getOpcode());
    }

    @Test
    void handleAssignments()
    {
        List<MacMessage> messages = encode("0086900712000001869007CD00000200" + "00").getMacMessages();
        assertEquals(2, messages.size());
        MotorolaTDMADataHandleAssignment first = assertInstanceOf(MotorolaTDMADataHandleAssignment.class,
                messages.get(0).getMacStructure());
        assertEquals(0x12, first.getHandle());
        assertEquals(1, first.getTargetAddress().getValue());
        MotorolaTDMADataHandleAssignment second = assertInstanceOf(MotorolaTDMADataHandleAssignment.class,
                messages.get(1).getMacStructure());
        assertEquals(0xCD, second.getHandle());
        assertEquals(2, second.getTargetAddress().getValue());
        assertEquals("MOTOROLA TDMA DATA HANDLE ASSIGNMENT TO:2 HANDLE:CD", second.toString());
    }

    @Test
    void correctsBitErrors()
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(BinaryMessage.loadHex(CAPTURED_SCHEDULE));

        for(int x = 5; x < 320; x += 50)
        {
            message.flip(x);
        }

        DatchTimeslot timeslot = new DatchTimeslot(message, getScramblingSequence(0), 1, 0L);
        DatchMessage datchMessage = timeslot.getDatchMessage();
        assertInstanceOf(DatchInboundSchedule.class, datchMessage);
        assertEquals(7, datchMessage.getMessage().getCorrectedBitCount());
    }

    @Test
    void wrongScramblingFailsCrc()
    {
        DatchTimeslot timeslot = create(CAPTURED_SCHEDULE, 1);
        assertTrue(timeslot.getMacMessages().isEmpty());
        assertFalse(timeslot.getDatchMessage().isValid());
        assertFalse(timeslot.getDatchMessage() instanceof DatchInboundSchedule);
    }

    @Test
    void unknownMessageTypeIsValid()
    {
        DatchTimeslot timeslot = encode("0800000000000000000000000000000001");
        assertFalse(timeslot.hasMacMessages());
        assertTrue(timeslot.getDatchMessage().isValid());
        assertEquals(8, timeslot.getDatchMessage().getType());
        assertFalse(timeslot.getDatchMessage() instanceof DatchInboundSchedule);
    }
}
