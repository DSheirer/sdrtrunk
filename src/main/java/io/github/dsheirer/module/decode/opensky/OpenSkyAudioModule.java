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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.AmbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Audio for the calls in one OpenSky timeslot.  The decoder state opens the squelch for a call.  Voice is held for the first
 * three packets, about 350 ms, until the vocoder is detected.  Calls with the older vocoder, and
 * encrypted calls, are silent.
 *
 * The decoder state must receive each message before this module, so that the squelch is already open, or closed, for it.
 */
public class OpenSkyAudioModule extends AmbeAudioModule
{
    private static final Logger LOG = LoggerFactory.getLogger(OpenSkyAudioModule.class);
    private static final int SILENCE_SAMPLES = 160;
    private final SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private final VocoderDetector mDetector = new VocoderDetector();
    private final List<VoicePacket> mQueue = new ArrayList<>();
    //Most recent packet while the squelch was closed.  A call without a header is confirmed by its second packet.
    private VoicePacket mUnconfirmed;
    private long mUnconfirmedTime;
    private int mCallNumber;
    private boolean mUnsquelched;

    /**
     * Constructs an instance
     * @param settings for the JMBE library
     * @param aliasList for the channel
     * @param timeslot 1 to 4
     */
    public OpenSkyAudioModule(Settings settings, AliasList aliasList, int timeslot)
    {
        super(settings, aliasList, timeslot);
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
        mUnconfirmed = null;
        endCall();
    }

    @Override
    public void start()
    {
    }

    @Override
    public void receive(IMessage message)
    {
        if(!hasAudioCodec() || !(message instanceof OpenSkyMessage slot))
        {
            return;
        }

        if(!slot.isContiguous())
        {
            //The timeslot numbers can have changed
            mUnconfirmed = null;
        }

        VoicePacket voice = slot.getVoicePacket();

        if(voice == null || slot.getTimeslot() != getTimeslot())
        {
            return;
        }

        if(mUnsquelched && (mCallNumber == 0 || mCallNumber == voice.getCallNumber()))
        {
            VoicePacket previous = mUnconfirmed;
            mUnconfirmed = null;

            if(mCallNumber == 0 && previous != null && previous.getCallNumber() == voice.getCallNumber() &&
                slot.getTimestamp() - mUnconfirmedTime <= OpenSkyDecoderState.CALL_TIMEOUT)
            {
                process(previous, null);
            }

            mCallNumber = voice.getCallNumber();
            process(voice, slot.getHeader());
        }
        else
        {
            //Noise, or the first packet of a call that the decoder state hasn't confirmed
            mUnconfirmed = voice;
            mUnconfirmedTime = slot.getTimestamp();
        }
    }

    private void process(VoicePacket voice, Header header)
    {
        if(voice.isEncrypted())
        {
            mQueue.clear();
            return;
        }

        mDetector.add(voice, header);

        switch(mDetector.getVocoder())
        {
            case UNKNOWN -> mQueue.add(voice);
            case AMBE_PLUS_2 -> {
                mQueue.add(voice);
                playQueue();
            }
            case OLDER -> mQueue.clear();
        }
    }

    private void playQueue()
    {
        for(VoicePacket voice : mQueue)
        {
            for(int x = 0; x < voice.getFrameCount(); x++)
            {
                long frame = voice.getFrameBits(x);

                try
                {
                    addAudio(AmbeFrame.isSilence(frame) ? new float[SILENCE_SAMPLES] :
                        getAudio(AmbeFrame.convert(frame), null));
                    //The packet code corrected any errors
                    addVoiceFrameErrors(0);
                }
                catch(Exception e)
                {
                    LOG.error("Error synthesizing OpenSky audio - continuing [" + e.getMessage() + "]");
                }
            }
        }

        mQueue.clear();
    }

    /** Ends the audio of the call, after playing a call that was too short to be certain of the vocoder. */
    private void endCall()
    {
        if(!mQueue.isEmpty() && mDetector.getLikely() == VocoderDetector.Vocoder.AMBE_PLUS_2)
        {
            playQueue();
        }

        mQueue.clear();
        mDetector.reset();
        mCallNumber = 0;
        closeAudioSegment();
    }

    private class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getTimeslot() == getTimeslot())
            {
                mUnsquelched = event.getSquelchState() == SquelchState.UNSQUELCH;

                if(!mUnsquelched)
                {
                    endCall();
                }
            }
        }
    }
}
