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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.coding.TetraFrameCheckSequence;

/**
 * Builds PDU bit strings for tests
 */
public class TetraBits
{
    private final StringBuilder mBits = new StringBuilder();

    /**
     * Appends a field, most significant bit first
     */
    public TetraBits add(long value, int width)
    {
        for(int x = width - 1; x >= 0; x--)
        {
            mBits.append((value >> x) & 1);
        }

        return this;
    }

    public TetraBits add(String bits)
    {
        mBits.append(bits);
        return this;
    }

    /**
     * Pads with zeros to the length
     */
    public String pad(int length)
    {
        if(mBits.length() > length)
        {
            throw new IllegalStateException("PDU is longer than " + length);
        }

        return mBits + "0".repeat(length - mBits.length());
    }

    @Override
    public String toString()
    {
        return mBits.toString();
    }

    public CorrectedBinaryMessage message()
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(mBits.length());

        for(int x = 0; x < mBits.length(); x++)
        {
            if(mBits.charAt(x) == '1')
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * Wraps a TM-SDU in a downlink MAC-RESOURCE addressed to an SSI, with fill bits to the block length
     */
    public static String macResource(int ssi, String tmSdu, int blockLength)
    {
        int length = 16 + 24 + 3 + tmSdu.length();
        int octets = (length + 7) / 8;
        boolean fill = octets * 8 != length;
        TetraBits bits = new TetraBits().add(0, 2).add(fill ? 1 : 0, 1).add(0, 1).add(0, 2).add(0, 1);
        bits.add(octets, 6).add(1, 3).add(ssi, 24).add(0, 3).add(tmSdu);

        if(fill)
        {
            bits.add("1").add("0".repeat(octets * 8 - length - 1));
        }

        return bits.pad(blockLength);
    }

    /**
     * Downlink MAC-RESOURCE addressed to an SSI and usage marker that starts a fragmented TM-SDU, with fill bits to
     * the block length
     */
    public static String macResourceFragmentStart(int ssi, int usageMarker, int encryptionMode, String fragment,
                                                  int blockLength)
    {
        TetraBits bits = new TetraBits().add(0, 2).add(1, 1).add(0, 1).add(encryptionMode, 2).add(0, 1).add(63, 6)
            .add(6, 3).add(ssi, 24).add(usageMarker, 6).add(0, 3).add(fragment).add("1");
        return bits.pad(blockLength);
    }

    /**
     * Downlink MAC-END with a channel allocation, ending a fragmented TM-SDU, with fill bits to the block length
     */
    public static String macEnd(String allocation, String fragment, int blockLength)
    {
        int length = 13 + allocation.length() + fragment.length();
        int octets = (length + 7) / 8;
        boolean fill = octets * 8 != length;
        TetraBits bits = new TetraBits().add(1, 2).add(1, 1).add(fill ? 1 : 0, 1).add(0, 1).add(octets, 6)
            .add(0, 1).add(1, 1).add(allocation).add(fragment);

        if(fill)
        {
            bits.add("1").add("0".repeat(octets * 8 - length - 1));
        }

        return bits.pad(blockLength);
    }

    /**
     * LLC frame check sequence of the bits
     */
    public static String fcs(String bits)
    {
        int fcs = TetraFrameCheckSequence.calculate(new TetraBits().add(bits).message(), 0, bits.length());
        return new TetraBits().add(fcs & 0xFFFFFFFFL, 32).toString();
    }

    /**
     * Inverts the bit at the index
     */
    public static String flip(String bits, int index)
    {
        char[] chars = bits.toCharArray();
        chars[index] = chars[index] == '1' ? '0' : '1';
        return new String(chars);
    }
}
