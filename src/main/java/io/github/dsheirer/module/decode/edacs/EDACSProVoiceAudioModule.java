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

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.JmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.EndOfTransmission;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import java.util.List;
import jmbe.frame.CorrectedProVoiceFrame;

/**
 * Audio module for EDACS ProVoice traffic channels.  Converts the 4 IMBE 7100 voice frames of each ProVoice voice
 * message to audio with the JMBE library's PROVOICE codec, which is in JMBE version 3.0.0 and later.
 */
public class EDACSProVoiceAudioModule extends JmbeAudioModule
{
    private static final String PROVOICE_CODEC = "PROVOICE";
    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private final EDACSProVoiceEncryptionTracker mEncryptionTracker = new EDACSProVoiceEncryptionTracker();

    public EDACSProVoiceAudioModule(Settings settings, AliasList aliasList)
    {
        super(settings, aliasList, DEFAULT_TIMESLOT);
    }

    @Override
    protected String getCodecName()
    {
        return PROVOICE_CODEC;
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
        mEncryptionTracker.reset();
    }

    @Override
    public void start()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof SyncLossMessage || message instanceof EndOfTransmission)
        {
            //The transmission ended, and the next one on this traffic channel can be clear.  The squelch does not
            //say so: the channel state stays ENCRYPTED, and squelched, after an encrypted transmission, so no
            //squelch event follows that transmission or the ones after it.  Audio is not held back by the squelch.
            closeAudioSegment();
            mEncryptionTracker.reset();
        }
        else if(hasAudioCodec() && message instanceof VoiceMessage voice)
        {
            //Encrypted voice is never played: neither a frame whose IV field is encrypted (before the call has enough
            //consecutive encrypted frames to be called encrypted) nor any frame once the call is found encrypted.
            if(mEncryptionTracker.process(voice) || voice.isEncrypted())
            {
                return;
            }

            List<byte[]> frames = voice.getIMBEFrames();

            //Only error correct the frames in sdrtrunk when the JMBE library (version 3+) can synthesize from them
            List<CorrectedProVoiceFrame> correctedFrames = isCorrectedFrameSupported() ?
                voice.getCorrectedIMBEFrames() : null;

            for(int x = 0; x < frames.size(); x++)
            {
                addAudio(getAudio(frames.get(x), correctedFrames != null ? correctedFrames.get(x) : null));
            }
        }
    }

    public class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getSquelchState() == SquelchState.SQUELCH)
            {
                closeAudioSegment();
                mEncryptionTracker.reset();
            }
        }
    }
}
