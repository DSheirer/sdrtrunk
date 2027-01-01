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
package io.github.dsheirer.module.decode.opensky;

/**
 * Detects which vocoder a call uses.  Calls use AMBE+2 at 2400 bps, or an older vocoder that isn't identified, mostly in
 * recordings from 2020 and 2024.
 *
 * The slot header indicates the vocoder of the active call, which is used when it's the header of this call.  Without
 * one, the vocoder is detected from the voice frames.  The bits for the pitch, voicing and gain change slowly from one voice frame to the next, and they have different
 * positions in the two frames.  The score is the number of unchanged bits in the positions of the older vocoder, minus
 * those in the positions of AMBE+2.  With three packets it separated all 296 calls of sufficient length in the recordings.
 */
class VocoderDetector
{
    enum Vocoder
    {
        UNKNOWN, AMBE_PLUS_2, OLDER
    }

    /** Frame pairs to compare before a decision, which is three packets of speech */
    private static final int MINIMUM_COMPARISONS = 15;
    private static final long OLDER_BITS = mask(0, 1, 2, 3, 44, 45, 46, 47);
    private static final long AMBE_PLUS_2_BITS = mask(7, 8, 9, 10, 11, 12, 14, 15);
    private long mPrevious;
    private int mComparisons;
    private int mScore;
    /** Vocoder from the slot header, or unknown */
    private Vocoder mIndicated = Vocoder.UNKNOWN;

    private static long mask(int... bits)
    {
        long mask = 0;

        for(int bit : bits)
        {
            mask |= 1L << (VoicePacket.FRAME_BITS - 1 - bit);
        }

        return mask;
    }

    /**
     * Adds the call's next voice packet.
     * @param packet to add
     * @param header of the slot with the packet, which can be for another call, or null
     */
    void add(VoicePacket packet, Header header)
    {
        //The encrypted bits don't show the vocoder
        if(packet.isEncrypted())
        {
            return;
        }

        if(header != null && !packet.isSceneOfIncident() && header.isForCall(packet.getCallNumber()))
        {
            mIndicated = header.isAmbePlus2() ? Vocoder.AMBE_PLUS_2 : Vocoder.OLDER;
        }

        for(int x = 0; x < packet.getFrameCount(); x++)
        {
            add(packet.getFrameBits(x));
        }
    }

    /** Adds the call's next voice frame. */
    void add(long frame)
    {
        //Repeated frames, and silence, don't show which bits change slowly
        if(frame != 0 && mPrevious != 0 && frame != mPrevious)
        {
            long same = ~(frame ^ mPrevious);
            mScore += Long.bitCount(same & OLDER_BITS) - Long.bitCount(same & AMBE_PLUS_2_BITS);
            mComparisons++;
        }

        mPrevious = frame;
    }

    /** Vocoder of the call, or unknown before there is enough speech. */
    Vocoder getVocoder()
    {
        return mIndicated == Vocoder.UNKNOWN && mComparisons < MINIMUM_COMPARISONS ? Vocoder.UNKNOWN : getLikely();
    }

    /** Most likely vocoder from the speech so far, for a call that ended before getVocoder() decided. */
    Vocoder getLikely()
    {
        if(mIndicated != Vocoder.UNKNOWN)
        {
            return mIndicated;
        }

        return mComparisons == 0 ? Vocoder.UNKNOWN : mScore > 0 ? Vocoder.OLDER : Vocoder.AMBE_PLUS_2;
    }

    void reset()
    {
        mPrevious = 0;
        mComparisons = 0;
        mScore = 0;
        mIndicated = Vocoder.UNKNOWN;
    }
}
