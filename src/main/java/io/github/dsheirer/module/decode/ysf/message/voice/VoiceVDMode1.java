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
import jmbe.frame.CorrectedAMBEFrame;

/**
 * V/D mode type 1 voice: five 72-bit AMBE+2 half-rate (3600 bps) frames with the vocoder's own error correction.
 */
public class VoiceVDMode1 extends YSFVoice
{
    private static final int FRAME_LENGTH = 72;
    private static final int FRAME_COUNT = 5;
    private List<CorrectedAMBEFrame> mCorrectedAudioFrames;

    /**
     * Constructs an instance
     * @param message with the five 72-bit voice channel (VCH) frames
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the frame information is valid
     */
    public VoiceVDMode1(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp,
                        boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.VOICE_VD_MODE_1;
    }

    @Override
    public boolean isHalfRate()
    {
        return true;
    }

    @Override
    protected List<byte[]> createAudioFrames()
    {
        List<byte[]> frames = new ArrayList<>();

        for(int x = 0; x < FRAME_COUNT; x++)
        {
            frames.add(getMessage().getSubMessage(x * FRAME_LENGTH, (x + 1) * FRAME_LENGTH).toByteArray());
        }

        return frames;
    }

    /**
     * Error corrected audio frames, created once and cached.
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
}
