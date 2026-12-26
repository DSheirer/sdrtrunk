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

package io.github.dsheirer.module.decode.dpmr.message.payload;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import io.github.dsheirer.util.ByteUtil;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import jmbe.frame.CorrectedAMBEFrame;

/**
 * Voice traffic channel (TCH) of a superframe payload frame: four 72-bit AMBE+2 (3600 x 2450) vocoder frames of 20 ms.
 * The TCH isn't scrambled or interleaved by dPMR: each 72-bit frame is the vocoder FEC frame in the bit order that the
 * JMBE library decodes (the same as DMR).
 */
public class VoicePayload extends DPMRMessage
{
    private static final int FRAME_LENGTH = 72;
    private static final int FRAME_COUNT = 4;
    private final int mFrameNumber;
    private List<byte[]> mAudioFrames;
    private List<CorrectedAMBEFrame> mCorrectedAudioFrames;

    /**
     * Constructs an instance
     * @param message 288-bit TCH content
     * @param timestamp of the frame
     * @param valid true if the frame's control channel is valid or the frame is part of an established call.  Random
     * data passes the vocoder frame Golay(24,12) check more than half the time, so the vocoder frames don't establish
     * validity by themselves.
     * @param frameNumber of the payload frame in the superframe (0 - 3), or -1 when unknown
     */
    public VoicePayload(CorrectedBinaryMessage message, long timestamp, boolean valid, int frameNumber)
    {
        super(message, timestamp, valid);
        mFrameNumber = frameNumber;
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.VOICE;
    }

    /**
     * Payload frame number in the superframe (0 - 3), or -1 when unknown.
     */
    public int getFrameNumber()
    {
        return mFrameNumber;
    }

    /**
     * The four vocoder frames (9 bytes, MSB first) in transmitted order.
     */
    public synchronized List<byte[]> getAudioFrames()
    {
        if(mAudioFrames == null)
        {
            List<byte[]> frames = new ArrayList<>();

            for(int x = 0; x < FRAME_COUNT; x++)
            {
                frames.add(getMessage().getSubMessage(x * FRAME_LENGTH, (x + 1) * FRAME_LENGTH).toByteArray());
            }

            mAudioFrames = frames;
        }

        return mAudioFrames;
    }

    /**
     * Error corrected vocoder frames, in transmitted order, for JMBE library version 3+ synthesis.
     */
    public synchronized List<CorrectedAMBEFrame> getCorrectedAudioFrames()
    {
        if(mCorrectedAudioFrames == null)
        {
            List<CorrectedAMBEFrame> corrected = new ArrayList<>();

            for(byte[] frame : getAudioFrames())
            {
                corrected.add(CorrectedAMBEFrame.correct(frame));
            }

            mCorrectedAudioFrames = corrected;
        }

        return mCorrectedAudioFrames;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(mFrameNumber >= 0)
        {
            sb.append(" FRAME:").append(mFrameNumber + 1);
        }

        for(int x = 0; x < FRAME_COUNT; x++)
        {
            sb.append(" ").append(ByteUtil.toHexString(getAudioFrames().get(x)));
            int errors = getCorrectedAudioFrames().get(x).getErrorCountTotal();

            if(errors > 0)
            {
                sb.append("[").append(errors).append("]");
            }
        }

        return sb.toString();
    }
}
