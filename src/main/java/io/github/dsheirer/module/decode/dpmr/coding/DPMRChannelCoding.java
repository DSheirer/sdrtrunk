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

package io.github.dsheirer.module.decode.dpmr.coding;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * dPMR (ETSI TS 102 658) channel coding: scrambling, interleaving, shortened Hamming (12,8) and CRC.
 *
 * Coding of each protected block (clause 7): the data bits and a CRC are split into bytes, each byte is Hamming (12,8)
 * encoded, the 12-bit codewords are interleaved (column write, row read) and the result is scrambled.  The receive
 * process reverses this: descramble, deinterleave, Hamming decode and CRC check.
 *
 * Verified against a real dPMR transmission: scrambler x^9 + x^5 + 1 preset to all ones, the output bit is the register
 * MSB (S9) before the shift; CRC-7 x^7 + x^3 + 1 and CRC-8 x^8 + x^2 + x + 1 both preset to zero, MSB first.
 */
public class DPMRChannelCoding
{
    /**
     * Message (MI), header (HI) and appended data (DI) block: 72 data bits + CRC-8 = 10 Hamming codewords = 120 bits.
     */
    public static final int MESSAGE_BLOCK_LENGTH = 120;
    public static final int MESSAGE_DATA_LENGTH = 72;
    /**
     * Control channel (CCH) and Type 2/Type 3 data block: 41 data bits + CRC-7 = 6 Hamming codewords = 72 bits.
     */
    public static final int CCH_BLOCK_LENGTH = 72;
    public static final int CCH_DATA_LENGTH = 41;
    /**
     * End frame and SYScast block: 17 data bits + CRC-7 = 3 Hamming codewords = 36 bits (transmitted twice).
     */
    public static final int SHORT_BLOCK_LENGTH = 36;
    public static final int SHORT_DATA_LENGTH = 17;
    private static final int SCRAMBLE_SEQUENCE_LENGTH = 2048;
    private static final boolean[] SCRAMBLE_SEQUENCE = new boolean[SCRAMBLE_SEQUENCE_LENGTH];
    //Hamming (12,8) parity contribution of each data bit (X7 .. X0), from the generator matrix (table 7.2)
    private static final int[] HAMMING_PARITY = {0xE, 0x7, 0xA, 0x5, 0xB, 0xC, 0x6, 0x3};
    //Syndrome to error bit position (bit 11 = X7 ... bit 0 = C0), or -1 for an uncorrectable syndrome.
    private static final int[] HAMMING_SYNDROME_POSITION = new int[16];
    private static final int CRC7_POLYNOMIAL = 0x09;
    private static final int CRC8_POLYNOMIAL = 0x07;

    static
    {
        //Scrambler: x^9 + x^5 + 1, preset to all ones
        int register = 0x1FF;

        for(int x = 0; x < SCRAMBLE_SEQUENCE_LENGTH; x++)
        {
            int s9 = (register >> 8) & 1;
            int s5 = (register >> 4) & 1;
            SCRAMBLE_SEQUENCE[x] = s9 == 1;
            register = ((register << 1) | (s9 ^ s5)) & 0x1FF;
        }

        java.util.Arrays.fill(HAMMING_SYNDROME_POSITION, -1);

        for(int x = 0; x < 8; x++)
        {
            HAMMING_SYNDROME_POSITION[HAMMING_PARITY[x]] = 11 - x;
        }

        for(int x = 0; x < 4; x++)
        {
            HAMMING_SYNDROME_POSITION[1 << x] = x;
        }
    }

    private DPMRChannelCoding()
    {
        //Static utility class
    }

    /**
     * Descrambles the bits in place.
     * @param message containing the bits
     * @param offset of the first bit to descramble
     * @param length of the bit run to descramble
     * @param sequenceOffset index into the scrambling sequence for the first bit
     */
    public static void descramble(BinaryMessage message, int offset, int length, int sequenceOffset)
    {
        for(int x = 0; x < length; x++)
        {
            if(SCRAMBLE_SEQUENCE[sequenceOffset + x])
            {
                message.flip(offset + x);
            }
        }
    }

    /**
     * Deinterleaves a block that was interleaved with a 12 row matrix (clause 7.4): the transmitter writes the 12-bit
     * codewords down the columns and reads the matrix out across the rows.
     * @param message containing the received (descrambled) block
     * @param offset of the block
     * @param columns of the interleave matrix (6 for TCH/CCH blocks, 10 for MI/HI blocks)
     * @return deinterleaved block (12 x columns bits)
     */
    public static CorrectedBinaryMessage deinterleave(BinaryMessage message, int offset, int columns)
    {
        int length = 12 * columns;
        CorrectedBinaryMessage deinterleaved = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(message.get(offset + x))
            {
                deinterleaved.set((x % columns) * 12 + (x / columns));
            }
        }

        return deinterleaved;
    }

    /**
     * Encodes a byte with the shortened Hamming (12,8) code.
     * @param value byte to encode
     * @return 12-bit codeword: data bits X7 - X0 followed by parity C3 - C0.
     */
    public static int hammingEncode(int value)
    {
        int parity = 0;

        for(int x = 0; x < 8; x++)
        {
            if(((value >> (7 - x)) & 1) == 1)
            {
                parity ^= HAMMING_PARITY[x];
            }
        }

        return ((value & 0xFF) << 4) | parity;
    }

    /**
     * Decodes the Hamming (12,8) codewords in the block, correcting single bit errors.
     * @param block containing the codewords
     * @param codewords count of 12-bit codewords
     * @return decoded data bytes (8 bits per codeword) with the corrected bit count, or with the corrected bit count
     * set to -1 when one or more codewords had an uncorrectable error.
     */
    public static CorrectedBinaryMessage hammingDecode(BinaryMessage block, int offset, int codewords)
    {
        CorrectedBinaryMessage decoded = new CorrectedBinaryMessage(codewords * 8);
        int corrected = 0;
        boolean uncorrectable = false;

        for(int x = 0; x < codewords; x++)
        {
            int codeword = block.getInt(offset + x * 12, offset + x * 12 + 11);
            int syndrome = (hammingEncode(codeword >> 4) ^ codeword) & 0xF;

            if(syndrome != 0)
            {
                int position = HAMMING_SYNDROME_POSITION[syndrome];

                if(position >= 0)
                {
                    codeword ^= (1 << position);
                    corrected++;
                }
                else
                {
                    uncorrectable = true;
                }
            }

            decoded.load(x * 8, 8, codeword >> 4);
        }

        decoded.setCorrectedBitCount(uncorrectable ? -1 : corrected);
        return decoded;
    }

    /**
     * Calculates the CRC over the bits.
     * @param message containing the bits
     * @param length of the bit run starting at bit 0
     * @param polynomial of the CRC without the leading term
     * @param width of the CRC in bits
     * @return CRC value
     */
    private static int crc(BinaryMessage message, int length, int polynomial, int width)
    {
        int register = 0;
        int mask = (1 << width) - 1;

        for(int x = 0; x < length; x++)
        {
            int feedback = ((register >> (width - 1)) & 1) ^ (message.get(x) ? 1 : 0);
            register = (register << 1) & mask;

            if(feedback == 1)
            {
                register ^= polynomial;
            }
        }

        return register;
    }

    /**
     * CRC-7 (x^7 + x^3 + 1) of the data bits.
     */
    public static int crc7(BinaryMessage message, int length)
    {
        return crc(message, length, CRC7_POLYNOMIAL, 7);
    }

    /**
     * CRC-8 (x^8 + x^2 + x + 1) of the data bits.
     */
    public static int crc8(BinaryMessage message, int length)
    {
        return crc(message, length, CRC8_POLYNOMIAL, 8);
    }

    /**
     * Decodes a 120-bit message information (MI), header information (HI) or appended data (DI) block.
     * @param frame containing the received block
     * @param offset of the block in the frame
     * @return 72 data bits with the corrected bit count, or null if the block fails error detection.
     */
    public static CorrectedBinaryMessage decodeMessageBlock(BinaryMessage frame, int offset)
    {
        BinaryMessage copy = frame.getSubMessage(offset, offset + MESSAGE_BLOCK_LENGTH);
        descramble(copy, 0, MESSAGE_BLOCK_LENGTH, 0);
        CorrectedBinaryMessage decoded = hammingDecode(deinterleave(copy, 0, 10), 0, 10);

        if(decoded.getCorrectedBitCount() < 0 || crc8(decoded, MESSAGE_DATA_LENGTH) !=
            decoded.getInt(MESSAGE_DATA_LENGTH, MESSAGE_DATA_LENGTH + 7))
        {
            return null;
        }

        return trim(decoded, MESSAGE_DATA_LENGTH);
    }

    /**
     * Decodes a 72-bit control channel (CCH), packet parameter (PAR) or Type 2 data block.
     * @param frame containing the received block
     * @param offset of the block in the frame
     * @param scrambleOffset index into the scrambling sequence for the first bit of the block
     * @return 41 data bits with the corrected bit count, or null if the block fails error detection.
     */
    public static CorrectedBinaryMessage decodeControlBlock(BinaryMessage frame, int offset, int scrambleOffset)
    {
        BinaryMessage copy = frame.getSubMessage(offset, offset + CCH_BLOCK_LENGTH);
        descramble(copy, 0, CCH_BLOCK_LENGTH, scrambleOffset);
        CorrectedBinaryMessage decoded = hammingDecode(deinterleave(copy, 0, 6), 0, 6);

        if(decoded.getCorrectedBitCount() < 0 || crc7(decoded, CCH_DATA_LENGTH) !=
            decoded.getInt(CCH_DATA_LENGTH, CCH_DATA_LENGTH + 6))
        {
            return null;
        }

        return trim(decoded, CCH_DATA_LENGTH);
    }

    /**
     * Decodes a 36-bit end frame or SYScast block.
     * @param block containing the (descrambled and deinterleaved) Hamming codewords
     * @param offset of the codewords
     * @return 17 data bits with the corrected bit count, or null if the block fails error detection.
     */
    public static CorrectedBinaryMessage decodeShortBlock(BinaryMessage block, int offset)
    {
        CorrectedBinaryMessage decoded = hammingDecode(block, offset, 3);

        if(decoded.getCorrectedBitCount() < 0 || crc7(decoded, SHORT_DATA_LENGTH) !=
            decoded.getInt(SHORT_DATA_LENGTH, SHORT_DATA_LENGTH + 6))
        {
            return null;
        }

        return trim(decoded, SHORT_DATA_LENGTH);
    }

    /**
     * Decodes the 72-bit end frame data: two copies of the 36-bit block.  Each copy is tried with the scrambling
     * sequence continuing across both copies (observed on air) and restarted for the second copy (clause 11.6).
     * @param frame containing the received end data
     * @param offset of the end data in the frame
     * @return 17 data bits or null if neither copy passes error detection.
     */
    public static CorrectedBinaryMessage decodeEndBlock(BinaryMessage frame, int offset)
    {
        for(int scrambleOffset : new int[]{0, SHORT_BLOCK_LENGTH})
        {
            for(int copy = 0; copy < 2; copy++)
            {
                int start = offset + copy * SHORT_BLOCK_LENGTH;
                BinaryMessage block = frame.getSubMessage(start, start + SHORT_BLOCK_LENGTH);
                descramble(block, 0, SHORT_BLOCK_LENGTH, copy == 0 ? 0 : scrambleOffset);
                CorrectedBinaryMessage decoded = decodeShortBlock(block, 0);

                if(decoded != null)
                {
                    return decoded;
                }
            }
        }

        return null;
    }

    /**
     * Decodes one of the three 72-bit SYScast blocks of a 216-bit SYScast frame.  The block holds two interleaved copies
     * of the 36-bit codewords and the scrambling sequence runs across all three blocks.
     * @param frame containing the received SYScast frame
     * @param offset of the SYScast frame
     * @param index of the SYScast block (0 - 2)
     * @return 17 data bits or null if neither copy passes error detection.
     */
    public static CorrectedBinaryMessage decodeSysCastBlock(BinaryMessage frame, int offset, int index)
    {
        int start = offset + index * CCH_BLOCK_LENGTH;
        BinaryMessage copy = frame.getSubMessage(start, start + CCH_BLOCK_LENGTH);
        descramble(copy, 0, CCH_BLOCK_LENGTH, index * CCH_BLOCK_LENGTH);
        CorrectedBinaryMessage deinterleaved = deinterleave(copy, 0, 6);
        CorrectedBinaryMessage decoded = decodeShortBlock(deinterleaved, 0);
        return decoded != null ? decoded : decodeShortBlock(deinterleaved, SHORT_BLOCK_LENGTH);
    }

    /**
     * Copies the leading data bits into a new message, carrying over the corrected bit count.
     */
    private static CorrectedBinaryMessage trim(CorrectedBinaryMessage message, int length)
    {
        CorrectedBinaryMessage trimmed = new CorrectedBinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(message.get(x))
            {
                trimmed.set(x);
            }
        }

        trimmed.setCorrectedBitCount(message.getCorrectedBitCount());
        return trimmed;
    }
}
