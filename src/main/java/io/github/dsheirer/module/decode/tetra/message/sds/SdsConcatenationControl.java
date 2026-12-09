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


package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;

/**
 * Concatenation control information elements (EN 300 392-2 clause 29.5.14.11.1): PDU type (3 bits, 0 = transfer),
 * reference type (1 bit), reference extension (8 bits, when the reference type is 1), short reference (4 bits),
 * number of parts (8 bits) and sequence number of the part (8 bits).
 */
public record SdsConcatenationControl(int reference, int partCount, int partNumber, int length)
{
    private static final IntField PDU_TYPE = IntField.range(0, 2);
    private static final int REFERENCE_TYPE = 3;
    private static final IntField REFERENCE_EXTENSION = IntField.range(4, 11);
    private static final IntField FOUR = IntField.range(0, 3);
    private static final IntField EIGHT = IntField.range(0, 7);

    /**
     * Parses the concatenation control at the index
     * @return control or null if it's too short, not a transfer or the part numbering is invalid
     */
    public static SdsConcatenationControl parse(CorrectedBinaryMessage message, int start)
    {
        if(start + 24 > message.size() || message.getInt(PDU_TYPE, start) != 0)
        {
            return null;
        }

        boolean extended = message.get(start + REFERENCE_TYPE);
        int pointer = start + 4;
        int reference = 0;

        if(extended)
        {
            if(start + 32 > message.size())
            {
                return null;
            }

            reference = message.getInt(REFERENCE_EXTENSION, start) << 4;
            pointer += 8;
        }

        reference |= message.getInt(FOUR, pointer);
        pointer += 4;
        int parts = message.getInt(EIGHT, pointer);
        int number = message.getInt(EIGHT, pointer + 8);
        pointer += 16;

        if(parts < 1 || number < 1 || number > parts)
        {
            return null;
        }

        return new SdsConcatenationControl(reference, parts, number, pointer - start);
    }
}
