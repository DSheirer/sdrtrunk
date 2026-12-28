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

package io.github.dsheirer.module.decode.dstar.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dstar.coding.DSTARChannelCoding;
import io.github.dsheirer.util.ByteUtil;

/**
 * Voice frame: 20 ms of AMBE voice (2400 bps, plus 1200 bps error correction) followed by three slow data bytes, or the
 * data sync in the first of each 21 frames.
 */
public class VoiceFrame extends DSTARMessage
{
    public static final int FRAME_LENGTH = 96;
    private static final int VOICE_BYTES = 9;
    private static final int SLOW_DATA_BYTES = 3;
    private static final int DOTTING = 0xAAAAAA;
    private final int mFrameNumber;

    /**
     * Constructs an instance
     * @param message with the 96 bits of the frame, in transmitted order
     * @param frameNumber 0 - 20, where frame 0 has the data sync
     * @param timestamp of the frame
     */
    public VoiceFrame(CorrectedBinaryMessage message, int frameNumber, long timestamp)
    {
        super(message, timestamp, true);
        mFrameNumber = frameNumber;
    }

    @Override
    public DSTARMessageType getMessageType()
    {
        return DSTARMessageType.VOICE;
    }

    /**
     * Frame number, 0 - 20, from the most recent data sync
     */
    public int getFrameNumber()
    {
        return mFrameNumber;
    }

    /**
     * Bytes from the frame.  D-STAR sends the least significant bit of each byte first.
     */
    private byte[] getBytes(int offset, int length)
    {
        byte[] bytes = new byte[length];

        for(int x = 0; x < length * 8; x++)
        {
            if(getMessage().get(offset * 8 + x))
            {
                bytes[x / 8] |= (byte)(1 << (x % 8));
            }
        }

        return bytes;
    }

    /**
     * Voice codec frame, with the byte packing that D-STAR hardware and software vocoders use.
     */
    public byte[] getAudioFrame()
    {
        return getBytes(0, VOICE_BYTES);
    }

    /**
     * Indicates if the frame carries slow data.  Frame 0 has the data sync instead, and the final voice frame of a
     * transmission has the start of the end pattern, which is alternating bits.
     */
    public boolean hasSlowData()
    {
        return mFrameNumber != 0 &&
            getMessage().getInt(VOICE_BYTES * 8, FRAME_LENGTH - 1) != DOTTING;
    }

    /**
     * Slow data bytes, descrambled
     */
    public byte[] getSlowData()
    {
        return DSTARChannelCoding.scrambleSlowData(getBytes(VOICE_BYTES, SLOW_DATA_BYTES));
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(String.format("VOICE %02d AMBE:", mFrameNumber)).append(ByteUtil.toHexString(getAudioFrame()));

        if(hasSlowData())
        {
            sb.append(" SLOW DATA:").append(ByteUtil.toHexString(getSlowData()));
        }
        else
        {
            sb.append(mFrameNumber == 0 ? " SYNC" : " END");
        }

        return sb.toString();
    }
}
