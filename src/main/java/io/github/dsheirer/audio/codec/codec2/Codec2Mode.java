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

package io.github.dsheirer.audio.codec.codec2;

/**
 * Codec 2 modes supported by the decoder.  Both modes use 64-bit frames.
 */
public enum Codec2Mode
{
    /**
     * 3200 bits per second: 20 millisecond frames
     */
    MODE_3200(2),
    /**
     * 1600 bits per second: 40 millisecond frames
     */
    MODE_1600(4);

    /**
     * Encoded frame length in bytes
     */
    public static final int FRAME_LENGTH_BYTES = 8;
    private final int mSubframes;

    Codec2Mode(int subframes)
    {
        mSubframes = subframes;
    }

    /**
     * Number of 10 millisecond speech model updates in a frame
     */
    public int getSubframes()
    {
        return mSubframes;
    }

    /**
     * Number of 8 kHz audio samples in a frame
     */
    public int getSamplesPerFrame()
    {
        return mSubframes * Codec2Decoder.SUBFRAME_SAMPLES;
    }
}
