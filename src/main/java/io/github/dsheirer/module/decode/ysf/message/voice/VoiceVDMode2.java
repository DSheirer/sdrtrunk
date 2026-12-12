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
import io.github.dsheirer.module.decode.ysf.coding.AmbeFrameBuilder;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedAMBEFrame;

/**
 * V/D mode type 2 (DN) voice: five AMBE+2 half-rate vectors of 49 voice parameter bits that YSF protects by sending
 * the first 27 bits three times.  The audio frames are rebuilt as 72-bit AMBE+2 frames for the JMBE library.
 */
public class VoiceVDMode2 extends YSFVoice
{
    private static final int PARAMETER_LENGTH = 49;
    private static final int FRAME_COUNT = 5;
    private List<CorrectedAMBEFrame> mCorrectedAudioFrames;

    /**
     * Constructs an instance
     * @param message with the five 49-bit voice parameter vectors, recovered from their repeated copies
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the frame information is valid
     */
    public VoiceVDMode2(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp,
                        boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.VOICE_VD_MODE_2;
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
            frames.add(AmbeFrameBuilder.build(getMessage(), x * PARAMETER_LENGTH));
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
