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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacMessageFactory;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import java.time.Instant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the synchronization broadcast (MAC opcode 0x70), built from TIA-102.BBAD-A 3.54 Figure 120 with
 * the fields defined in TIA-102.AABC-D 6.2.33 (VL as in 6.2.27): VL = %1 means the local time offset is valid,
 * MMU = %0 means the micro-slot count is locked to the minute rollover.
 *
 * The values are those of the Phase 1 SYNC_BCST capture in issue #2774: 2026-11-23 07:51 UTC, 1940 micro-slots,
 * IST = 1, MMU = 0, VL = 0 and a local time offset field of subtract 10 x 30 minutes.
 */
public class SynchronizationBroadcastTest
{
    private static final int OFFSET = MacMessageFactory.DEFAULT_MAC_STRUCTURE_INDEX;

    /**
     * Sets a field given by the figure's octet (1-9) and bit (7-0) of its MS bit, MS bit first.
     */
    private static void set(CorrectedBinaryMessage message, int octet, int bit, int width, int value)
    {
        int start = OFFSET + (octet - 1) * 8 + (7 - bit);

        for(int i = 0; i < width; i++)
        {
            if(((value >> (width - 1 - i)) & 1) == 1)
            {
                message.set(start + i);
            }
        }
    }

    private static SynchronizationBroadcast build(int mmu, int vl, int subtract, int halfHours)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(OFFSET + 72);
        set(message, 1, 7, 1, 0);           //B1
        set(message, 1, 6, 1, 1);           //B2
        set(message, 1, 5, 6, 0b110000);    //MCO
        set(message, 2, 5, 6, 9);           //Length
        set(message, 3, 2, 1, 1);           //IST
        set(message, 3, 1, 1, mmu);
        set(message, 4, 6, 1, vl);
        set(message, 4, 5, 1, subtract);
        set(message, 4, 4, 5, halfHours);
        set(message, 5, 7, 7, 26);          //Year
        set(message, 5, 0, 4, 11);          //Month
        set(message, 6, 4, 5, 23);          //Day
        set(message, 7, 7, 5, 7);           //Hours
        set(message, 7, 2, 6, 51);          //Minutes
        set(message, 8, 4, 13, 1940);       //Micro-slots
        return new SynchronizationBroadcast(message, OFFSET);
    }

    @Test
    public void fields()
    {
        SynchronizationBroadcast sync = build(0, 0, 1, 10);
        assertEquals(MacOpcode.PHASE1_70_SYNCHRONIZATION_BROADCAST, sync.getOpcode());
        assertEquals(2026, sync.getYear());
        assertEquals(11, sync.getMonth());
        assertEquals(23, sync.getDay());
        assertEquals(7, sync.getHours());
        assertEquals(51, sync.getMinutes());
        assertEquals(1940, sync.getMicroSlots());
        assertEquals(Instant.parse("2026-11-23T07:51:14.550Z").toEpochMilli(), sync.getSystemTime());
        assertTrue(sync.isSystemTimeNotLockedToExternalReference());
    }

    @Test
    public void localTimeOffsetIgnoredWhenVlIsZero()
    {
        SynchronizationBroadcast sync = build(0, 0, 1, 10);
        assertFalse(sync.isValidLocalTimeOffset());
        assertEquals(0, sync.getTimeZone().getRawOffset());
        assertTrue(sync.toString().contains("2026-11-23 07:51:14.550 +0000"), sync.toString());
    }

    @Test
    public void localTimeOffsetAppliedWhenVlIsOne()
    {
        SynchronizationBroadcast minusFive = build(0, 1, 1, 10);
        assertTrue(minusFive.isValidLocalTimeOffset());
        assertEquals(-5 * 3600000, minusFive.getTimeZone().getRawOffset());
        assertTrue(minusFive.toString().contains("2026-11-23 02:51:14.550 -0500"), minusFive.toString());

        SynchronizationBroadcast plusFiveThirty = build(0, 1, 0, 11);
        assertEquals(5 * 3600000 + 1800000, plusFiveThirty.getTimeZone().getRawOffset());
        assertTrue(plusFiveThirty.toString().contains("2026-11-23 13:21:14.550 +0530"), plusFiveThirty.toString());
    }

    @Test
    public void microslotMinuteRollover()
    {
        SynchronizationBroadcast locked = build(0, 0, 1, 10);
        assertTrue(locked.isMicroslotsLockedToMinuteRollover());
        assertTrue(locked.toString().contains("MICROSLOT-MINUTE ROLLOVER:LOCKED"), locked.toString());

        SynchronizationBroadcast unlocked = build(1, 0, 1, 10);
        assertFalse(unlocked.isMicroslotsLockedToMinuteRollover());
        assertTrue(unlocked.toString().contains("MICROSLOT-MINUTE ROLLOVER:UNLOCKED"), unlocked.toString());
    }
}
