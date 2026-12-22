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

package io.github.dsheirer.module.analyze;

/** Consumes demodulated symbols for one timing hypothesis. Returns a detail only on a positive match. */
interface DataFramer
{
    /** Binary symbols are 0/1, M17 symbols are two-bit values. */
    String receive(int symbol);

    /** Reflected CCITT polynomial. HDLC and ACARS use different initial values and residues. */
    static int updateCrc(int crc, int octet)
    {
        crc ^= octet;
        for(int bit = 0; bit < 8; bit++)
        {
            crc = (crc >>> 1) ^ ((crc & 1) == 0 ? 0 : 0x8408);
        }
        return crc;
    }

    /** SAME sends octets least significant bit first. Require the end of the AB preamble and a full marker. */
    class Same implements DataFramer
    {
        private long mBits;

        @Override
        public String receive(int symbol)
        {
            mBits = (mBits >>> 1) | (symbol != 0 ? Long.MIN_VALUE : 0);
            if(mBits == 0x2D435A435AABABABL)
            {
                return "ZCZC- header";
            }
            return mBits == 0x4E4E4E4EABABABABL ? "NNNN end marker" : null;
        }
    }

    /** ITU-R M.493 VHF phasing. DX alternates with descending RX symbols then two format copies. */
    class Dsc implements DataFramer
    {
        private static final long MASK = (1L << 60) - 1;
        private static final long PHASING = word(125) | word(108) << 10 | word(125) << 20 |
            word(107) << 30 | word(125) << 40 | word(106) << 50;
        private long mBits;
        private int mRemaining;
        private boolean mInverted;

        //Seven information bits LSB first, then the number of zeros MSB first.
        private static long word(int value)
        {
            return value | (Integer.reverse(7 - Integer.bitCount(value)) >>> 29) << 7;
        }

        @Override
        public String receive(int symbol)
        {
            mBits = (mBits >>> 1) | (symbol != 0 ? 1L << 59 : 0);
            if(mBits == PHASING || mBits == (PHASING ^ MASK))
            {
                mInverted = mBits != PHASING;
                mRemaining = 40;
            }
            else if(mRemaining > 0 && --mRemaining == 0)
            {
                long tail = (mBits ^ (mInverted ? MASK : 0)) >>> 20;
                int format = (int)(tail & 127);
                long expected = word(format) | word(105) << 10 | word(format) << 20 | word(104) << 30;
                if(tail == expected)
                {
                    return "DSC phasing, format " + format;
                }
            }
            return null;
        }
    }

    /** ACARS MSK. A half-cycle (1200 Hz) reverses the bit, a full cycle preserves it. */
    class Acars implements DataFramer
    {
        private int mBits;
        private boolean mBit;
        private int mPolarity;
        private int mRemaining;
        private int mLength;
        private int mCheckBytes;
        private int mCrc;

        @Override
        public String receive(int symbol)
        {
            mBit ^= symbol != 0;
            mBits = (mBits >>> 1) | (mBit ? 0x800000 : 0);

            //SYN SYN SOH with odd parity. Resolve the unknown initial differential state here.
            if(mBits == 0x011616 || mBits == 0xFEE9E9)
            {
                mPolarity = mBits == 0x011616 ? 0 : 255;
                mRemaining = 8;
                mLength = mCheckBytes = mCrc = 0;
            }
            else if(mRemaining > 0 && --mRemaining == 0)
            {
                int value = (mBits >>> 16) ^ mPolarity;
                mCrc = updateCrc(mCrc, value);

                if(mCheckBytes > 0)
                {
                    if(--mCheckBytes == 0)
                    {
                        return mCrc == 0 ? "SYN, odd parity, valid BCS" : null;
                    }
                }
                else if((Integer.bitCount(value) & 1) == 0 || ++mLength > 256)
                {
                    return null;
                }
                else if(value == 0x83 || value == 0x97) //ETX or ETB
                {
                    if(mLength < 13)
                    {
                        return null;
                    }
                    mCheckBytes = 2;
                }

                mRemaining = 8;
            }
            return null;
        }
    }
}
