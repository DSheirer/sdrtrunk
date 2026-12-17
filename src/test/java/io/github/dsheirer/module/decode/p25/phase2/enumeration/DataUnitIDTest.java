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

package io.github.dsheirer.module.decode.p25.phase2.enumeration;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.phase2.timeslot.Timeslot;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * JUnit tests for the (8,4,4) Data Unit ID decoder, TIA-102.BBAC-A 5.4.
 */
public class DataUnitIDTest
{
    private static final int[] DUID_BITS = {0, 1, 74, 75, 244, 245, 318, 319};

    @Test
    public void oneBitErrorIsCorrected()
    {
        for(DataUnitID duid: DataUnitID.VALID_VALUES)
        {
            assertEquals(duid, DataUnitID.fromEncodedValue(duid.getValueWithParity()));

            for(int bit = 0; bit < 8; bit++)
            {
                assertEquals(duid, DataUnitID.fromEncodedValue(duid.getValueWithParity() ^ (1 << bit)));
            }
        }
    }

    @Test
    public void twoBitErrorsWithoutReliabilitiesAreUnknown()
    {
        for(DataUnitID duid: DataUnitID.VALID_VALUES)
        {
            for(int a = 0; a < 8; a++)
            {
                for(int b = a + 1; b < 8; b++)
                {
                    int value = duid.getValueWithParity() ^ (1 << a) ^ (1 << b);
                    assertEquals(DataUnitID.UNKNOWN, DataUnitID.fromEncodedValue(value), "Value " + value);
                }
            }
        }
    }

    @Test
    public void twoBitErrorsOnTheLeastReliableBitsAreCorrected()
    {
        for(DataUnitID duid: DataUnitID.VALID_VALUES)
        {
            for(int a = 0; a < 8; a++)
            {
                for(int b = a + 1; b < 8; b++)
                {
                    int value = duid.getValueWithParity() ^ (0x80 >> a) ^ (0x80 >> b);
                    float[] reliabilities = new float[8];
                    Arrays.fill(reliabilities, 0.7f);
                    reliabilities[a] = 0.05f;
                    reliabilities[b] = 0.05f;
                    assertEquals(duid, DataUnitID.fromEncodedValue(value, reliabilities), "Value " + value);
                }
            }
        }
    }

    @Test
    public void twoBitErrorsWithEqualReliabilitiesAreUnknown()
    {
        float[] reliabilities = new float[8];
        Arrays.fill(reliabilities, 0.5f);
        int value = DataUnitID.UNSCRAMBLED_SACCH.getValueWithParity() ^ 0x81;
        assertEquals(DataUnitID.UNKNOWN, DataUnitID.fromEncodedValue(value, reliabilities));
    }

    @Test
    public void timeslotSoftSymbolsChooseBetweenEquallyCloseCodewords()
    {
        //SACCH-U 0xC6 received as 0x26: the first bits of dibits 0 and 37 are wrong
        int value = DataUnitID.UNSCRAMBLED_SACCH.getValueWithParity() ^ 0xA0;
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(320);

        for(int x = 0; x < 8; x++)
        {
            if((value & (0x80 >> x)) != 0)
            {
                message.set(DUID_BITS[x]);
            }
        }

        float[] softSymbols = new float[160];
        Arrays.fill(softSymbols, (float)(Math.PI / 4.0));

        //Both wrong bits are from symbols near the 0 / PI boundary that decides the first bit of a dibit
        softSymbols[0] = 0.05f;
        softSymbols[37] = (float)Math.PI - 0.05f;

        assertEquals(DataUnitID.UNKNOWN, Timeslot.getDuid(message));
        assertEquals(DataUnitID.UNSCRAMBLED_SACCH, Timeslot.getDuid(message, softSymbols));
    }

    @Test
    public void timeslotSoftSymbolsNearTheHalfPiBoundary()
    {
        //FACCH-U 0xFF received as 0xBB: the second bits of dibits 0 and 122 are wrong
        int value = DataUnitID.UNSCRAMBLED_FACCH.getValueWithParity() ^ 0x44;
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(320);

        for(int x = 0; x < 8; x++)
        {
            if((value & (0x80 >> x)) != 0)
            {
                message.set(DUID_BITS[x]);
            }
        }

        float[] softSymbols = new float[160];
        Arrays.fill(softSymbols, (float)(-3.0 * Math.PI / 4.0));

        //Both wrong bits are from symbols near the +/- PI/2 boundary that decides the second bit of a dibit, one of
        //them with an unwrapped phase beyond -PI
        softSymbols[0] = (float)(-Math.PI / 2.0) + 0.05f;
        softSymbols[122] = (float)(-Math.PI / 2.0 + 2.0 * Math.PI) - 0.05f;

        assertEquals(DataUnitID.UNKNOWN, Timeslot.getDuid(message));
        assertEquals(DataUnitID.UNSCRAMBLED_FACCH, Timeslot.getDuid(message, softSymbols));
    }
}
