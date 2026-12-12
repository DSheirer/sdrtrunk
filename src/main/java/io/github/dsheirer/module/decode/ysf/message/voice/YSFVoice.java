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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.util.ByteUtil;
import java.util.Collections;
import java.util.List;
import jmbe.frame.ICorrectedFrame;

/**
 * Base voice message: the vocoder frames (20 ms each) carried by a communication frame.
 */
public abstract class YSFVoice extends YSFMessage
{
    private List<byte[]> mAudioFrames;

    /**
     * Constructs an instance
     * @param message with the voice channel bits
     * @param frameInformation from the frame
     * @param timestamp of the frame
     * @param valid true if the frame information is valid
     */
    protected YSFVoice(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp,
                       boolean valid)
    {
        super(message, frameInformation, timestamp, valid);
    }

    /**
     * Creates the vocoder frames, as the JMBE library decodes them.
     */
    protected abstract List<byte[]> createAudioFrames();

    /**
     * Indicates if the audio frames are AMBE+2 half-rate (true) or IMBE full rate (false).
     */
    public abstract boolean isHalfRate();

    /**
     * Error corrected vocoder frames, in transmitted order, for JMBE library version 3+ synthesis.
     */
    public abstract List<? extends ICorrectedFrame> getCorrectedAudioFrames();

    /**
     * Vocoder frames, in transmitted order.
     */
    public synchronized List<byte[]> getAudioFrames()
    {
        if(mAudioFrames == null)
        {
            mAudioFrames = createAudioFrames();
        }

        return mAudioFrames;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(getMessageType());

        for(byte[] frame : getAudioFrames())
        {
            sb.append(" ").append(ByteUtil.toHexString(frame));
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
