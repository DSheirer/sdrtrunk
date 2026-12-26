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

package io.github.dsheirer.module.decode.p25.phase1.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.edac.Golay18Test;
import io.github.dsheirer.edac.Golay24Test;
import io.github.dsheirer.edac.ReedSolomonTestEncoder;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import java.util.Random;

/**
 * Builds P25 Phase 1 HDU, LDU1, LDU2 and TDULC frames for unit tests (TIA-102.BAAA-B).  The data hex bits
 * are Reed-Solomon encoded and each hex bit (HDU, LDU) or pair of hex bits (TDULC) is encoded with the inner code.
 * Hex bits are in transmit order: data hex bits followed by the Reed-Solomon parity hex bits.
 */
public class P25P1TestEncoder
{
    private static final int[] HAMMING_10_CHECKSUMS = {0xE, 0xD, 0xB, 0x7, 0x3, 0xC};

    /**
     * Start of each LDU Hamming(10,6,3) word: six groups of four words, 184 bits apart (TIA-102.BAAA-B)
     */
    public static final int[] LDU_WORD_STARTS = {288, 298, 308, 318, 472, 482, 492, 502, 656, 666, 676, 686,
        840, 850, 860, 870, 1024, 1034, 1044, 1054, 1208, 1218, 1228, 1238};

    /**
     * Reed-Solomon encodes the data hex bits.
     * @param data hex bits
     * @param parity symbol count
     * @return data hex bits followed by the parity hex bits
     */
    public static int[] encodeReedSolomon(int[] data, int parity)
    {
        //The codeword holds the hex bits in reverse order: parity first, then data
        int[] message = new int[63 - parity];

        for(int x = 0; x < data.length; x++)
        {
            message[data.length - 1 - x] = data[x];
        }

        int[] codeword = ReedSolomonTestEncoder.encode(message, parity);
        int n = data.length + parity;
        int[] hexBits = new int[n];

        for(int x = 0; x < n; x++)
        {
            hexBits[x] = codeword[n - 1 - x];
        }

        return hexBits;
    }

    /**
     * Hamming(10,6,3) word: 6 data bits followed by 4 parity bits.
     */
    public static int encodeHamming10(int data)
    {
        int checksum = 0;

        for(int bit = 0; bit < 6; bit++)
        {
            if((data & (1 << (5 - bit))) != 0)
            {
                checksum ^= HAMMING_10_CHECKSUMS[bit];
            }
        }

        return (data << 4) | checksum;
    }

    /**
     * Random hex bits.
     */
    public static int[] randomHexBits(Random random, int count)
    {
        int[] hexBits = new int[count];

        for(int x = 0; x < count; x++)
        {
            hexBits[x] = random.nextInt(64);
        }

        return hexBits;
    }

    /**
     * LDU1 or LDU2 frame with the 24 hex bits in the Hamming(10,6,3) words.  The voice and low speed data bits are zero.
     */
    public static CorrectedBinaryMessage ldu(int[] hexBits)
    {
        CorrectedBinaryMessage message = create(P25P1DataUnitID.LOGICAL_LINK_DATA_UNIT_1.getMessageLength());

        for(int x = 0; x < 24; x++)
        {
            message.load(LDU_WORD_STARTS[x], 10, encodeHamming10(hexBits[x]));
        }

        return message;
    }

    /**
     * TDULC frame with the 24 hex bits in 12 Golay(24,12,8) words, two hex bits per word.
     */
    public static CorrectedBinaryMessage tdulc(int[] hexBits)
    {
        CorrectedBinaryMessage message = create(P25P1DataUnitID.TERMINATOR_DATA_UNIT_LINK_CONTROL.getMessageLength());

        for(int x = 0; x < 12; x++)
        {
            message.load(x * 24, 24, Golay24Test.encode((hexBits[x * 2] << 6) | hexBits[x * 2 + 1]));
        }

        return message;
    }

    /**
     * HDU frame with the 36 hex bits in Golay(18,6,8) words.
     */
    public static CorrectedBinaryMessage hdu(int[] hexBits)
    {
        CorrectedBinaryMessage message = create(P25P1DataUnitID.HEADER_DATA_UNIT.getMessageLength());

        for(int x = 0; x < 36; x++)
        {
            message.load(x * 18, 18, Golay18Test.encode(hexBits[x]));
        }

        return message;
    }

    private static CorrectedBinaryMessage create(int length)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(length);
        message.setSize(length);
        return message;
    }
}
