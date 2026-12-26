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

package io.github.dsheirer.module.decode.edacs.message.provoice;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import jmbe.frame.CorrectedProVoiceFrame;

/**
 * EDACS ProVoice voice message with 4 IMBE 7100 voice frames, or 80 milliseconds of audio.
 *
 * The frame layout and the interleave tables are from DSD-FME provoice.c and provoice_const.h.
 */
public class VoiceMessage extends FrameMessage
{
    /**
     * Value of the initialization vector (IV) field on clear voice.  On encrypted voice the field is the cipher's IV
     * and changes on every frame.
     */
    public static final long CLEAR_INITIALIZATION_VECTOR = 0x6969696969696969L;

    /**
     * Minimum number of IV bits that differ from the clear value for a frame to be treated as encrypted.  Measured
     * on recordings of two Extended Addressing systems: clear frames differed by 0-15 bits (weak signal included) and
     * encrypted frames by 22-39 bits, where a random value averages 32.
     */
    private static final int ENCRYPTED_MINIMUM_BIT_DIFFERENCE = 18;

    private static final int VOICE_FRAME_COUNT = 4;
    private static final int VOICE_FRAMES_1_2 = 176;
    private static final int VOICE_FRAMES_3_4 = 480;
    private static final int SPACER_LENGTH = 2;
    private static final int GRID_COLUMNS = 24;
    private static final int GRID_LENGTH = 7 * GRID_COLUMNS;

    /**
     * Row in the 7x24 IMBE 7100 bit grid of each of the 142 transmitted bits of a voice frame.
     */
    private static final int[] GRID_ROW = {
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 3, 4, 5, 6,
        1, 2, 3, 4, 5, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        1, 2, 3, 4, 5, 6,
        1, 2, 3, 4, 5,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 4, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 3, 5, 6,
        0, 1, 2, 4, 5, 6,
        1, 2, 3, 4, 5, 6,
        1, 2, 3, 4, 6
    };

    /**
     * Column in the 7x24 IMBE 7100 bit grid of each of the 142 transmitted bits of a voice frame.
     */
    private static final int[] GRID_COLUMN = {
        18, 18, 17, 16, 7, 21,
        15, 15, 14, 13, 4, 18,
        12, 12, 11, 10, 1, 15,
        9, 9, 8, 7, 13, 12,
        6, 6, 5, 4, 10, 9,
        3, 3, 2, 1, 7, 6,
        0, 0, 22, 13, 4, 3,
        21, 20, 19, 10, 1, 0,
        17, 17, 16, 15, 6, 20,
        14, 14, 13, 12, 3, 17,
        11, 11, 10, 9, 0, 14,
        8, 8, 7, 6, 12, 11,
        5, 5, 4, 3, 9, 8,
        2, 2, 1, 0, 6, 5,
        23, 22, 21, 12, 3, 2,
        20, 19, 18, 9, 0,
        16, 16, 15, 14, 5, 19,
        13, 13, 12, 11, 2, 16,
        10, 10, 9, 8, 14, 13,
        7, 7, 6, 5, 11, 10,
        4, 4, 3, 2, 8, 7,
        1, 1, 0, 14, 5, 4,
        22, 21, 20, 11, 2, 1,
        19, 18, 17, 8, 22
    };

    /**
     * Index of the message bit for each bit of each voice frame's grid, in row then column order, or -1 for a grid
     * bit that is not transmitted.
     */
    private static final int[][] GRID_MESSAGE_INDEX = new int[VOICE_FRAME_COUNT][GRID_LENGTH];

    static
    {
        for(int[] indices : GRID_MESSAGE_INDEX)
        {
            Arrays.fill(indices, -1);
        }

        mapVoiceFramePair(0, 1, VOICE_FRAMES_1_2);
        mapVoiceFramePair(2, 3, VOICE_FRAMES_3_4);
    }

    private List<byte[]> mIMBEFrames;
    private List<CorrectedProVoiceFrame> mCorrectedIMBEFrames;

    /**
     * Constructs an instance
     * @param message with the frame bits, starting at the sync pattern, with the polarity corrected
     * @param timestamp for the message
     */
    public VoiceMessage(CorrectedBinaryMessage message, long timestamp)
    {
        super(message, timestamp);
    }

    /**
     * Maps the message bits of two interleaved voice frames to their grids.  The two frames alternate in groups of
     * 6, 5 or 4 bits, with a 2-bit spacer in the middle of the pair and after it.
     * @param first voice frame index
     * @param second voice frame index
     * @param index of the first message bit of the pair
     */
    private static void mapVoiceFramePair(int first, int second, int index)
    {
        int bit = 0;

        for(int x = 0; x < 11; x++)
        {
            index = mapVoiceFrame(first, bit, 6, index);
            index = mapVoiceFrame(second, bit, 6, index);
            bit += 6;
        }

        index = mapVoiceFrame(first, bit, 6, index);
        index = mapVoiceFrame(second, bit, 4, index);
        index += SPACER_LENGTH;
        index = mapVoiceFrame(second, bit + 4, 2, index);
        bit += 6;

        for(int x = 0; x < 3; x++)
        {
            index = mapVoiceFrame(first, bit, 6, index);
            index = mapVoiceFrame(second, bit, 6, index);
            bit += 6;
        }

        index = mapVoiceFrame(first, bit, 5, index);
        index = mapVoiceFrame(second, bit, 5, index);
        bit += 5;

        for(int x = 0; x < 7; x++)
        {
            index = mapVoiceFrame(first, bit, 6, index);
            index = mapVoiceFrame(second, bit, 6, index);
            bit += 6;
        }

        index = mapVoiceFrame(first, bit, 5, index);
        mapVoiceFrame(second, bit, 5, index);
    }

    /**
     * Maps consecutive message bits to consecutive transmitted bits of a voice frame.
     * @param frame voice frame index
     * @param bit first transmitted bit of the voice frame, 0-141
     * @param count of bits
     * @param index of the first message bit
     * @return index of the message bit that follows
     */
    private static int mapVoiceFrame(int frame, int bit, int count, int index)
    {
        for(int x = 0; x < count; x++)
        {
            GRID_MESSAGE_INDEX[frame][GRID_ROW[bit + x] * GRID_COLUMNS + GRID_COLUMN[bit + x]] = index++;
        }

        return index;
    }

    @Override
    public EDACSMessageType getMessageType()
    {
        return EDACSMessageType.PROVOICE_VOICE;
    }

    /**
     * The 4 IMBE 7100 voice frames.  Each is a 7x24 bit grid, deinterleaved and packed into 21 bytes in row then column
     * order, most significant bit first.  This is the frame format of the JMBE PROVOICE codec.
     */
    public synchronized List<byte[]> getIMBEFrames()
    {
        if(mIMBEFrames == null)
        {
            mIMBEFrames = new ArrayList<>();

            for(int[] indices : GRID_MESSAGE_INDEX)
            {
                byte[] frame = new byte[GRID_LENGTH / 8];

                for(int bit = 0; bit < GRID_LENGTH; bit++)
                {
                    if(indices[bit] >= 0 && getMessage().get(indices[bit]))
                    {
                        frame[bit / 8] |= (byte)(0x80 >> (bit % 8));
                    }
                }

                mIMBEFrames.add(frame);
            }
        }

        return mIMBEFrames;
    }

    /**
     * Error corrected versions of the 4 IMBE 7100 voice frames from getIMBEFrames(), in the same order.  The frames
     * are error corrected and derandomized once and cached.
     */
    public synchronized List<CorrectedProVoiceFrame> getCorrectedIMBEFrames()
    {
        if(mCorrectedIMBEFrames == null)
        {
            mCorrectedIMBEFrames = new ArrayList<>();

            for(byte[] frame : getIMBEFrames())
            {
                mCorrectedIMBEFrames.add(CorrectedProVoiceFrame.correct(frame));
            }
        }

        return mCorrectedIMBEFrames;
    }

    /**
     * Indicates if the initialization vector field is far enough from the clear value for this to be an encrypted
     * frame.  A single frame can be corrupted, so a call is found encrypted from consecutive encrypted frames.
     */
    public boolean isEncrypted()
    {
        return Long.bitCount(getInitializationVector() ^ CLEAR_INITIALIZATION_VECTOR) >=
            ENCRYPTED_MINIMUM_BIT_DIFFERENCE;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("PROVOICE VOICE");

        if(isEncrypted())
        {
            sb.append(" ENCRYPTED");
        }

        appendFields(sb);
        return sb.toString();
    }
}
