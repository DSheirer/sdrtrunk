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

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.audio.codec.mbe.MBECallSequenceRecorder;
import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.CommunicationsStartHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.CallAddressTracker;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.module.decode.dpmr.message.payload.VoicePayload;
import io.github.dsheirer.settings.Settings;

/**
 * Records the AMBE+2 vocoder frames of each dPMR call to an MBE call sequence (JSON) file.
 */
public class DPMRCallSequenceRecorder extends MBECallSequenceRecorder
{
    public static final String PROTOCOL = "DPMR";
    private static final long VOICE_FRAME_DURATION_MS = 20;
    //A gap of this duration without voice ends the call sequence when the end frame is missed
    private static final long CALL_TIMEOUT_MS = 1000;
    private final CallAddressTracker mCallAddressTracker = new CallAddressTracker();
    private MBECallSequence mCallSequence;
    private long mLastVoiceTimestamp;

    /**
     * Constructs an instance
     * @param settings for the recording directory
     * @param channelFrequency of the channel
     * @param system name
     * @param site name
     */
    public DPMRCallSequenceRecorder(Settings settings, long channelFrequency, String system, String site)
    {
        super(settings, channelFrequency, system, site);
    }

    @Override
    public void stop()
    {
        flush();
    }

    /**
     * Writes the current call sequence and resets for the next call.
     */
    public void flush()
    {
        if(mCallSequence != null)
        {
            writeCallSequence(mCallSequence);
            mCallSequence = null;
        }

        mCallAddressTracker.reset();
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof CommunicationsStartHeader header && header.isValid() && !header.isPowersave())
        {
            if(mCallSequence != null && mCallSequence.hasAudio())
            {
                flush();
            }

            if(header.getCommunicationMode().isVoice())
            {
                MBECallSequence sequence = getCallSequence();
                sequence.setFromIdentifier(String.valueOf(header.getCallingParty().getValue()));
                sequence.setToIdentifier(String.valueOf(header.getCalledParty().getValue()));
            }
        }
        else if(message instanceof ControlChannel controlChannel && controlChannel.isValid() &&
            controlChannel.getCommunicationMode().isVoice())
        {
            mCallAddressTracker.update(controlChannel);
            MBECallSequence sequence = getCallSequence();

            if(sequence.getFromIdentifier() == null && mCallAddressTracker.hasCallingParty())
            {
                sequence.setFromIdentifier(String.valueOf(mCallAddressTracker.getCallingParty()));
            }

            if(sequence.getToIdentifier() == null && mCallAddressTracker.hasCalledParty())
            {
                sequence.setToIdentifier(String.valueOf(mCallAddressTracker.getCalledParty()));
            }
        }
        else if(message instanceof VoicePayload voice && voice.isValid())
        {
            if(mCallSequence != null && mCallSequence.hasAudio() &&
                voice.getTimestamp() - mLastVoiceTimestamp > CALL_TIMEOUT_MS)
            {
                flush();
            }

            MBECallSequence sequence = getCallSequence();
            long timestamp = voice.getTimestamp();

            for(byte[] frame : voice.getAudioFrames())
            {
                sequence.addVoiceFrame(timestamp, BinaryMessage.from(frame).toHexString());
                timestamp += VOICE_FRAME_DURATION_MS;
            }

            mLastVoiceTimestamp = voice.getTimestamp();
        }
        else if(message instanceof EndFrame)
        {
            flush();
        }
        else if(message instanceof SyncLossMessage && mCallSequence != null && mCallSequence.hasAudio() &&
            message.getTimestamp() - mLastVoiceTimestamp > CALL_TIMEOUT_MS)
        {
            flush();
        }
    }

    /**
     * Current call sequence, created as needed.
     */
    private MBECallSequence getCallSequence()
    {
        if(mCallSequence == null)
        {
            mCallSequence = new MBECallSequence(PROTOCOL);
            mCallSequence.setCallType(CALL_TYPE_GROUP);
        }

        return mCallSequence;
    }
}
