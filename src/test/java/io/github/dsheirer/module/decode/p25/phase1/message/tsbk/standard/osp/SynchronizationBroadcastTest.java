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

package io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * SYNC_BCST (opcode 0x30) checks against TIA-102.AABC-E using an over-the-air capture.
 *
 * Capture 300000042A35773E6794936D: US=0, IST=1, MMU=0, MC=0, VL=0, local time offset field = subtract 10 x 30
 * minutes, 2026-11-23 07:51 UTC, micro-slots 1940 (14.550 seconds).
 */
public class SynchronizationBroadcastTest
{
    private static final String CAPTURE = "300000042A35773E6794936D";

    private static SynchronizationBroadcast create(CorrectedBinaryMessage message)
    {
        return new SynchronizationBroadcast(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, message, 0x3C0, 0L);
    }

    private static CorrectedBinaryMessage load(String hex)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(hex.length() * 4);
        for(int x = 0; x < hex.length(); x++)
        {
            int nibble = Character.digit(hex.charAt(x), 16);
            for(int bit = 0; bit < 4; bit++)
            {
                if((nibble & (0x8 >> bit)) != 0)
                {
                    message.set(x * 4 + bit);
                }
            }
        }
        return message;
    }

    @Test
    void decodesCaptureFields()
    {
        SynchronizationBroadcast sync = create(load(CAPTURE));
        assertEquals(2026, sync.getYear());
        assertEquals(11, sync.getMonth());
        assertEquals(23, sync.getDay());
        assertEquals(7, sync.getHours());
        assertEquals(51, sync.getMinutes(), "Minutes is the 6-bit field in bits 61-66");
        assertEquals(1940, sync.getMicroSlots());
        assertEquals(Instant.parse("2026-11-23T07:51:14.550Z").toEpochMilli(), sync.getSystemTime());
        assertTrue(sync.isSystemTimeNotLockedToExternalReference());
        assertTrue(sync.isMicroslotsLockedToMinuteRollover());
        assertTrue(sync.toString().contains("MICROSLOT-MINUTE ROLLOVER:LOCKED"), sync.toString());
    }

    @Test
    void localTimeOffsetIgnoredWhenVlIsZero()
    {
        SynchronizationBroadcast sync = create(load(CAPTURE));
        assertFalse(sync.isValidLocalTimeOffset(), "VL=%0 means the local time offset field should be ignored");
        assertEquals(0, sync.getTimeZone().getRawOffset());
        assertTrue(sync.toString().contains("2026-11-23 07:51:14.550 +0000"), sync.toString());
    }

    @Test
    void localTimeOffsetAppliedWhenVlIsOne()
    {
        CorrectedBinaryMessage message = load(CAPTURE);
        message.set(SynchronizationBroadcast.LOCAL_TIME_OFFSET_VALID_FLAG);
        SynchronizationBroadcast sync = create(message);
        assertTrue(sync.isValidLocalTimeOffset());
        assertEquals(-5 * 3600000, sync.getTimeZone().getRawOffset());
        assertTrue(sync.toString().contains("2026-11-23 02:51:14.550 -0500"), sync.toString());
    }

    @Test
    void unSyncedFlag()
    {
        CorrectedBinaryMessage message = load(CAPTURE);
        assertFalse(create(message).isTdmaUnsynchronized());
        assertFalse(create(message).toString().contains("NOT SYNCHRONIZED"));
        message.set(SynchronizationBroadcast.TDMA_UNSYNCHRONIZED_FLAG);
        assertTrue(create(message).isTdmaUnsynchronized());
        assertTrue(create(message).toString().contains("TDMA CHANNELS:NOT SYNCHRONIZED"));
    }
}
