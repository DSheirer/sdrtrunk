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

package io.github.dsheirer.module.decode.dstar.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.JmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import jmbe.frame.CorrectedDStarFrame;

/**
 * D-STAR audio module: converts the AMBE (3600 x 2400) vocoder frame of each voice frame to audio with the JMBE library,
 * version 3.2.0 or later.
 */
public class DSTARAudioModule extends JmbeAudioModule
{
    private static final String DSTAR_CODEC = "AMBE 3600 x 2400";
    private static final String JMBE_VERSION_ADVICE = "D-STAR audio requires JMBE library version 3.2.0 or later.  " +
        "Use the JMBE Creator to create the latest version of the library";
    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private boolean mData;

    /**
     * Constructs an instance
     * @param settings for audio
     * @param aliasList for the channel
     */
    public DSTARAudioModule(Settings settings, AliasList aliasList)
    {
        super(settings, aliasList, DEFAULT_TIMESLOT);
    }

    @Override
    protected String getCodecName()
    {
        return DSTAR_CODEC;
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
        getIdentifierCollection().clear();
        mData = false;
    }

    @Override
    public void start()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof VoiceFrame voice)
        {
            //A data transmission carries data in place of the vocoder frames
            if(hasAudioCodec() && !mData)
            {
                byte[] frame = voice.getAudioFrame();

                //Only error correct the frame in sdrtrunk when the JMBE library (version 3+) can synthesize from it
                CorrectedDStarFrame correctedFrame = isCorrectedFrameSupported() ?
                    CorrectedDStarFrame.correct(frame) : null;
                addAudio(getAudio(frame, correctedFrame));

                if(correctedFrame != null)
                {
                    addVoiceFrameErrors(correctedFrame.getErrors()[0]);
                }
            }
        }
        else if(message instanceof HeaderMessage header)
        {
            //A new transmission can follow without an end pattern (ie end pattern not received)
            if(!header.isSlowData())
            {
                endTransmission();
            }

            if(header.isValid())
            {
                mData = header.isData();
            }
        }
        else if(message instanceof EndOfTransmission || message instanceof SyncLossMessage)
        {
            endTransmission();
        }
    }

    private void endTransmission()
    {
        closeAudioSegment();
        mData = false;
    }

    /**
     * Closes the audio segment when the decoder state squelches the channel.
     */
    public class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getSquelchState() == SquelchState.SQUELCH)
            {
                closeAudioSegment();
            }
        }
    }
}
