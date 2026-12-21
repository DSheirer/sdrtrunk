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

package io.github.dsheirer.module.decode.tetrapol.phy;

/**
 * Decoded TETRAPOL physical frame.
 *
 * Data frames carry 68 bits (b0 - b67): the two flag number bits FN0 and FN1, the 64 data bits and the two associated
 * signalling bits (ASB X and ASB Y).  Voice frames carry 122 bits (b0 - b121): 20 protected voice bits, ASB X and ASB Y,
 * followed by 100 unprotected voice bits (PAS 0001-2 6.1, 6.2).  All bits are in transmission order.
 */
public class Frame
{
    public static final int DATA_PAYLOAD_LENGTH = 68;
    public static final int VOICE_PAYLOAD_LENGTH = 122;
    private final FrameType mType;
    private final boolean[] mPayload;
    private final boolean mValid;
    private final int mCorrectedBitCount;
    private final int mScramblingParameter;
    private final long mTimestamp;
    private int mFrameNumber = -1;

    /**
     * Constructs an instance
     * @param type of frame
     * @param payload bits b0 - b67 (data) or b0 - b121 (voice)
     * @param valid true if the frame passed the CRC
     * @param correctedBitCount number of coded bits corrected by the channel decoder
     * @param scramblingParameter used to descramble the frame
     * @param timestamp of the frame
     */
    public Frame(FrameType type, boolean[] payload, boolean valid, int correctedBitCount,
                 int scramblingParameter, long timestamp)
    {
        mType = type;
        mPayload = payload;
        mValid = valid;
        mCorrectedBitCount = correctedBitCount;
        mScramblingParameter = scramblingParameter;
        mTimestamp = timestamp;
    }

    public FrameType getType()
    {
        return mType;
    }

    public boolean isData()
    {
        return mType == FrameType.DATA;
    }

    public boolean isVoice()
    {
        return mType == FrameType.VOICE;
    }

    /**
     * Indicates if the frame passed the CRC check
     */
    public boolean isValid()
    {
        return mValid;
    }

    /**
     * Payload bits in transmission order
     */
    public boolean[] getPayload()
    {
        return mPayload;
    }

    public int getCorrectedBitCount()
    {
        return mCorrectedBitCount;
    }

    public int getScramblingParameter()
    {
        return mScramblingParameter;
    }

    public long getTimestamp()
    {
        return mTimestamp;
    }

    /**
     * Frame number within the 200-frame superframe, or -1 when the superframe timing isn't known.
     */
    public int getFrameNumber()
    {
        return mFrameNumber;
    }

    public void setFrameNumber(int frameNumber)
    {
        mFrameNumber = frameNumber;
    }

    /**
     * Data frame flag number (FN0 + 2 * FN1) that delimits single, bi and multi-block frames (PAS 0001-3-3 6.2).
     * @return flag number 0 - 3
     */
    public int getFlagNumber()
    {
        return (mPayload[0] ? 1 : 0) | (mPayload[1] ? 2 : 0);
    }

    /**
     * Data frame data bit
     * @param index of the data bit 0 - 63
     * @return bit value
     */
    public boolean getDataBit(int index)
    {
        return mPayload[2 + index];
    }

    /**
     * Associated signalling bit X
     */
    public boolean getAsbX()
    {
        return mType == FrameType.VOICE ? mPayload[20] : mPayload[66];
    }

    /**
     * Associated signalling bit Y
     */
    public boolean getAsbY()
    {
        return mType == FrameType.VOICE ? mPayload[21] : mPayload[67];
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(mType).append(mValid ? "" : " [CRC FAIL]");

        if(mType == FrameType.DATA)
        {
            sb.append(" FN:").append(getFlagNumber());
            sb.append(" DATA:");

            for(int octet = 0; octet < 8; octet++)
            {
                int value = 0;

                for(int bit = 0; bit < 8; bit++)
                {
                    if(getDataBit(octet * 8 + bit))
                    {
                        value |= 1 << bit;
                    }
                }

                sb.append(String.format("%02X", value));
            }

            sb.append(" ASB:").append(getAsbX() ? 1 : 0).append(getAsbY() ? 1 : 0);
        }

        sb.append(" SCR:").append(mScramblingParameter);
        return sb.toString();
    }
}
