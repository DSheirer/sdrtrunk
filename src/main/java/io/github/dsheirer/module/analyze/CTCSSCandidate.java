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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSDetector;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSMessage;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Continuous tone coded squelch (CTCSS) candidate.  The detector looks for any standard tone in 512 sample (64 ms)
 * blocks of the FM demodulated audio.  The low frequency content of digital signals and noise makes the detector
 * report a tone in scattered blocks, while a real tone persists, so a block counts as a valid message only once the
 * same tone has been detected in at least 8 consecutive blocks (half a second).
 */
public class CTCSSCandidate extends ProtocolCandidate
{
    private static final int BLOCK_SIZE = 512;
    private static final int MIN_RUN = 8;
    private CTCSSCode mRunCode;
    private int mRunLength;
    private CTCSSDetector mDetector;
    private final float[] mBlock = new float[BLOCK_SIZE];
    private int mBlockPointer;

    /**
     * Constructs an instance
     * @param confidenceCount of detected blocks for a 95% score
     */
    public CTCSSCandidate(double confidenceCount)
    {
        super("CTCSS", CandidateGroup.SIGNALING, confidenceCount, (message, details) -> {
            if(message instanceof CTCSSMessage ctcss && ctcss.getCTCSSCode() != null)
            {
                details.add("Tone", ctcss.getCTCSSCode().getFrequency() + " Hz");
            }
        });
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mDetector = new CTCSSDetector(new ArrayList<>(CTCSSCode.STANDARD_CODES), true);
        mBlockPointer = 0;
    }

    @Override
    protected void processAudio(float[] audio)
    {
        int offset = 0;

        while(offset < audio.length)
        {
            int count = Math.min(audio.length - offset, BLOCK_SIZE - mBlockPointer);
            System.arraycopy(audio, offset, mBlock, mBlockPointer, count);
            mBlockPointer += count;
            offset += count;

            if(mBlockPointer == BLOCK_SIZE && mDetector != null)
            {
                mBlockPointer = 0;
                CTCSSMessage message = mDetector.process(Arrays.copyOf(mBlock, BLOCK_SIZE));

                CTCSSCode code = message != null && !message.getMutedStatus() ? message.getCTCSSCode() : null;

                if(code == null || code == CTCSSCode.UNKNOWNH || code == CTCSSCode.UNKNOWNL)
                {
                    mRunCode = null;
                    mRunLength = 0;
                    continue;
                }

                mRunLength = code == mRunCode ? mRunLength + 1 : 1;
                mRunCode = code;

                if(mRunLength >= MIN_RUN)
                {
                    receiveMessage(message);
                }
            }
        }
    }

    @Override
    public void stop()
    {
        mDetector = null;
    }
}
