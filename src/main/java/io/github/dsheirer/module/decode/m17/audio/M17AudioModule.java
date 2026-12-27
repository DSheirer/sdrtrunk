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

package io.github.dsheirer.module.decode.m17.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.AbstractAudioModule;
import io.github.dsheirer.audio.codec.codec2.Codec2Decoder;
import io.github.dsheirer.audio.codec.codec2.Codec2Mode;
import io.github.dsheirer.audio.squelch.ISquelchStateListener;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageListener;
import io.github.dsheirer.module.decode.m17.message.DataType;
import io.github.dsheirer.module.decode.m17.message.EndOfTransmission;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.m17.message.StreamFrame;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.List;

/**
 * M17 audio module: Codec 2 voice at 3200 (voice) or 1600 (voice and data) bits per second.  The codec is built in, so
 * M17 audio doesn't require the JMBE library.
 */
public class M17AudioModule extends AbstractAudioModule implements Listener<IMessage>, IMessageListener,
    ISquelchStateListener
{
    //Late entry voice frames to hold until the link setup is assembled, which takes at least 6 frames
    private static final int MAXIMUM_QUEUED_FRAMES = 18;
    private static final int SAMPLES_PER_FRAME = 320;
    private final Codec2Decoder mDecoder3200 = new Codec2Decoder(Codec2Mode.MODE_3200);
    private final Codec2Decoder mDecoder1600 = new Codec2Decoder(Codec2Mode.MODE_1600);
    private final List<StreamFrame> mQueuedFrames = new ArrayList<>();
    private boolean mAudioActive;

    /**
     * Constructs an instance
     * @param aliasList for the current channel
     */
    public M17AudioModule(AliasList aliasList)
    {
        super(aliasList);
    }

    @Override
    public Listener<IMessage> getMessageListener()
    {
        return this;
    }

    @Override
    public Listener<SquelchStateEvent> getSquelchStateListener()
    {
        return event -> {
            if(event.getSquelchState() == SquelchState.SQUELCH)
            {
                endTransmission();
            }
        };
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
    public void stop()
    {
        endTransmission();
        super.stop();
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof StreamFrame frame)
        {
            processStream(frame);
        }
        else if(message instanceof EndOfTransmission ||
            (message instanceof LinkSetup linkSetup && linkSetup.isValid() && !linkSetup.isLateEntry()))
        {
            endTransmission();
        }
    }

    private void processStream(StreamFrame frame)
    {
        if(!frame.isValid())
        {
            //Silence in place of a lost frame, to keep the timing of the voice
            if(mAudioActive)
            {
                addAudio(new float[SAMPLES_PER_FRAME]);
            }

            return;
        }

        LinkSetup linkSetup = frame.getLinkSetup();

        if(linkSetup == null)
        {
            if(mQueuedFrames.size() >= MAXIMUM_QUEUED_FRAMES)
            {
                mQueuedFrames.removeFirst();
            }

            mQueuedFrames.add(frame);
        }
        else
        {
            if(frame.hasAudio())
            {
                for(StreamFrame queued: mQueuedFrames)
                {
                    decode(queued.getPayload(), linkSetup.getDataType());
                }

                decode(frame.getPayload(), linkSetup.getDataType());
            }

            mQueuedFrames.clear();
        }

        if(frame.isEndOfStream())
        {
            endTransmission();
        }
    }

    private void decode(byte[] payload, DataType dataType)
    {
        if(dataType == DataType.VOICE)
        {
            addAudio(mDecoder3200.decode(payload, 0));
            addAudio(mDecoder3200.decode(payload, Codec2Mode.FRAME_LENGTH_BYTES));
        }
        else
        {
            //The second half of the payload is data
            addAudio(mDecoder1600.decode(payload, 0));
        }

        mAudioActive = true;
    }

    /**
     * Closes the audio segment and prepares for the next transmission
     */
    private void endTransmission()
    {
        closeAudioSegment();
        mQueuedFrames.clear();
        mDecoder3200.reset();
        mDecoder1600.reset();
        mAudioActive = false;
    }
}
