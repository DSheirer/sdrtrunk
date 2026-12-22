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

package io.github.dsheirer.module.decode.tetrapol.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.JmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.message.link.VoiceChannelSignalling;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import jmbe.frame.CorrectedTetrapolFrame;

/**
 * TETRAPOL audio module: converts the RP-CELP speech segment (20 ms) of each voice frame to audio with the JMBE library,
 * version 3.3.0 or later.
 *
 * Audio is only decoded while the squelch is open.  The channel state opens the squelch when the decoder state reports a
 * call, which isn't the case for an encrypted call.
 */
public class TetrapolAudioModule extends JmbeAudioModule
{
    private static final String TETRAPOL_CODEC = "TETRAPOL";
    private static final String JMBE_VERSION_ADVICE = "TETRAPOL audio requires JMBE library version 3.3.0 or later.  " +
        "Use the JMBE Creator to create the latest version of the library";
    /**
     * Longest gap between voice frames that is filled to keep the timing of the speech (200 ms)
     */
    private static final int MAX_FILL_FRAMES = 10;
    /**
     * Voice quality error count for a missed voice frame
     */
    private static final int MISSED_FRAME_ERRORS = 2;
    private static final byte[] EMPTY_FRAME = new byte[CorrectedTetrapolFrame.FRAME_LENGTH_BYTES];

    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private boolean mUnsquelched;
    //Indicates that the current audio segment has audio, so that a gap before the first voice frame isn't filled
    private boolean mHasAudio;

    /**
     * Constructs an instance
     * @param settings for the JMBE library location
     * @param aliasList for the channel
     */
    public TetrapolAudioModule(Settings settings, AliasList aliasList)
    {
        super(settings, aliasList, DEFAULT_TIMESLOT);
    }

    @Override
    protected String getCodecName()
    {
        return TETRAPOL_CODEC;
    }

    @Override
    protected String getUnsupportedCodecAdvice()
    {
        return JMBE_VERSION_ADVICE;
    }

    @Override
    public Listener<SquelchStateEvent> getSquelchStateListener()
    {
        return mSquelchStateListener;
    }

    @Override
    public void reset()
    {
        mUnsquelched = false;
    }

    @Override
    public void start()
    {
    }

    @Override
    protected void closeAudioSegment()
    {
        super.closeAudioSegment();
        mHasAudio = false;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof VoiceFrame voice)
        {
            if(mUnsquelched && voice.isValid() && hasAudioCodec() && isCorrectedFrameSupported())
            {
                processVoice(voice);
            }
        }
        else if(message instanceof SyncLossMessage ||
            (message instanceof VoiceChannelSignalling signalling && signalling.isValid() && signalling.isStartSpeech()))
        {
            //A new transmission can follow without the channel free signalling (ie it was not received)
            closeAudioSegment();
        }
    }

    /**
     * Decodes the voice frame to audio.  The voice frames that were missed since the previous one are passed to the codec
     * as bad frames, which it replaces with silence.
     */
    private void processVoice(VoiceFrame voice)
    {
        if(mHasAudio)
        {
            int fill = Math.min(voice.getMissedFrames(), MAX_FILL_FRAMES);

            for(int x = 0; x < fill; x++)
            {
                addAudio(getAudio(null, CorrectedTetrapolFrame.fromSpeechBits(EMPTY_FRAME, true)));
                addVoiceFrameErrors(MISSED_FRAME_ERRORS);
            }
        }

        addAudio(getAudio(null, CorrectedTetrapolFrame.fromSpeechBits(voice.getVoiceBytes(), false)));
        addVoiceFrameErrors(0);
        mHasAudio = true;
    }

    /**
     * Closes the audio segment and resets the codec when the squelch closes at the end of a call
     */
    public class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getSquelchState() == SquelchState.UNSQUELCH)
            {
                mUnsquelched = true;
            }
            else if(event.getSquelchState() == SquelchState.SQUELCH)
            {
                mUnsquelched = false;
                closeAudioSegment();
            }
        }
    }
}
