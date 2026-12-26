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

package io.github.dsheirer.module.decode.dpmr.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.AmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.module.decode.dpmr.message.payload.VoicePayload;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import java.util.List;
import jmbe.frame.ICorrectedFrame;

/**
 * dPMR audio module: converts the AMBE+2 (3600 x 2450) vocoder frames of the voice payloads to audio with the JMBE
 * library.
 */
public class DPMRAudioModule extends AmbeAudioModule
{
    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();

    /**
     * Constructs an instance
     * @param settings for audio
     * @param aliasList for the channel
     */
    public DPMRAudioModule(Settings settings, AliasList aliasList)
    {
        super(settings, aliasList, 0);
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
    }

    @Override
    public void start()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!hasAudioCodec())
        {
            return;
        }

        if(message instanceof VoicePayload voice && voice.isValid())
        {
            List<byte[]> frames = voice.getAudioFrames();

            //Only error correct the frames in sdrtrunk when the JMBE library (version 3+) can synthesize from them
            List<? extends ICorrectedFrame> correctedFrames = isCorrectedFrameSupported() ?
                voice.getCorrectedAudioFrames() : null;

            for(int x = 0; x < frames.size(); x++)
            {
                addAudio(getAudio(frames.get(x), correctedFrames != null ? correctedFrames.get(x) : null));
            }
        }
        else if(message instanceof EndFrame)
        {
            closeAudioSegment();
        }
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
