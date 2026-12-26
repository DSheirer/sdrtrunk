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

package io.github.dsheirer.module.decode.squelch.dcs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import org.junit.jupiter.api.Test;

/**
 * Tests the DCS code values against the Golay (23,12) codewords
 */
public class DCSCodeTest
{
    private static final int MASK = 0x7FFFFF;

    /**
     * Golay (23,12) codeword for the 3-digit octal code: 9 code bits plus 100 in the 12 data bits, then the 11 parity
     * bits from generator polynomial 0xC75.
     */
    private static int codeword(int code)
    {
        int data = code | 0x800;
        int remainder = data << 11;

        for(int bit = 22; bit >= 11; bit--)
        {
            if((remainder & (1 << bit)) != 0)
            {
                remainder ^= 0xC75 << (bit - 11);
            }
        }

        return data | (remainder << 12);
    }

    private static int reverse23(int value)
    {
        return Integer.reverse(value) >>> 9;
    }

    private static int octal(DCSCode code)
    {
        return Integer.parseInt(code.name().substring(1), 8);
    }

    @Test
    void normalCodeValuesAreTheBitReversedCodewords()
    {
        for(DCSCode code: DCSCode.STANDARD_CODES)
        {
            assertEquals(reverse23(codeword(octal(code))), code.getValue(), code.name());
        }
    }

    @Test
    void invertedCodeValuesAreTheComplementOfTheNormalCode()
    {
        for(DCSCode code: DCSCode.INVERTED_CODES)
        {
            DCSCode normal = DCSCode.valueOf("N" + code.name().substring(1));
            assertEquals(~normal.getValue() & MASK, code.getValue(), code.name());
        }
    }

    @Test
    void everyCodeIsReceivedAsANormalCode()
    {
        for(DCSCode code: EnumSet.range(DCSCode.I023, DCSCode.N754))
        {
            assertTrue(code.getEquivalentCodes().stream().anyMatch(c -> DCSCode.hasValue(c.getValue())), code.name());
        }
    }

    @Test
    void equivalentCodes()
    {
        assertEquals(EnumSet.of(DCSCode.I023, DCSCode.N047), DCSCode.I023.getEquivalentCodes());
        assertEquals(EnumSet.of(DCSCode.I023, DCSCode.N047), DCSCode.N047.getEquivalentCodes());
        assertEquals(EnumSet.of(DCSCode.N526, DCSCode.N645, DCSCode.I325), DCSCode.N645.getEquivalentCodes());
        assertEquals(EnumSet.of(DCSCode.N023, DCSCode.I047), DCSCode.N023.getEquivalentCodes());
    }
}
