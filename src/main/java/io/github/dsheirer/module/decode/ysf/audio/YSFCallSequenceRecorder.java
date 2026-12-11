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

package io.github.dsheirer.module.decode.ysf.audio;

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.audio.codec.mbe.MBECallSequenceRecorder;
import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.identifier.YSFCallsignIdentifier;
import io.github.dsheirer.module.decode.ysf.identifier.YSFDigitalGroupIdentifier;
import io.github.dsheirer.module.decode.ysf.message.FrameIndicator;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.callsign.CallsignData1;
import io.github.dsheirer.module.decode.ysf.message.callsign.Destination;
import io.github.dsheirer.module.decode.ysf.message.callsign.Source;
import io.github.dsheirer.module.decode.ysf.message.voice.YSFVoice;
import io.github.dsheirer.settings.Settings;

/**
 * YSF MBE call sequence recorder.  Records each transmission's vocoder frames with the source callsign (FROM) and
 * Digital Group ID (TO).  The call type identifies the vocoder: AMBE+2 half-rate for V/D mode 1 and 2 (DN) or IMBE
 * full rate for voice full rate (VW) transmissions.
 */
public class YSFCallSequenceRecorder extends MBECallSequenceRecorder
{
    public static final String PROTOCOL = "YSF";
    public static final String CALL_TYPE_HALF_RATE = "AMBE+2 HALF RATE";
    public static final String CALL_TYPE_FULL_RATE = "IMBE FULL RATE";
    private static final long VOICE_FRAME_DURATION_MS = 20;
    private MBECallSequence mCallSequence;
    private int mDigitalGroupId = -1;

    /**
     * Constructs an instance
     *
     * @param settings to obtain the recording directory
     * @param channelFrequency for the channel to record
     * @param system defined by the user
     * @param site defined by the user
     */
    public YSFCallSequenceRecorder(Settings settings, long channelFrequency, String system, String site)
    {
        super(settings, channelFrequency, system, site);
    }

    @Override
    public void stop()
    {
        flush();
    }

    /**
     * Writes any partial call sequence
     */
    public void flush()
    {
        if(mCallSequence != null)
        {
            writeCallSequence(mCallSequence);
            mCallSequence = null;
        }

        mDigitalGroupId = -1;
    }

    @Override
    public void receive(IMessage message)
    {
        if(!(message instanceof YSFMessage ysf) || ysf.getFrameInformation() == null ||
            !ysf.getFrameInformation().isValid())
        {
            return;
        }

        FrameInformation fich = ysf.getFrameInformation();

        //A change in the digital group ID without a terminator starts a new call sequence
        if(mCallSequence != null && fich.getDigitalGroupId() != mDigitalGroupId)
        {
            flush();
        }

        if(fich.getFrameIndicator() == FrameIndicator.HEADER && mCallSequence != null && mCallSequence.hasAudio())
        {
            flush();
        }

        if(fich.getFrameIndicator() == FrameIndicator.TEST)
        {
            return;
        }

        if(ysf.isValid())
        {
            YSFCallsignIdentifier source = null;
            YSFCallsignIdentifier destination = null;

            if(ysf instanceof CallsignData1 csd1)
            {
                source = csd1.getSource();
                destination = csd1.getDestination();
            }
            else if(ysf instanceof Source sourceMessage)
            {
                source = sourceMessage.getSource();
            }
            else if(ysf instanceof Destination destinationMessage)
            {
                destination = destinationMessage.getDestination();
            }

            if(source != null && source.isValid())
            {
                getCallSequence(fich).setFromIdentifier(source.getValue());
            }

            //A destination callsign (individual call) takes precedence over the digital group ID
            if(destination != null && destination.isValid())
            {
                getCallSequence(fich).setToIdentifier(destination.getValue());
            }
        }

        if(ysf instanceof YSFVoice voice)
        {
            MBECallSequence sequence = getCallSequence(fich);
            sequence.setCallType(voice.isHalfRate() ? CALL_TYPE_HALF_RATE : CALL_TYPE_FULL_RATE);
            long timestamp = voice.getTimestamp();

            for(byte[] frame : voice.getAudioFrames())
            {
                sequence.addVoiceFrame(timestamp, BinaryMessage.from(frame).toHexString());
                timestamp += VOICE_FRAME_DURATION_MS;
            }
        }

        if(fich.getFrameIndicator() == FrameIndicator.TERMINATOR)
        {
            flush();
        }
    }

    /**
     * Gets or creates the call sequence for the transmission.
     */
    private MBECallSequence getCallSequence(FrameInformation fich)
    {
        if(mCallSequence == null)
        {
            mCallSequence = new MBECallSequence(PROTOCOL);
            mDigitalGroupId = fich.getDigitalGroupId();
            mCallSequence.setToIdentifier(YSFDigitalGroupIdentifier.createTo(mDigitalGroupId));
        }

        return mCallSequence;
    }
}
