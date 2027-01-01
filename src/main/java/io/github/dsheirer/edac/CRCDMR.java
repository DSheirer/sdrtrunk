/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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
package io.github.dsheirer.edac;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DMR CRC check/correction methods
 */
public class CRCDMR
{
    private final static Logger mLog = LoggerFactory.getLogger(CRCDMR.class);

    /**
     * CRC-CCITT (x^16 + x^12 + x^5 + 1) syndromes for an 80-bit message followed by its 16-bit CRC, one per bit.  Entry
     * x for a message bit (0-79) is the remainder of x^(95-x) divided by the generator, with no initial fill and no
     * inversion, and entry x for a CRC bit (80-95) is that CRC bit alone (entry 80 is the first transmitted, most
     * significant CRC bit).  The transmitted CRC is the inverted remainder XOR the data type CRC mask (ETSI TS 102
     * 361-1 B.3.8 and B.3.12), so the CRC of a message is 0xFFFF XOR the mask XOR the entries of its set message bits.
     */
    public static final int[] CCITT_80_CHECKSUMS = new int[]
        {
            0xE434, 0x721A, 0x390D, 0x9496, 0x4A4B, 0xAD35, 0xDE8A, 0x6F45, 0xBFB2,
            0x5FD9, 0xA7FC, 0x53FE, 0x29FF, 0x9CEF, 0xC667, 0xEB23, 0xFD81, 0xF6D0,
            0x7B68, 0x3DB4, 0x1EDA, 0xF6D, 0x8FA6, 0x47D3, 0xABF9, 0xDDEC, 0x6EF6,
            0x377B, 0x93AD, 0xC1C6, 0x60E3, 0xB861, 0xD420, 0x6A10, 0x3508, 0x1A84,
            0xD42, 0x6A1, 0x8B40, 0x45A0, 0x22D0, 0x1168, 0x8B4, 0x45A, 0x22D, 0x8906,
            0x4483, 0xAA51, 0xDD38, 0x6E9C, 0x374E, 0x1BA7, 0x85C3, 0xCAF1, 0xED68,
            0x76B4, 0x3B5A, 0x1DAD, 0x86C6, 0x4363, 0xA9A1, 0xDCC0, 0x6E60, 0x3730,
            0x1B98, 0xDCC, 0x6E6, 0x373, 0x89A9, 0xCCC4, 0x6662, 0x3331, 0x9188,
            0x48C4, 0x2462, 0x1231, 0x8108, 0x4084, 0x2042, 0x1021, 0x8000, 0x4000, 0x2000,
            0x1000, 0x800, 0x400, 0x200, 0x100, 0x80, 0x40, 0x20, 0x10, 0x8, 0x4, 0x2, 0x1
        };

    /**
     * Error detection and correction of single-bit errors for CCITT 16-bit CRC protected 80-bit messages.
     */
    public static BinaryMessage correctCCITT80(BinaryMessage message, int messageStart, int crcStart)
    {
        int calculated = 0xFFFF; //The transmitted CRC is inverted, no data type CRC mask

        /* Iterate the set bits and XOR running checksum with lookup value */
        for(int i = message.nextSetBit(messageStart);
            i >= messageStart && i < crcStart;
            i = message.nextSetBit(i + 1))
        {
            calculated ^= CCITT_80_CHECKSUMS[i - messageStart];
        }

        int checksum = getIntChecksum(message, crcStart, 16);

        int residual = calculated ^ checksum;

        if(residual == 0)
        {
            message.setCRC(CRC.PASSED);

            return message;
        }
        else
        {
            int errorLocation = getBitError(residual, CCITT_80_CHECKSUMS);

            if(errorLocation >= 0)
            {
                message.flip(errorLocation + messageStart);

                message.setCRC(CRC.CORRECTED);

                return message;
            }
        }

        message.setCRC(CRC.FAILED_CRC);

        return message;
    }

    /**
     * Calculates the CRC checksum for the specified message
     * @param message to check
     * @param start of the message
     * @param length of the message (assumes the CRC checksum follows)
     * @param checksums to use in calculating the message checksum
     * @return calculated checksum
     */
    public static int calculate(BinaryMessage message, int start, int length, long[] checksums)
    {
        int calculated = 0;

        /* Iterate the set bits and XOR running checksum with lookup value */
        for(int i = message.nextSetBit(start); i >= start && i < length; i = message.nextSetBit(i + 1))
        {
            calculated ^= checksums[i - start];
        }

        return calculated;
    }

    /**
     * Error detection and correction of single-bit errors for CCITT 16-bit CRC protected 80-bit messages.
     * @param mask the data type CRC mask (ETSI TS 102 361-1 B.3.12), e.g. 0xA5A5 for a CSBK.
     * @return 0 when the CRC passes, 1 when a single bit error is corrected, or 2 when uncorrectable.
     */
    public static int correctCCITT80(CorrectedBinaryMessage message, int messageStart, int crcStart, int mask)
    {
        int calculated = mask ^ 0xFFFF; //The transmitted CRC is inverted and masked

        /* Iterate the set bits and XOR running checksum with lookup value */
        for(int i = message.nextSetBit(messageStart); i >= messageStart && i < crcStart; i = message.nextSetBit(i + 1))
        {
            calculated ^= CCITT_80_CHECKSUMS[i - messageStart];
        }

        int checksum = getIntChecksum(message, crcStart, 16);

        int residual = calculated ^ checksum;

        if(residual == 0)
        {
            return 0;
        }
        else
        {
            int errorLocation = getBitError(residual, CCITT_80_CHECKSUMS);

            if(errorLocation >= 0)
            {
                message.flip(errorLocation + messageStart);
                message.incrementCorrectedBitCount(1);
                return 1;
            }
        }

        //Message has at least 2 bit errors - ie uncorrectable
        message.incrementCorrectedBitCount(2);

        return 2;
    }

    /**
     * Calculates the residual CRC value using a mask of zero which should identify the mask value when an alternate
     * mask value is employed.  The residual of an error free message is its data type CRC mask inverted, because the
     * transmitted CRC is inverted (0x5A5A for a CSBK with mask 0xA5A5).
     * @param message to be checked
     * @param messageStart location
     * @param crcStart location
     * @return residual CRC check value.
     */
    public static int calculateResidual(CorrectedBinaryMessage message, int messageStart, int crcStart)
    {
        int calculated = 0; //Starting value

        /* Iterate the set bits and XOR running checksum with lookup value */
        for(int i = message.nextSetBit(messageStart); i >= messageStart && i < crcStart; i = message.nextSetBit(i + 1))
        {
            calculated ^= CCITT_80_CHECKSUMS[i - messageStart];
        }

        int checksum = getIntChecksum(message, crcStart, 16);
        return calculated ^ checksum;
    }

    /**
     * CRC-CCITT (x^16 + x^12 + x^5 + 1) check, without correction, of a message of any length starting at bit 0 and
     * followed by its 16-bit CRC.  The transmitted CRC is the inverted remainder XOR the data type CRC mask (ETSI TS
     * 102 361-1 B.3.8 and B.3.12).  Use this for a CRC that spans more than one 80-bit block, such as the MBC last
     * block CRC.
     * @param message to check
     * @param crcStart location of the 16-bit CRC, which is also the number of message bits covered by the CRC
     * @param mask the data type CRC mask, or 0 when none is applied
     * @return true if the CRC passes
     */
    public static boolean checkCCITT(BinaryMessage message, int crcStart, int mask)
    {
        int register = 0;

        for(int x = 0; x < crcStart; x++)
        {
            boolean feedback = ((register & 0x8000) != 0) ^ message.get(x);
            register = (register << 1) & 0xFFFF;

            if(feedback)
            {
                register ^= 0x1021;
            }
        }

        return (register ^ 0xFFFF ^ mask) == getIntChecksum(message, crcStart, 16);
    }

    /**
     * Confirmed data block CRC-9 data type masks (ETSI TS 102 361-1 B.3.12).
     */
    public static final int CRC9_MASK_RATE_1_2 = 0x0F0;
    public static final int CRC9_MASK_RATE_3_4 = 0x1FF;
    public static final int CRC9_MASK_RATE_1 = 0x10F;

    /**
     * CRC-9 (x^9 + x^6 + x^4 + x^3 + 1) check for a confirmed data block: the 7-bit serial number in bits 0-6, the
     * CRC-9 in bits 7-15 and the data in bits 16 to the end of the block.  The CRC-9 covers the data bits followed by
     * the serial number (ETSI TS 102 361-1 B.3.10).  The transmitted CRC-9 is the inverted remainder XOR the data
     * type CRC mask.  No data correction is performed.
     *
     * Note: only confirmed data blocks carry a serial number and CRC-9.  P25 puts the serial number first and uses no
     * mask (see CRCP25.checkCRC9()).
     *
     * @param block containing the confirmed data block, starting at bit 0
     * @param length of the block in bits: 96 (rate 1/2), 144 (rate 3/4) or 192 (rate 1)
     * @param mask for the data type: CRC9_MASK_RATE_1_2, CRC9_MASK_RATE_3_4 or CRC9_MASK_RATE_1
     * @return PASSED or FAILED_CRC
     */
    public static CRC checkCRC9(BinaryMessage block, int length, int mask)
    {
        int register = 0;

        for(int x = 16; x < length; x++)
        {
            register = crc9(register, block.get(x));
        }

        for(int x = 0; x < 7; x++)
        {
            register = crc9(register, block.get(x));
        }

        int calculated = register ^ 0x1FF ^ mask;
        int checksum = block.getInt(7, 15);

        return calculated == checksum ? CRC.PASSED : CRC.FAILED_CRC;
    }

    /**
     * Shifts one message bit into the CRC-9 register.
     */
    private static int crc9(int register, boolean bit)
    {
        boolean feedback = ((register & 0x100) != 0) ^ bit;
        register = (register << 1) & 0x1FF;
        return feedback ? register ^ 0x059 : register;
    }

    /**
     * Packet data CRC-32 (ETSI TS 102 361-1 B.3.9) over the user data and pad octets of a packet's data blocks.
     * Generator 0x04C11DB7, no initial fill and no inversion.  The octets are taken as 16-bit words, the second octet
     * of each word first, most significant bit first.  The CRC is carried in the last four octets, least significant
     * octet first.  No correction is performed.
     *
     * Note: P25 inverts the CRC, takes the octets in order and carries the CRC most significant octet first (see
     * CRCP25.checkPacketCRC32()).
     *
     * @param message containing the octets covered by the CRC, ending with the 32-bit packet CRC.  The confirmed data
     * block serial numbers and CRC-9s are not included.
     * @return true if the packet CRC matches the octets.
     */
    public static boolean checkPacketCRC32(BinaryMessage message)
    {
        int crcStart = message.size() - 32;

        if(crcStart < 0)
        {
            return false;
        }

        int octets = crcStart / 8;
        int calculated = 0;

        for(int octet = 0; octet < octets; octet += 2)
        {
            //An odd final octet is the first of a word whose second octet is zero
            calculated = octet + 1 < octets ? crc32(calculated, message, (octet + 1) * 8) : crc32(calculated, null, 0);
            calculated = crc32(calculated, message, octet * 8);
        }

        return Integer.reverseBytes(calculated) == message.getInt(crcStart, crcStart + 31);
    }

    /**
     * Shifts the 8 bits of one octet into the CRC-32 register, most significant bit first.
     * @param register value
     * @param message containing the octet, or null for a zero octet
     * @param start of the octet
     * @return register value
     */
    private static int crc32(int register, BinaryMessage message, int start)
    {
        for(int x = start; x < start + 8; x++)
        {
            boolean feedback = (register < 0) ^ (message != null && message.get(x));
            register <<= 1;

            if(feedback)
            {
                register ^= 0x04C11DB7;
            }
        }

        return register;
    }

    /**
     * Calculates the value of the message checksum as a long
     */
    public static long getLongChecksum(BinaryMessage message,
                                       int crcStart, int crcLength)
    {
        return message.getLong(crcStart, crcStart + crcLength - 1);
    }

    /**
     * Calculates the value of the message checksum as an integer
     */
    public static int getIntChecksum(BinaryMessage message,
                                     int crcStart, int crcLength)
    {
        return message.getInt(crcStart, crcStart + crcLength - 1);
    }

    /**
     * Identifies any single bit error position that matches the checksum error.
     */
    public static int getBitError(long checksumError, long[] checksums)
    {
        for(int x = 0; x < checksums.length; x++)
        {
            if(checksums[x] == checksumError)
            {
                return x;
            }
        }

        return -1;
    }

    /**
     * Identifies any single bit error position that matches the checksum error.
     */
    public static int getBitError(int checksumError, int[] checksums)
    {
        for(int x = 0; x < checksums.length; x++)
        {
            if(checksums[x] == checksumError)
            {
                return x;
            }
        }

        return -1;
    }

    public static int crc8(BinaryMessage bits, int len) {
        int crc=0;
        final int K = 8;
        final boolean[] poly = new boolean[]{true,false,false,false,false,false,true,true,true}; // crc8 poly
        boolean[] buf = new boolean[256];
        if (len+K > 256) {
            return 0;
        }
        for (int i=0; i<len; i++){
            buf[i] = bits.get(i);
        }
        for (int i=0; i<len; i++)
            if (buf[i])
                for (int j=0; j<K+1; j++)
                    buf[i+j] ^= poly[j];
        for (int i=0; i<K; i++){
            crc = (crc << 1) + (buf[len + i] ? 1:0);
        }
        return crc;
    }
}
