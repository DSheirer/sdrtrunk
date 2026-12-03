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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;

/**
 * Decides whether a ProVoice call is encrypted from the initialization vector (IV) field of its voice frames.
 *
 * Every frame of an encrypted transmission is encrypted and every frame of a clear one is clear, so the first 3
 * consecutive frames that agree decide it.  The decision holds until the tracker is reset at the end of the
 * transmission: when the voice frames stop or the site drops the channel.  A clear transmission on a weak signal has
 * runs of frames with the voice marker and a non-clear IV field, 5 in a row have been seen, and they don't change
 * the decision.
 */
public class EDACSProVoiceEncryptionTracker
{
    public static final int DECISION_FRAMES = 3;
    private int mConsecutiveFrames = 0;
    private boolean mLastFrameEncrypted = false;
    private boolean mDecided = false;
    private boolean mEncrypted = false;

    /**
     * Processes a voice frame.
     * @param message voice frame
     * @return true if the call is encrypted, including from this frame
     */
    public boolean process(VoiceMessage message)
    {
        if(!mDecided)
        {
            boolean encrypted = message.isEncrypted();
            mConsecutiveFrames = encrypted == mLastFrameEncrypted ? mConsecutiveFrames + 1 : 1;
            mLastFrameEncrypted = encrypted;

            if(mConsecutiveFrames >= DECISION_FRAMES)
            {
                mDecided = true;
                mEncrypted = encrypted;
            }
        }

        return mEncrypted;
    }

    /**
     * Indicates if the current call has been found to be encrypted.
     */
    public boolean isEncrypted()
    {
        return mEncrypted;
    }

    /**
     * Resets for the next transmission.
     */
    public void reset()
    {
        mConsecutiveFrames = 0;
        mLastFrameEncrypted = false;
        mDecided = false;
        mEncrypted = false;
    }
}
