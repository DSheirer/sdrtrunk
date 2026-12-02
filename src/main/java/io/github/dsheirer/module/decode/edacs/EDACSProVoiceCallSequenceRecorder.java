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

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.audio.codec.mbe.MBECallSequenceRecorder;
import io.github.dsheirer.audio.codec.mbe.VoiceFrame;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierUpdateListener;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Settings;

/**
 * Records EDACS ProVoice IMBE 7100 voice frames as MBE call sequences.  Each voice frame is recorded as the 21 bytes
 * that the JMBE PROVOICE codec uses: see VoiceMessage.getIMBEFrames().
 *
 * A ProVoice frame does not identify the talkgroup or the radio.  The control channel does, and the traffic
 * channel's identifiers are received as identifier updates.  There is one call sequence for each traffic
 * channel, written when the channel stops.  The traffic channel manager starts another traffic channel when the
 * control channel assigns the working channel to another radio, so that the sequence is one call from one radio.
 * It can't do that for a radio that the control channel did not name, or while the control channel is not decoded.
 * A sequence that has an encrypted transmission is marked encrypted as a whole.
 *
 * An encrypted call sequence is marked encrypted, and each ProVoice frame's 64-bit encryption initialization vector is
 * written as the message indicator of the first of its 4 voice frames.  The ProVoice algorithm and key ID are not
 * known, so they are not written.
 */
public class EDACSProVoiceCallSequenceRecorder extends MBECallSequenceRecorder implements IdentifierUpdateListener
{
    public static final String PROTOCOL = "EDACS-PROVOICE-IMBE7100";
    private static final int VOICE_FRAME_DURATION_MS = 20;
    private final EDACSProVoiceEncryptionTracker mEncryptionTracker = new EDACSProVoiceEncryptionTracker();
    private final MutableIdentifierCollection mIdentifierCollection = new MutableIdentifierCollection();
    private MBECallSequence mCallSequence;

    public EDACSProVoiceCallSequenceRecorder(Settings settings, long channelFrequency, String system, String site)
    {
        super(settings, channelFrequency, system, site);
    }

    @Override
    public void stop()
    {
        flush();
    }

    @Override
    public Listener<IdentifierUpdateNotification> getIdentifierUpdateListener()
    {
        return mIdentifierCollection;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof VoiceMessage voice)
        {
            process(voice);
        }
    }

    private void process(VoiceMessage message)
    {
        if(mCallSequence == null)
        {
            mCallSequence = new MBECallSequence(PROTOCOL);
            mCallSequence.setCallType(CALL_TYPE_GROUP);

            for(Identifier identifier : mIdentifierCollection.getIdentifiers())
            {
                if(identifier.getRole() == Role.FROM)
                {
                    mCallSequence.setFromIdentifier(identifier);
                }
                else if(identifier.getRole() == Role.TO)
                {
                    mCallSequence.setToIdentifier(identifier);

                    if(identifier.getForm() == Form.RADIO)
                    {
                        mCallSequence.setCallType(CALL_TYPE_INDIVIDUAL);
                    }
                }
            }
        }

        addFrames(mCallSequence, message, mEncryptionTracker.process(message));
    }

    /**
     * Adds the 4 voice frames of a ProVoice frame to the call sequence.
     * @param sequence to add to
     * @param message ProVoice frame
     * @param callEncrypted true when the call has been found encrypted, which marks the sequence encrypted
     */
    static void addFrames(MBECallSequence sequence, VoiceMessage message, boolean callEncrypted)
    {
        if(callEncrypted)
        {
            sequence.setEncrypted(true);
        }

        long timestamp = message.getTimestamp();
        boolean first = true;

        for(byte[] frame : message.getIMBEFrames())
        {
            VoiceFrame voiceFrame = new VoiceFrame(timestamp, toHex(frame));

            if(first && message.isEncrypted())
            {
                voiceFrame.setMessageIndicator(String.format("%016X", message.getInitializationVector()));
            }

            sequence.add(voiceFrame);
            first = false;
            timestamp += VOICE_FRAME_DURATION_MS;
        }
    }

    private void flush()
    {
        if(mCallSequence != null)
        {
            writeCallSequence(mCallSequence, "PROVOICE");
            mCallSequence = null;
        }

        mEncryptionTracker.reset();
    }

    private static String toHex(byte[] bytes)
    {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for(byte b : bytes)
        {
            sb.append(String.format("%02X", b & 0xFF));
        }
        return sb.toString();
    }
}
