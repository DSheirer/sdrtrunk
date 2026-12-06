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

package io.github.dsheirer.module.decode.moto;

import io.github.dsheirer.channel.state.DecoderState;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.event.DecodeEvent;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.EncryptionSyncParameters;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU2Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDUMessage;
import io.github.dsheirer.protocol.Protocol;

/**
 * Decoder state for a Motorola Type II digital traffic channel, which carries P25 Phase 1 (IMBE) voice.
 *
 * The talkgroup and radio of the call are the ones from the control channel grant.  The channel state sends them to
 * this decoder state when the traffic channel starts, and they apply until the channel is torn down.  The identifiers
 * inside the voice frames are not used.
 *
 * The voice frames keep the channel in the call state.  When they stop, the channel fades and is torn down.
 */
public class MotorolaTypeIIDigitalTrafficDecoderState extends DecoderState
{
    public static final String DIGITAL_VOICE = "DIGITAL VOICE";
    private DecodeEvent mCallEvent;

    /**
     * True once this traffic channel has asked for the ENCRYPTED state, which the channel state does not leave for
     * the CALL state
     */
    private boolean mChannelStateEncrypted;
    private boolean mEncrypted;
    private int mVoiceFrameCount;

    /**
     * Constructs an instance
     */
    public MotorolaTypeIIDigitalTrafficDecoderState()
    {
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.MOTOROLA_TYPE_II;
    }

    @Override
    public void receive(IMessage message)
    {
        if(message instanceof P25P1Message p25 && p25.isValid())
        {
            switch(p25.getDUID())
            {
                case HEADER_DATA_UNIT:
                    if(p25 instanceof HDUMessage hdu && hdu.getHeaderData().isValid())
                    {
                        mEncrypted = hdu.getHeaderData().isEncryptedAudio();
                    }
                    break;
                case LOGICAL_LINK_DATA_UNIT_1:
                case LOGICAL_LINK_DATA_UNIT_2:
                    if(p25 instanceof LDUMessage ldu)
                    {
                        processVoice(ldu);
                    }
                    break;
                case TERMINATOR_DATA_UNIT:
                case TERMINATOR_DATA_UNIT_LINK_CONTROL:
                    processEnd(p25.getTimestamp());
                    break;
                default:
                    break;
            }
        }
    }

    /**
     * Voice frame.  Starts or continues the call event and keeps the channel in the call state.
     */
    private void processVoice(LDUMessage message)
    {
        if(message instanceof LDU2Message ldu2)
        {
            EncryptionSyncParameters parameters = ldu2.getEncryptionSyncParameters();

            if(parameters != null && parameters.isValid())
            {
                mEncrypted = parameters.isEncryptedAudio();
            }
        }

        mVoiceFrameCount++;

        //A call that is found to be encrypted after it started is a new call event
        if(mCallEvent != null && mEncrypted && mCallEvent.getEventType() != DecodeEventType.CALL_ENCRYPTED)
        {
            endCallEvent(message.getTimestamp());
        }

        if(mCallEvent == null)
        {
            mCallEvent = DecodeEvent.builder(mEncrypted ? DecodeEventType.CALL_ENCRYPTED : DecodeEventType.CALL,
                    message.getTimestamp())
                .channel(getCurrentChannel())
                .details(DIGITAL_VOICE)
                .identifiers(new IdentifierCollection(getIdentifierCollection().getIdentifiers()))
                .protocol(Protocol.MOTOROLA_TYPE_II)
                .build();
        }
        else
        {
            mCallEvent.update(message.getTimestamp());
        }

        broadcast(mCallEvent);

        //The channel state does not change from ENCRYPTED to CALL, and a state that it refuses does not renew its
        //fade timer.  So once ENCRYPTED has been reported, voice keeps reporting it.
        mChannelStateEncrypted |= mEncrypted;
        broadcast(new DecoderStateEvent(this, Event.CONTINUATION,
            mChannelStateEncrypted ? State.ENCRYPTED : State.CALL));
    }

    /**
     * The voice frames of a transmission stopped.  Ends the call event and asks for the ACTIVE state, which a channel
     * in the CALL state changes to.  The audio module closes the audio segment by itself.  The traffic channel stays
     * up for a short time in case the call continues.
     */
    private void processEnd(long timestamp)
    {
        endCallEvent(timestamp);
        mEncrypted = false;
        broadcast(new DecoderStateEvent(this, Event.DECODE, State.ACTIVE));
    }

    private void endCallEvent(long timestamp)
    {
        if(mCallEvent != null)
        {
            mCallEvent.end(timestamp);
            broadcast(mCallEvent);
            mCallEvent = null;
        }
    }

    @Override
    public void start()
    {
        super.start();
        mChannelStateEncrypted = false;
        mEncrypted = false;

        //The call state starts the fade timer of the channel, so that a channel without voice is torn down
        broadcast(new DecoderStateEvent(this, Event.START, State.CALL));
    }

    @Override
    public void stop()
    {
        endCallEvent(System.currentTimeMillis());
        super.stop();
    }

    @Override
    public void init()
    {
    }

    @Override
    public void receiveDecoderStateEvent(DecoderStateEvent event)
    {
    }

    /**
     * Keeps the user identifiers from the grant.  A new grant gets a new traffic channel and decoder state.
     */
    @Override
    protected void resetState()
    {
    }

    @Override
    public String getActivitySummary()
    {
        ActivitySummary summary = new ActivitySummary("Motorola Type II Digital Voice");
        summary.section("Voice");
        summary.field("P25 Voice Frames", mVoiceFrameCount);
        return summary.toString();
    }
}
