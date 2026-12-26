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

package io.github.dsheirer.module.decode.ysf.coding;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.Convolution;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProvider;
import io.github.dsheirer.module.decode.nxdn.layer3.coding.PunctureProviderNone;

/**
 * YSF channel coding: deinterleaving, convolutional (Viterbi) decoding, Golay decoding, CRC checking and whitening
 * removal for the frame information channel (FICH), the data channel (DCH) units and the V/D mode type 2 voice
 * channel.  Channel decoding only produces the transmitted bits; the message classes parse the field contents.
 *
 * All offsets are relative to the 920-bit frame payload that follows the 40-bit frame sync.  Soft bits, when
 * available, are signed confidences in parallel with the payload bits, where a positive value favors a 1 bit.
 *
 * The convolutional code (rate 1/2, K=5, G1 = 1 + D3 + D4, G2 = 1 + D + D2 + D4) is the same as NXDN, so the NXDN
 * soft decision Viterbi decoder is reused.
 */
public class YSFChannelCoding
{
    public static final int PAYLOAD_LENGTH = 920;
    public static final int FICH_LENGTH = 200;
    public static final int SUBFRAME_LENGTH = 144;
    public static final int SUBFRAME_COUNT = 5;
    /**
     * Length of the FICH content: 32 data bits plus a 16 bit CRC.
     */
    public static final int FICH_CONTENT_LENGTH = 48;
    /**
     * DCH unit for HC, TC, V/D mode type 1, data full rate and voice full rate CC0: 20 octets plus CRC.
     */
    public static final int DCH_LONG_DATA_LENGTH = 160;
    public static final int DCH_LONG_CODED_LENGTH = 360;
    /**
     * DCH unit for V/D mode type 2: 10 octets plus CRC.
     */
    public static final int DCH_SHORT_DATA_LENGTH = 80;
    public static final int DCH_SHORT_CODED_LENGTH = 200;
    /**
     * V/D mode type 2: each subframe carries a 40-bit DCH segment, followed by the 72-bit VCH and 32-bit VeCH that
     * together carry one 104-bit voice block.
     */
    public static final int VD2_DCH_SEGMENT_LENGTH = 40;
    public static final int VD2_VOICE_BLOCK_LENGTH = 104;
    /**
     * AMBE+2 half-rate voice parameters carried by a V/D mode type 2 voice block: 27 bits sent 3 times each followed by
     * 22 bits sent once.
     */
    public static final int AMBE_VOICE_PARAMETER_LENGTH = 49;
    private static final int VD2_REPEATED_BIT_COUNT = 27;
    private static final int VD2_SINGLE_BIT_COUNT = 22;

    private static final PunctureProvider NO_PUNCTURE = new PunctureProviderNone();

    private YSFChannelCoding()
    {
        //Static utility class
    }

    /**
     * Result of a channel decode.
     * @param message decoded content (data bits followed by the CRC for FICH and DCH, dewhitened)
     * @param valid true if the CRC passed (or, for voice, the content is usable)
     */
    public record Decoded(CorrectedBinaryMessage message, boolean valid)
    {
    }

    /**
     * Soft bit value for the payload bit, from the soft bits when available, otherwise from the hard bit.
     */
    private static float soft(CorrectedBinaryMessage payload, float[] softBits, int index)
    {
        if(softBits != null)
        {
            return softBits[index];
        }

        return payload.get(index) ? 1.0f : -1.0f;
    }

    /**
     * Deinterleaves the coded bits of a block interleaver that writes coded dibits into rows of the block length
     * and transmits them by columns.
     * @param payload frame payload bits
     * @param softBits optional soft bits for the payload
     * @param positions payload bit index of each transmitted coded bit, in transmission order
     * @param columns block length in dibits (5 or 9)
     * @return deinterleaved soft bits, in encoder output order (G1, G2 pairs)
     */
    private static float[] deinterleave(CorrectedBinaryMessage payload, float[] softBits, int[] positions, int columns)
    {
        int codedLength = positions.length;
        int rows = codedLength / 2 / columns;
        float[] deinterleaved = new float[codedLength];

        for(int dibit = 0; dibit < codedLength / 2; dibit++)
        {
            //Coded dibit index (row by row) maps to the transmitted dibit index (column by column)
            int transmitted = (dibit % columns) * rows + (dibit / columns);
            deinterleaved[dibit * 2] = soft(payload, softBits, positions[transmitted * 2]);
            deinterleaved[dibit * 2 + 1] = soft(payload, softBits, positions[transmitted * 2 + 1]);
        }

        return deinterleaved;
    }

    /**
     * Payload positions of a contiguous range of bits.
     */
    private static int[] range(int offset, int length)
    {
        int[] positions = new int[length];

        for(int x = 0; x < length; x++)
        {
            positions[x] = offset + x;
        }

        return positions;
    }

    /**
     * Payload positions for a coded block that is spread across the five subframes in equal segments.
     * @param segmentOffset of the segment within each 144-bit subframe
     * @param segmentLength of the segment in each subframe
     */
    public static int[] subframeSegments(int segmentOffset, int segmentLength)
    {
        int[] positions = new int[segmentLength * SUBFRAME_COUNT];
        int pointer = 0;

        for(int subframe = 0; subframe < SUBFRAME_COUNT; subframe++)
        {
            int start = FICH_LENGTH + subframe * SUBFRAME_LENGTH + segmentOffset;

            for(int x = 0; x < segmentLength; x++)
            {
                positions[pointer++] = start + x;
            }
        }

        return positions;
    }

    /**
     * Decodes the frame information channel.
     * @param payload frame payload bits
     * @param softBits optional soft bits
     * @return 48 bits (32-bit FICH content and 16-bit CRC) with the corrected bit count and CRC status.
     */
    public static Decoded decodeFICH(CorrectedBinaryMessage payload, float[] softBits)
    {
        float[] coded = deinterleave(payload, softBits, range(0, FICH_LENGTH), 5);
        CorrectedBinaryMessage golay = Convolution.decodeSoft(coded, NO_PUNCTURE);
        CorrectedBinaryMessage fich = new CorrectedBinaryMessage(FICH_CONTENT_LENGTH);
        fich.setCorrectedBitCount(golay.getCorrectedBitCount());
        boolean correctable = true;

        for(int word = 0; word < 4; word++)
        {
            YSFGolay24.Result result = YSFGolay24.decode24(golay.getInt(word * 24, word * 24 + 23));
            fich.load(word * 12, 12, result.data());
            fich.incrementCorrectedBitCount(result.errors());
            correctable &= result.correctable();
        }

        return new Decoded(fich, correctable && YSFCRC.check(fich, 0, 32));
    }

    /**
     * Decodes a data channel (DCH) unit and removes the whitening from the data bits.
     * @param payload frame payload bits
     * @param softBits optional soft bits
     * @param positions payload positions of the coded bits in transmission order (200 or 360 bits)
     * @return data bits followed by the 16-bit CRC (96 or 176 bits), with CRC status.
     */
    public static Decoded decodeDCH(CorrectedBinaryMessage payload, float[] softBits, int[] positions)
    {
        boolean longUnit = positions.length == DCH_LONG_CODED_LENGTH;
        int dataLength = longUnit ? DCH_LONG_DATA_LENGTH : DCH_SHORT_DATA_LENGTH;
        float[] coded = deinterleave(payload, softBits, positions, longUnit ? 9 : 5);
        CorrectedBinaryMessage decoded = Convolution.decodeSoft(coded, NO_PUNCTURE);
        CorrectedBinaryMessage unit = decoded.getSubMessage(0, dataLength + 16);
        unit.setCorrectedBitCount(decoded.getCorrectedBitCount());
        //The CRC is calculated over the whitened data
        boolean valid = YSFCRC.check(unit, 0, dataLength);
        YSFWhitening.apply(unit, 0, dataLength);
        return new Decoded(unit, valid);
    }

    /**
     * Payload positions of the long DCH unit for header (HC) and terminator (TC) frames and data full rate frames,
     * where each subframe carries a 72-bit DCH-1 segment followed by a 72-bit DCH-2 segment.
     * @param unit 0 (DCH-1) or 1 (DCH-2)
     */
    public static int[] dualUnitPositions(int unit)
    {
        return subframeSegments(unit * 72, 72);
    }

    /**
     * Payload positions of the long DCH unit for V/D mode type 1 frames (72-bit DCH segment in each subframe).
     */
    public static int[] vd1UnitPositions()
    {
        return subframeSegments(0, 72);
    }

    /**
     * Payload positions of the short DCH unit for V/D mode type 2 frames (40-bit DCH segment in each subframe).
     */
    public static int[] vd2UnitPositions()
    {
        return subframeSegments(0, VD2_DCH_SEGMENT_LENGTH);
    }

    /**
     * Payload positions of the long DCH unit in the voice full rate sub-header frame (CC0), which occupies the first
     * 360 bits of the frame payload after the FICH.
     */
    public static int[] voiceFullRateUnitPositions()
    {
        return range(FICH_LENGTH, DCH_LONG_CODED_LENGTH);
    }

    /**
     * Extracts the voice parameters from the five V/D mode type 2 voice blocks.  Each 104-bit voice block is
     * deinterleaved (26 x 4 bit block interleaver) and dewhitened, then each of the first 27 bits is recovered from its
     * three copies by soft combining (majority vote for hard bits).
     *
     * @param payload frame payload bits
     * @param softBits optional soft bits
     * @return 245 bits: five 49-bit AMBE+2 voice parameter vectors.  The corrected bit count is the count of
     * repeated bit copies that disagree with the recovered bit.
     */
    public static Decoded decodeVD2Voice(CorrectedBinaryMessage payload, float[] softBits)
    {
        CorrectedBinaryMessage voice = new CorrectedBinaryMessage(AMBE_VOICE_PARAMETER_LENGTH * SUBFRAME_COUNT);
        int disagreements = 0;
        float[] block = new float[VD2_VOICE_BLOCK_LENGTH];

        for(int subframe = 0; subframe < SUBFRAME_COUNT; subframe++)
        {
            int blockStart = FICH_LENGTH + subframe * SUBFRAME_LENGTH + VD2_DCH_SEGMENT_LENGTH;

            for(int x = 0; x < VD2_VOICE_BLOCK_LENGTH; x++)
            {
                //Bit x is written by columns into a 4 row x 26 column block and transmitted by rows
                int transmitted = (x % 26) * 4 + (x / 26);
                float value = soft(payload, softBits, blockStart + transmitted);
                block[x] = YSFWhitening.get(x) ? -value : value;
            }

            int voiceStart = subframe * AMBE_VOICE_PARAMETER_LENGTH;

            for(int x = 0; x < VD2_REPEATED_BIT_COUNT; x++)
            {
                float sum = block[3 * x] + block[3 * x + 1] + block[3 * x + 2];
                boolean bit = sum > 0;

                if(bit)
                {
                    voice.set(voiceStart + x);
                }

                for(int copy = 0; copy < 3; copy++)
                {
                    if((block[3 * x + copy] > 0) != bit)
                    {
                        disagreements++;
                    }
                }
            }

            for(int x = 0; x < VD2_SINGLE_BIT_COUNT; x++)
            {
                if(block[VD2_REPEATED_BIT_COUNT * 3 + x] > 0)
                {
                    voice.set(voiceStart + VD2_REPEATED_BIT_COUNT + x);
                }
            }
        }

        voice.setCorrectedBitCount(disagreements);
        return new Decoded(voice, true);
    }

    /**
     * Extracts equal length voice frames from the frame payload.
     * @param payload frame payload bits
     * @param offset of the first frame relative to the payload start
     * @param frameLength in bits (72 for V/D mode type 1 AMBE+2, 144 for full rate)
     * @param stride bit distance between the start of each frame
     * @param count of frames
     * @return concatenated frames
     */
    public static CorrectedBinaryMessage extractFrames(CorrectedBinaryMessage payload, int offset, int frameLength,
                                                       int stride, int count)
    {
        CorrectedBinaryMessage frames = new CorrectedBinaryMessage(frameLength * count);

        for(int frame = 0; frame < count; frame++)
        {
            int start = offset + frame * stride;

            for(int x = 0; x < frameLength; x++)
            {
                if(payload.get(start + x))
                {
                    frames.set(frame * frameLength + x);
                }
            }
        }

        return frames;
    }
}
