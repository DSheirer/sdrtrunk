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

package io.github.dsheirer.module.decode.m17.coding;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.Convolution;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProvider;
import io.github.dsheirer.module.decode.ysf.coding.YSFGolay24;

/**
 * M17 channel coding: removes the randomizer and interleaver, and decodes the punctured convolutional code and the
 * Golay code of the link information channel (LICH).
 *
 * Soft bits are signed confidences where a positive value favors a 1 bit and zero is an erasure.
 *
 * The convolutional code (rate 1/2, K=5, G1 = 1 + D3 + D4, G2 = 1 + D + D2 + D4) is the same as NXDN and the Golay
 * (24,12) code is the same as YSF, so those decoders are reused.
 */
public class M17ChannelCoding
{
    /**
     * Frame payload length in bits, following the 16-bit sync
     */
    public static final int PAYLOAD_LENGTH = 368;
    /**
     * Link setup frame content: 224 bits and the 16-bit CRC
     */
    public static final int LINK_SETUP_LENGTH = 240;
    public static final int LICH_LENGTH = 48;
    public static final int LICH_CODED_LENGTH = 96;
    /**
     * Stream frame content: 16-bit frame number and 128-bit payload
     */
    public static final int STREAM_LENGTH = 144;
    /**
     * Packet frame content: 25 bytes, the end of frame flag and the 5-bit counter
     */
    public static final int PACKET_LENGTH = 206;
    /**
     * Bit error rate test (BERT) frame content
     */
    public static final int BERT_LENGTH = 197;
    private static final int FLUSH_LENGTH = 4;

    /**
     * Randomizer sequence
     */
    private static final int[] RANDOMIZER = {
        0xD6, 0xB5, 0xE2, 0x30, 0x82, 0xFF, 0x84, 0x62, 0xBA, 0x4E, 0x96, 0x90, 0xD8, 0x98, 0xDD, 0x5D,
        0x0C, 0xC8, 0x52, 0x43, 0x91, 0x1D, 0xF8, 0x6E, 0x68, 0x2F, 0x35, 0xDA, 0x14, 0xEA, 0xCD, 0x76,
        0x19, 0x8D, 0xD5, 0x80, 0xD1, 0x33, 0x87, 0x13, 0x57, 0x18, 0x2D, 0x29, 0x78, 0xC3};

    private static final Puncture LINK_SETUP_PUNCTURE = new Puncture(linkSetupPattern());
    private static final Puncture STREAM_PUNCTURE = new Puncture(finalBitPattern(12));
    private static final Puncture PACKET_PUNCTURE = new Puncture(finalBitPattern(8));

    private M17ChannelCoding()
    {
        //Static utility class
    }

    /**
     * Link setup frame puncture pattern (P1): a preserved bit, then 15 repeats of 1011.
     */
    private static boolean[] linkSetupPattern()
    {
        boolean[] pattern = new boolean[61];

        for(int x = 0; x < pattern.length; x++)
        {
            pattern[x] = x % 4 != 2;
        }

        return pattern;
    }

    /**
     * Pattern that punctures only the final bit: stream and BERT frames (P2) and packet frames (P3)
     */
    private static boolean[] finalBitPattern(int length)
    {
        boolean[] pattern = new boolean[length];
        java.util.Arrays.fill(pattern, 0, length - 1, true);
        return pattern;
    }

    /**
     * Quadratic permutation polynomial interleaver, which is its own inverse
     * @param index of a bit
     * @return interleaved (or deinterleaved) index
     */
    public static int interleave(int index)
    {
        return (45 * index + 92 * index * index) % PAYLOAD_LENGTH;
    }

    /**
     * Randomizer bit
     * @param index of the frame payload bit
     */
    public static boolean isRandomizerSet(int index)
    {
        return (RANDOMIZER[index >> 3] & (0x80 >> (index & 7))) != 0;
    }

    /**
     * Removes the randomizer and the interleaver
     * @param received frame payload soft bits
     * @return soft bits in encoder output order
     */
    public static float[] deinterleave(float[] received)
    {
        float[] output = new float[PAYLOAD_LENGTH];

        for(int x = 0; x < PAYLOAD_LENGTH; x++)
        {
            int index = interleave(x);
            output[x] = isRandomizerSet(index) ? -received[index] : received[index];
        }

        return output;
    }

    /**
     * Decodes a link setup frame
     * @param bits deinterleaved
     * @return 240 bits with the corrected bit count.  The caller checks the CRC.
     */
    public static CorrectedBinaryMessage decodeLinkSetup(float[] bits)
    {
        return decode(bits, 0, LINK_SETUP_LENGTH, LINK_SETUP_PUNCTURE);
    }

    /**
     * Decodes the frame number and payload of a stream frame
     * @param bits deinterleaved
     * @return 144 bits with the corrected bit count
     */
    public static CorrectedBinaryMessage decodeStream(float[] bits)
    {
        return decode(bits, LICH_CODED_LENGTH, STREAM_LENGTH, STREAM_PUNCTURE);
    }

    /**
     * Decodes a packet frame
     * @param bits deinterleaved
     * @return 206 bits with the corrected bit count
     */
    public static CorrectedBinaryMessage decodePacket(float[] bits)
    {
        return decode(bits, 0, PACKET_LENGTH, PACKET_PUNCTURE);
    }

    /**
     * Decodes a BERT frame
     * @param bits deinterleaved
     * @return 197 bits with the corrected bit count
     */
    public static CorrectedBinaryMessage decodeBERT(float[] bits)
    {
        return decode(bits, 0, BERT_LENGTH, STREAM_PUNCTURE);
    }

    /**
     * Decodes the link information channel (LICH) of a stream frame
     * @param bits deinterleaved
     * @return 48 bits with the corrected bit count, or null if any of the four code words isn't correctable
     */
    public static CorrectedBinaryMessage decodeLICH(float[] bits)
    {
        CorrectedBinaryMessage lich = new CorrectedBinaryMessage(LICH_LENGTH);

        for(int word = 0; word < 4; word++)
        {
            int value = 0;

            for(int x = 0; x < 24; x++)
            {
                value = (value << 1) | (bits[word * 24 + x] > 0 ? 1 : 0);
            }

            YSFGolay24.Result result = YSFGolay24.decode24(value);

            if(!result.correctable())
            {
                return null;
            }

            lich.load(word * 12, 12, result.data());
            lich.incrementCorrectedBitCount(result.errors());
        }

        return lich;
    }

    /**
     * Restores the punctured bits as erasures and decodes the convolutional code
     * @param bits deinterleaved
     * @param offset of the first coded bit
     * @param length of the content in bits, without the flushing bits
     * @param puncture pattern
     * @return decoded content
     */
    private static CorrectedBinaryMessage decode(float[] bits, int offset, int length, Puncture puncture)
    {
        float[] coded = new float[(length + FLUSH_LENGTH) * 2];
        int pointer = offset;

        for(int x = 0; x < coded.length && pointer < bits.length; x++)
        {
            if(puncture.isPreserved(x))
            {
                coded[x] = bits[pointer++];
            }
        }

        CorrectedBinaryMessage decoded = Convolution.decodeSoft(coded, puncture);
        CorrectedBinaryMessage content = decoded.getSubMessage(0, length);
        content.setCorrectedBitCount(decoded.getCorrectedBitCount());
        return content;
    }

    /**
     * Puncture pattern, which identifies the punctured bits for the convolutional decoder's bit error count
     */
    private static class Puncture extends PunctureProvider
    {
        private final boolean[] mPattern;

        private Puncture(boolean[] pattern)
        {
            super(pattern.length, 1);
            mPattern = pattern;
        }

        @Override
        public boolean isPreserved(int index)
        {
            return mPattern[index % mPattern.length];
        }

        @Override
        public boolean isPunctured(int index)
        {
            return !isPreserved(index);
        }
    }
}
