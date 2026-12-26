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

import io.github.dsheirer.module.decode.tetrapol.Band;
import io.github.dsheirer.module.decode.tetrapol.coding.TetrapolCRC;
import io.github.dsheirer.module.decode.tetrapol.coding.Interleaver;
import io.github.dsheirer.module.decode.tetrapol.coding.Scrambler;
import io.github.dsheirer.module.decode.tetrapol.coding.Viterbi;

/**
 * Decodes TETRAPOL voice and data frames from the soft symbols of a 160-symbol frame (PAS 0001-2 6.1, 6.2).
 *
 * The frame soft symbols are the FM discriminator decisions (positive for a 1) with the polarity normalized so that the
 * frame synchronization appears as 1010011 in symbols 1 - 7.  The modulator differentially encodes the formatted bits
 * f(k) (PAS 0001-2 7.2), so each discriminator symbol is M(k) = f(k) XOR f(k-1).
 *
 * UHF version: the transmitter integrates the interleaved bits before scrambling (differential precoding), so that the
 * interleaved bits are recovered directly from the discriminator symbols without error propagation:
 *
 * - e(0) = M(8) XOR S(0) (the final synchronization bit f(7) is 0)
 * - e(j) = M(8+j) XOR S(j) XOR S(j-1) for precoding distance 1
 * - e(j) = M(8+j) XOR M(7+j) XOR S(j) XOR S(j-2) for precoding distance 2
 *
 * which preserves the soft decisions.  VHF version: the formatted bits are recovered by integrating the discriminator
 * decisions from f(7) = 0, then descrambled with hard decisions.
 *
 * The interleaved bits are deinterleaved and the coded blocks are decoded with a soft decision Viterbi decoder.  The
 * frame is validated with its CRC.
 */
public class FrameDecoder
{
    public static final int FRAME_LENGTH = 160;
    public static final int SYNC_LENGTH = 8;
    private static final int DATA_LENGTH = Scrambler.FRAME_DATA_LENGTH;
    private static final int BLOCK_1_BITS = 26;
    private static final int BLOCK_2_BITS = 50;
    private static final int CODED_BLOCK_1_LENGTH = BLOCK_1_BITS * 2;
    private Band mBand;
    private final float[] mUnscrambled = new float[DATA_LENGTH];
    private final float[] mInterleaved = new float[DATA_LENGTH];
    private final float[] mCoded = new float[DATA_LENGTH];

    /**
     * Constructs an instance
     * @param band of the air interface (VHF or UHF)
     */
    public FrameDecoder(Band band)
    {
        mBand = band;
    }

    public Band getBand()
    {
        return mBand;
    }

    public void setBand(Band band)
    {
        mBand = band;
    }

    /**
     * Soft exclusive or of two soft bits
     */
    private static float xor(float a, float b)
    {
        float magnitude = Math.min(Math.abs(a), Math.abs(b));
        return ((a > 0) ^ (b > 0)) ? magnitude : -magnitude;
    }

    /**
     * Recovers the unscrambled bits for each of the 152 frame data bits.  For UHF the result is independent of the
     * scrambling parameter except for sign flips that are applied in descramble().
     * @param frame soft symbols (160)
     */
    private void prepare(float[] frame)
    {
        if(mBand == Band.UHF)
        {
            mUnscrambled[0] = frame[SYNC_LENGTH];

            for(int j = 1; j < DATA_LENGTH; j++)
            {
                if(Interleaver.getPrecodingDistance(j) == 1)
                {
                    mUnscrambled[j] = frame[SYNC_LENGTH + j];
                }
                else
                {
                    mUnscrambled[j] = xor(frame[SYNC_LENGTH + j], frame[SYNC_LENGTH + j - 1]);
                }
            }
        }
        else
        {
            //VHF: integrate the discriminator decisions to recover the formatted bits, starting from f(7) = 0
            boolean previous = false;

            for(int k = 0; k < DATA_LENGTH; k++)
            {
                float symbol = frame[SYNC_LENGTH + k];
                boolean bit = (symbol > 0) ^ previous;
                mUnscrambled[k] = bit ? 1.0f : -1.0f;
                previous = bit;
            }
        }
    }

    /**
     * Applies the scrambling sequence to the prepared bits to produce the soft interleaved bits.
     * @param scr scrambling parameter
     */
    private void descramble(int scr)
    {
        if(scr == 0)
        {
            System.arraycopy(mUnscrambled, 0, mInterleaved, 0, DATA_LENGTH);
            return;
        }

        boolean[] sequence = Scrambler.getSequence(scr);

        if(mBand == Band.UHF)
        {
            mInterleaved[0] = sequence[0] ? -mUnscrambled[0] : mUnscrambled[0];

            for(int j = 1; j < DATA_LENGTH; j++)
            {
                boolean flip = sequence[j] ^ sequence[j - Interleaver.getPrecodingDistance(j)];
                mInterleaved[j] = flip ? -mUnscrambled[j] : mUnscrambled[j];
            }
        }
        else
        {
            for(int k = 0; k < DATA_LENGTH; k++)
            {
                mInterleaved[k] = sequence[k] ? -mUnscrambled[k] : mUnscrambled[k];
            }
        }
    }

    /**
     * Decodes the frame as a data frame.
     * @param frame soft symbols (160)
     * @param scr scrambling parameter 0 - 127
     * @param timestamp of the frame
     * @return decoded data frame
     */
    public Frame decodeData(float[] frame, int scr, long timestamp)
    {
        prepare(frame);
        return decodeDataPrepared(scr, timestamp);
    }

    private Frame decodeDataPrepared(int scr, long timestamp)
    {
        descramble(scr);
        Interleaver.deinterleave(mInterleaved, Interleaver.getTable(mBand, false), 0, DATA_LENGTH,
            mCoded);
        boolean[] block1 = Viterbi.decodeTailBiting(mCoded, 0, BLOCK_1_BITS);
        boolean[] block2 = Viterbi.decodeTerminated(mCoded, CODED_BLOCK_1_LENGTH, BLOCK_2_BITS);

        boolean[] d = new boolean[74];
        System.arraycopy(block1, 0, d, 0, BLOCK_1_BITS);
        System.arraycopy(block2, 0, d, BLOCK_1_BITS, 48);

        //Discriminator (d0) is 1 for a data frame and the two tail bits are zero
        boolean valid = d[0] && !block2[48] && !block2[49] && TetrapolCRC.checkData(d);
        int corrected = Viterbi.countCorrections(block1, true, mCoded, 0) +
            Viterbi.countCorrections(block2, false, mCoded, CODED_BLOCK_1_LENGTH);

        boolean[] payload = new boolean[Frame.DATA_PAYLOAD_LENGTH];
        System.arraycopy(d, 1, payload, 0, Frame.DATA_PAYLOAD_LENGTH);
        return new Frame(FrameType.DATA, payload, valid, corrected, scr, timestamp);
    }

    /**
     * Decodes the frame as a voice frame.
     * @param frame soft symbols (160)
     * @param scr scrambling parameter 0 - 127
     * @param timestamp of the frame
     * @return decoded voice frame
     */
    public Frame decodeVoice(float[] frame, int scr, long timestamp)
    {
        prepare(frame);
        return decodeVoicePrepared(scr, timestamp);
    }

    private Frame decodeVoicePrepared(int scr, long timestamp)
    {
        descramble(scr);
        Interleaver.deinterleave(mInterleaved, Interleaver.getTable(mBand, true), 0, DATA_LENGTH,
            mCoded);
        boolean[] block1 = Viterbi.decodeTailBiting(mCoded, 0, BLOCK_1_BITS);
        boolean valid = !block1[0] && TetrapolCRC.checkVoice(block1);
        int corrected = Viterbi.countCorrections(block1, true, mCoded, 0);

        boolean[] payload = new boolean[Frame.VOICE_PAYLOAD_LENGTH];
        //b0 - b21: protected voice bits v0 - v19 and the associated signalling bits
        System.arraycopy(block1, 1, payload, 0, 22);

        //b22 - b121: unprotected voice bits v20 - v119 (c52 - c151)
        for(int j = CODED_BLOCK_1_LENGTH; j < DATA_LENGTH; j++)
        {
            payload[j - 30] = mCoded[j] > 0;
        }

        return new Frame(FrameType.VOICE, payload, valid, corrected, scr, timestamp);
    }

    /**
     * Decodes the frame as a data frame, and when that fails the CRC and voice frames are allowed, as a voice frame.
     * @param frame soft symbols (160)
     * @param scr scrambling parameter
     * @param allowVoice true for a traffic channel where voice frames are expected
     * @param timestamp of the frame
     * @return decoded frame, which may be invalid
     */
    public Frame decode(float[] frame, int scr, boolean allowVoice, long timestamp)
    {
        prepare(frame);
        Frame data = decodeDataPrepared(scr, timestamp);

        if(data.isValid() || !allowVoice)
        {
            return data;
        }

        Frame voice = decodeVoicePrepared(scr, timestamp);

        if(voice.isValid())
        {
            return voice;
        }

        return data;
    }

    /**
     * Identifies the scrambling parameters that produce a valid data frame (or voice frame when allowed).  Used to
     * detect the scrambling parameter of a channel.
     * @param frame soft symbols (160)
     * @param allowVoice to also test the frame as a voice frame
     * @param valid array (128) that is set true for each scrambling parameter that produces a valid frame
     * @return count of scrambling parameters that produce a valid frame
     */
    public int findScramblingParameters(float[] frame, boolean allowVoice, boolean[] valid)
    {
        prepare(frame);
        int count = 0;

        for(int scr = 0; scr < Scrambler.SCRAMBLING_PARAMETER_COUNT; scr++)
        {
            valid[scr] = decodeDataPrepared(scr, 0).isValid() ||
                (allowVoice && decodeVoicePrepared(scr, 0).isValid());

            if(valid[scr])
            {
                count++;
            }
        }

        return count;
    }
}
