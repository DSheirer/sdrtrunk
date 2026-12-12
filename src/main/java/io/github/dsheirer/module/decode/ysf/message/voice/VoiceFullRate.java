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

package io.github.dsheirer.module.decode.ysf.message.voice;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedIMBEFrame;

/**
 * Voice full rate (VW) voice: 144-bit full rate (7200 bps) vocoder frames with the same channel coding and
 * interleaving as the P25 phase 1 IMBE voice frames.  Communication frames carry five frames, except the sub-header
 * frame (CC0) that follows the header, which carries two.
 */
public class VoiceFullRate extends YSFVoice
{
    private static final int FRAME_LENGTH = 144;
    private List<CorrectedIMBEFrame> mCorrectedAudioFrames;

    /**
     * Constructs an instance
     * @param message with the 144-bit voice channel (VCH) frames
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the frame information is valid
     */
    public VoiceFullRate(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp,
                         boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.VOICE_FULL_RATE;
    }

    @Override
    public boolean isHalfRate()
    {
        return false;
    }

    @Override
    protected List<byte[]> createAudioFrames()
    {
        List<byte[]> frames = new ArrayList<>();

        for(int x = 0; x < getMessage().size() / FRAME_LENGTH; x++)
        {
            frames.add(getMessage().getSubMessage(x * FRAME_LENGTH, (x + 1) * FRAME_LENGTH).toByteArray());
        }

        return frames;
    }

    /**
     * Error corrected audio frames, created once and cached.
     */
    public synchronized List<CorrectedIMBEFrame> getCorrectedAudioFrames()
    {
        if(mCorrectedAudioFrames == null)
        {
            List<CorrectedIMBEFrame> corrected = new ArrayList<>();

            for(byte[] frame : getAudioFrames())
            {
                corrected.add(CorrectedIMBEFrame.correct(frame));
            }

            mCorrectedAudioFrames = corrected;
        }

        return mCorrectedAudioFrames;
    }
}
