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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCoding;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCode;
import io.github.dsheirer.module.decode.dpmr.sync.DPMRSyncPattern;
import java.util.ArrayList;
import java.util.List;

/**
 * dPMR transmit side channel coding (the inverse of DPMRChannelCoding) and a transmission builder that produces the
 * dibit stream of a dPMR transmission, for testing the receive chain.
 */
public class DPMRTestEncoder
{
    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};
    private static final long FS1 = 0x57FF5F75D577L;
    private static final long FS4 = 0xFD55F5DF7FDDL;
    private static final int PREAMBLE = 0x5F;
    private final List<Dibit> mDibits = new ArrayList<>();

    /**
     * Creates a binary message of the length from the value, MSB first.
     */
    public static BinaryMessage bits(int length, long value)
    {
        BinaryMessage message = new BinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(((value >> (length - 1 - x)) & 1) == 1)
            {
                message.set(x);
            }
        }

        return message;
    }

    /**
     * Creates a binary message from a hexadecimal string.
     */
    public static BinaryMessage fromHex(String hex)
    {
        BinaryMessage message = new BinaryMessage(hex.length() * 4);

        for(int x = 0; x < hex.length(); x++)
        {
            message.load(x * 4, 4, Character.digit(hex.charAt(x), 16));
        }

        return message;
    }

    /**
     * Appends the CRC to the data, Hamming (12,8) encodes each byte, interleaves (12 rows) and scrambles.
     */
    private static BinaryMessage encode(BinaryMessage data, int dataLength, int crcWidth, int columns,
                                        int scrambleOffset)
    {
        int crc = crcWidth == 8 ? DPMRChannelCoding.crc8(data, dataLength) : DPMRChannelCoding.crc7(data, dataLength);
        int codewords = (dataLength + crcWidth) / 8;
        BinaryMessage withCrc = new BinaryMessage(codewords * 8);

        for(int x = 0; x < dataLength; x++)
        {
            if(data.get(x))
            {
                withCrc.set(x);
            }
        }

        withCrc.load(dataLength, crcWidth, crc);
        BinaryMessage coded = new BinaryMessage(codewords * 12);

        for(int x = 0; x < codewords; x++)
        {
            coded.load(x * 12, 12, DPMRChannelCoding.hammingEncode(withCrc.getInt(x * 8, x * 8 + 7)));
        }

        if(columns == 0)
        {
            return coded;
        }

        int length = 12 * columns;
        BinaryMessage interleaved = new BinaryMessage(length);

        for(int x = 0; x < length; x++)
        {
            if(coded.get((x % columns) * 12 + (x / columns)))
            {
                interleaved.set(x);
            }
        }

        DPMRChannelCoding.descramble(interleaved, 0, length, scrambleOffset);
        return interleaved;
    }

    /**
     * Encodes a 72-bit message information field into a 120-bit MI0/MI1 block.
     */
    public static BinaryMessage encodeMessage(BinaryMessage information)
    {
        return encode(information, 72, 8, 10, 0);
    }

    /**
     * Encodes a 41-bit control channel (or type 2 data block or packet parameters) into a 72-bit block.
     */
    public static BinaryMessage encodeControl(BinaryMessage control, int scrambleOffset)
    {
        return encode(control, 41, 7, 6, scrambleOffset);
    }

    /**
     * Encodes 17-bit end data into the 72-bit end frame: two copies with continuous scrambling.
     */
    public static BinaryMessage encodeEnd(BinaryMessage end)
    {
        BinaryMessage codeword = encode(end, 17, 7, 0, 0);
        BinaryMessage frame = new BinaryMessage(72);

        for(int x = 0; x < 72; x++)
        {
            if(codeword.get(x % 36))
            {
                frame.set(x);
            }
        }

        DPMRChannelCoding.descramble(frame, 0, 72, 0);
        return frame;
    }

    /**
     * Encodes a 17-bit SYScast field into its 72-bit block of the SYScast frame.
     */
    public static BinaryMessage encodeSysCast(BinaryMessage field, int index)
    {
        BinaryMessage codeword = encode(field, 17, 7, 0, 0);
        BinaryMessage repeated = new BinaryMessage(72);

        for(int x = 0; x < 72; x++)
        {
            if(codeword.get(x % 36))
            {
                repeated.set(x);
            }
        }

        BinaryMessage interleaved = new BinaryMessage(72);

        for(int x = 0; x < 72; x++)
        {
            if(repeated.get((x % 6) * 12 + (x / 6)))
            {
                interleaved.set(x);
            }
        }

        DPMRChannelCoding.descramble(interleaved, 0, 72, index * 72);
        return interleaved;
    }

    /**
     * Encodes the message frame: MI0 + channel code + MI1.
     */
    public static BinaryMessage encodeMessageFrame(BinaryMessage information, int channelCode)
    {
        BinaryMessage block = encodeMessage(information);
        BinaryMessage frame = new BinaryMessage(264);
        frame.load(0, block);
        frame.load(120, 24, DPMRChannelCode.getSequence(channelCode));
        frame.load(144, block);
        return frame;
    }

    /**
     * Dibits of the transmission.
     */
    public List<Dibit> getDibits()
    {
        return mDibits;
    }

    /**
     * Appends the bits as dibits.
     */
    public DPMRTestEncoder add(BinaryMessage message)
    {
        for(int x = 0; x < message.size(); x += 2)
        {
            mDibits.add(DIBITS[(message.get(x) ? 2 : 0) + (message.get(x + 1) ? 1 : 0)]);
        }

        return this;
    }

    /**
     * Appends idle (+1) symbols.
     */
    public DPMRTestEncoder idle(int symbols)
    {
        for(int x = 0; x < symbols; x++)
        {
            mDibits.add(Dibit.D00_PLUS_1);
        }

        return this;
    }

    /**
     * Appends the preamble (72 bits)
     */
    public DPMRTestEncoder preamble()
    {
        for(int x = 0; x < 9; x++)
        {
            add(bits(8, PREAMBLE));
        }

        return this;
    }

    /**
     * Appends FS1 and the header (message) frame.
     */
    public DPMRTestEncoder header(BinaryMessage information, int channelCode)
    {
        add(bits(48, FS1));
        return add(encodeMessageFrame(information, channelCode));
    }

    /**
     * Appends an appended data frame (no sync).
     */
    public DPMRTestEncoder appended(BinaryMessage information, int channelCode)
    {
        return add(encodeMessageFrame(information, channelCode));
    }

    /**
     * Appends FS4 and the packet data header frame.
     */
    public DPMRTestEncoder packetHeader(BinaryMessage information, int channelCode)
    {
        add(bits(48, FS4));
        return add(encodeMessageFrame(information, channelCode));
    }

    /**
     * Appends a voice superframe: FS2, frames 1 and 2, FS2, frames 3 and 4.
     * @param controlChannels four 41-bit control channels
     * @param voice 72-bit vocoder frame used for every TCH slot
     * @param channelCode for the CC fields
     */
    public DPMRTestEncoder superframe(BinaryMessage[] controlChannels, BinaryMessage voice, int channelCode)
    {
        for(int frame = 0; frame < 4; frame++)
        {
            if(frame % 2 == 0)
            {
                add(bits(24, DPMRSyncPattern.FS2.getPattern()));
            }
            else
            {
                add(bits(24, DPMRChannelCode.getSequence(channelCode)));
            }

            add(encodeControl(controlChannels[frame], 0));

            for(int x = 0; x < 4; x++)
            {
                add(voice);
            }
        }

        return this;
    }

    /**
     * Appends FS3 and the end frame.
     */
    public DPMRTestEncoder end(BinaryMessage endData)
    {
        add(bits(24, DPMRSyncPattern.FS3.getPattern()));
        return add(encodeEnd(endData));
    }
}
