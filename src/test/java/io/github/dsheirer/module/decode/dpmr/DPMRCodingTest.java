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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCode;
import io.github.dsheirer.module.decode.dpmr.coding.DPMRChannelCoding;
import org.junit.jupiter.api.Test;

/**
 * dPMR channel coding, against frames received in a recording of a dPMR transmission and the test encoder.
 */
public class DPMRCodingTest
{
    /**
     * Powersave header frame (MI0 + channel code 2 + MI1) received in the recording, and its message information.
     */
    static final String RECEIVED_HEADER_FRAME = "C9DC48E2CA65F187303952784A6F8357DD75C9DC48E2CA65F187303952784A6F83";
    static final String RECEIVED_HEADER_INFORMATION = "057FFFF57FFFF02708";

    @Test
    void receivedHeaderDecodes()
    {
        BinaryMessage frame = DPMRTestEncoder.fromHex(RECEIVED_HEADER_FRAME);
        CorrectedBinaryMessage mi0 = DPMRChannelCoding.decodeMessageBlock(frame, 0);
        CorrectedBinaryMessage mi1 = DPMRChannelCoding.decodeMessageBlock(frame, 144);
        assertNotNull(mi0, "MI0 decodes");
        assertNotNull(mi1, "MI1 decodes");
        assertEquals(RECEIVED_HEADER_INFORMATION, mi0.toHexString());
        assertEquals(RECEIVED_HEADER_INFORMATION, mi1.toHexString());
        assertEquals(2, DPMRChannelCode.getCodeNumber(frame.getInt(120, 143)), "channel code");
    }

    @Test
    void encoderReproducesReceivedHeader()
    {
        BinaryMessage information = DPMRTestEncoder.fromHex(RECEIVED_HEADER_INFORMATION);
        BinaryMessage frame = DPMRTestEncoder.encodeMessageFrame(information, 2);
        assertEquals(RECEIVED_HEADER_FRAME, frame.toHexString());
    }

    @Test
    void scrambleSequenceStartsWithPresetRegister()
    {
        //The register is preset to all ones, so the first nine sequence bits are ones
        BinaryMessage zeros = new BinaryMessage(16);
        DPMRChannelCoding.descramble(zeros, 0, 16, 0);
        assertEquals(0xFF8, zeros.getInt(0, 11) & 0xFF8);
    }

    @Test
    void hammingCorrectsAnySingleBitError()
    {
        for(int value = 0; value < 256; value++)
        {
            int codeword = DPMRChannelCoding.hammingEncode(value);

            for(int bit = 0; bit < 12; bit++)
            {
                BinaryMessage block = DPMRTestEncoder.bits(12, codeword ^ (1 << bit));
                CorrectedBinaryMessage decoded = DPMRChannelCoding.hammingDecode(block, 0, 1);
                assertEquals(1, decoded.getCorrectedBitCount(), "value " + value + " bit " + bit);
                assertEquals(value, decoded.getInt(0, 7), "value " + value + " bit " + bit);
            }
        }
    }

    @Test
    void messageBlockCorrectsAndDetects()
    {
        BinaryMessage block = DPMRTestEncoder.encodeMessage(DPMRTestEncoder.fromHex(RECEIVED_HEADER_INFORMATION));

        //One error in each of the 10 codewords: interleaved bits 0 - 9 are the first bits of codewords 0 - 9
        for(int x = 0; x < 10; x++)
        {
            block.flip(x);
        }

        CorrectedBinaryMessage decoded = DPMRChannelCoding.decodeMessageBlock(block, 0);
        assertNotNull(decoded);
        assertEquals(10, decoded.getCorrectedBitCount());
        assertEquals(RECEIVED_HEADER_INFORMATION, decoded.toHexString());

        //Two errors in one codeword are uncorrectable
        block.flip(10);
        assertNull(DPMRChannelCoding.decodeMessageBlock(block, 0));
    }

    @Test
    void controlBlockRoundTrip()
    {
        BinaryMessage control = DPMRTestEncoder.bits(41, 0x15FC0800000L >> 0);

        for(int scrambleOffset : new int[]{0, 72, 144})
        {
            BinaryMessage block = DPMRTestEncoder.encodeControl(control, scrambleOffset);
            CorrectedBinaryMessage decoded = DPMRChannelCoding.decodeControlBlock(block, 0, scrambleOffset);
            assertNotNull(decoded, "scramble offset " + scrambleOffset);
            assertEquals(control.toHexString(), decoded.toHexString());
        }
    }

    @Test
    void endBlockDecodesFromEitherCopy()
    {
        BinaryMessage end = DPMRTestEncoder.bits(17, 0x01002);
        BinaryMessage frame = DPMRTestEncoder.encodeEnd(end);
        assertEquals(end.toHexString(), DPMRChannelCoding.decodeEndBlock(frame, 0).toHexString());

        //Corrupt the first copy beyond correction
        frame.flip(0);
        frame.flip(1);
        frame.flip(2);
        CorrectedBinaryMessage decoded = DPMRChannelCoding.decodeEndBlock(frame, 0);
        assertNotNull(decoded, "second copy");
        assertEquals(end.toHexString(), decoded.toHexString());
    }

    @Test
    void sysCastBlockRoundTrip()
    {
        BinaryMessage frame = new BinaryMessage(216);

        for(int index = 0; index < 3; index++)
        {
            frame.load(index * 72, DPMRTestEncoder.encodeSysCast(DPMRTestEncoder.bits(17, 0x1ABC + index), index));
        }

        for(int index = 0; index < 3; index++)
        {
            assertEquals(0x1ABC + index, DPMRChannelCoding.decodeSysCastBlock(frame, 0, index).getInt(0, 16));
        }
    }

    @Test
    void channelCodeToleratesThreeBitErrors()
    {
        for(int code = 0; code < 64; code++)
        {
            int sequence = DPMRChannelCode.getSequence(code);
            assertEquals(code, DPMRChannelCode.getCodeNumber(sequence));
            assertEquals(code, DPMRChannelCode.getCodeNumber(sequence ^ 0x800401));
        }
    }
}
