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

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.audio.codec.mbe.MBECallSequenceRecorder;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.util.ByteUtil;

/**
 * D-STAR MBE call sequence recorder.  Records the voice codec frames of each transmission with the source (FROM) and
 * destination (TO) callsigns.
 */
public class DSTARCallSequenceRecorder extends MBECallSequenceRecorder
{
    public static final String PROTOCOL = "DSTAR";
    public static final String CALL_TYPE = "AMBE 3600 x 2400";
    private MBECallSequence mCallSequence;

    /**
     * Constructs an instance
     * @param settings to obtain the recording directory
     * @param channelFrequency for the channel to record
     * @param system defined by the user
     * @param site defined by the user
     */
    public DSTARCallSequenceRecorder(Settings settings, long channelFrequency, String system, String site)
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
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof HeaderMessage header)
        {
            if(!header.isSlowData())
            {
                flush();
            }

            if(header.isValid())
            {
                getCallSequence().setFromIdentifier(header.getSource().getValue());
                getCallSequence().setToIdentifier(header.getDestination().getValue());
            }
        }
        else if(message instanceof VoiceFrame voice)
        {
            getCallSequence().addVoiceFrame(voice.getTimestamp(), ByteUtil.toHexString(voice.getAudioFrame()));
        }
        else if(message instanceof EndOfTransmission || message instanceof SyncLossMessage)
        {
            flush();
        }
    }

    /**
     * Gets or creates the call sequence for the transmission.
     */
    private MBECallSequence getCallSequence()
    {
        if(mCallSequence == null)
        {
            mCallSequence = new MBECallSequence(PROTOCOL);
            mCallSequence.setCallType(CALL_TYPE);
        }

        return mCallSequence;
    }
}
