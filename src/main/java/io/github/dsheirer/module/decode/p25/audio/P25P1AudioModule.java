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
package io.github.dsheirer.module.decode.p25.audio;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.audio.codec.mbe.ImbeAudioModule;
import io.github.dsheirer.audio.squelch.SquelchState;
import io.github.dsheirer.audio.squelch.SquelchStateEvent;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.IMessageProvider;
import io.github.dsheirer.module.decode.config.AccessCodeFilter;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.P25P1NacGate;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.hdu.HDUMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.lc.LinkControlWord;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.EncryptionSyncParameters;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU2Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDUMessage;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.sample.Listener;
import java.util.ArrayList;
import java.util.List;
import jmbe.frame.CorrectedIMBEFrame;

public class P25P1AudioModule extends ImbeAudioModule implements IMessageProvider
{
    private boolean mEncryptedCall = false;
    private boolean mEncryptedCallStateEstablished = false;
    private Object mTalker;

    private SquelchStateListener mSquelchStateListener = new SquelchStateListener();
    private List<LDUMessage> mCachedLDUMessages = new ArrayList<>();
    private P25P1NacGate mNacGate = new P25P1NacGate(null);
    private P25StationAlertAudio mStationAlert;
    private Listener<IMessage> mMessageListener;

    public P25P1AudioModule(Settings settings, AliasList aliasList)
    {
        super(settings, aliasList);
    }

    /**
     * Sets the Network Access Code (NAC) filter for the audio path.  The audio module receives the decoded message
     * stream in parallel with the decoder state, so the decoder state's NAC filter does not gate audio: without this
     * filter, voice frames from a co-channel transmitter with a different NAC would be decoded into the call audio.
     * @param nacFilter to apply, or null to pass all audio.
     */
    public void setNacFilter(AccessCodeFilter nacFilter)
    {
        mNacGate = new P25P1NacGate(nacFilter);
    }

    /**
     * Station alert for decoded call audio, or null when the channel has no station alert.
     */
    public void setStationAlert(P25StationAlertAudio stationAlert)
    {
        mStationAlert = stationAlert;
    }

    @Override
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    @Override
    public void removeMessageListener()
    {
        mMessageListener = null;
    }

    /**
     * Sends a station alert message to the processing chain.
     */
    public void receiveStationAlert(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }

    @Override
    public void addAudio(float[] audioBuffer)
    {
        if(mStationAlert == null)
        {
            super.addAudio(audioBuffer);
            return;
        }

        mStationAlert.setTalkgroup(getIdentifierCollection().getToIdentifier());
        float[] play = mStationAlert.process(audioBuffer);

        if(play != null)
        {
            super.addAudio(play);
        }
    }

    @Override
    protected void closeAudioSegment()
    {
        if(mStationAlert != null)
        {
            mStationAlert.callEnded();
        }

        super.closeAudioSegment();
    }

    @Override
    public void stop()
    {
        if(mStationAlert != null)
        {
            mStationAlert.finish();
        }

        super.stop();
    }

    @Override
    protected int getTimeslot()
    {
        return 0;
    }

    @Override
    public Listener<SquelchStateEvent> getSquelchStateListener()
    {
        return mSquelchStateListener;
    }

    @Override
    public void reset()
    {
        endTransmission();
        getIdentifierCollection().clear();
        mNacGate.reset();
    }

    @Override
    public void start()
    {
    }

    /**
     * Processes call header (HDU) and voice frame (LDU1/LDU2) messages to decode audio and to determine the
     * encrypted audio status of each transmission. Only the HDU and LDU2 messages convey encrypted audio status, and
     * the most recent one decides. If an LDU1 message is received before the encrypted audio status is known (ie
     * without the HDU), then the LDU1 message is cached until the next LDU2 message determines the status. Both the
     * LDU1 and the LDU2 message are then processed for audio if the transmission is unencrypted.
     *
     * A transmission ends with a terminator (TDU or TDULC), with an HDU that starts the next transmission, or with a
     * different talking radio in the LDU1 link control, so that a missed terminator doesn't carry the encrypted audio
     * status over to the next transmission.
     */
    public void receive(IMessage message)
    {
        //NAC filter: drop header and voice frames from co-channel transmitters with a non-matching NAC
        if(message instanceof P25P1Message && !mNacGate.passes(message))
        {
            return;
        }

        if(hasAudioCodec())
        {
            if(message instanceof HDUMessage hdu)
            {
                if(hdu.isValid())
                {
                    endTransmission();
                    mEncryptedCallStateEstablished = true;
                    mEncryptedCall = hdu.getHeaderData().isEncryptedAudio();
                }
            }
            else if(message instanceof LDU1Message ldu1)
            {
                updateTalker(ldu1.getLinkControlWord());

                if(mEncryptedCallStateEstablished)
                {
                    processAudio(ldu1);
                }
                else
                {
                    //Cache the LDU1 until the next LDU2 determines the encrypted audio status
                    mCachedLDUMessages.add(ldu1);
                }
            }
            else if(message instanceof LDU2Message ldu2)
            {
                EncryptionSyncParameters esp = ldu2.getEncryptionSyncParameters();

                if(esp != null && esp.isValid())
                {
                    mEncryptedCallStateEstablished = true;
                    mEncryptedCall = esp.isEncryptedAudio();
                }

                if(mEncryptedCallStateEstablished)
                {
                    for(LDUMessage cachedLdu : mCachedLDUMessages)
                    {
                        processAudio(cachedLdu);
                    }

                    mCachedLDUMessages.clear();
                    processAudio(ldu2);
                }
                else
                {
                    mCachedLDUMessages.add(ldu2);
                }
            }
            else if(message instanceof P25P1Message p1 &&
                    (p1.getDUID() == P25P1DataUnitID.TERMINATOR_DATA_UNIT ||
                     p1.getDUID() == P25P1DataUnitID.TERMINATOR_DATA_UNIT_LINK_CONTROL))
            {
                endTransmission();
            }
        }
    }

    /**
     * Ends the current transmission when the link control identifies a different talking radio.  The new talker's
     * audio then waits for its first valid LDU2 encryption sync, as for any transmission without an HDU.
     * @param lcw from an LDU1, or null
     */
    private void updateTalker(LinkControlWord lcw)
    {
        Identifier radio = lcw != null ? lcw.getChannelUserRadio() : null;

        if(radio != null)
        {
            if(mTalker != null && !mTalker.equals(radio.getValue()))
            {
                endTransmission();
            }

            mTalker = radio.getValue();
        }
    }

    /**
     * Ends the current transmission: closes the audio segment and resets the encrypted audio status for the next
     * transmission.
     */
    private void endTransmission()
    {
        closeAudioSegment();
        mEncryptedCallStateEstablished = false;
        mEncryptedCall = false;
        mCachedLDUMessages.clear();
        mTalker = null;
    }

    /**
     * Processes an audio packet by decoding the IMBE audio frames and rebroadcasting them as PCM audio packets.
     */
    private void processAudio(LDUMessage ldu)
    {
        if(!mEncryptedCall)
        {
            List<byte[]> frames = ldu.getIMBEFrames();

            //Frames are error corrected for the voice quality measure.  A JMBE library (version 3+) also synthesizes
            //audio from the corrected frames.
            List<CorrectedIMBEFrame> correctedFrames = ldu.getCorrectedIMBEFrames();

            for(int x = 0; x < frames.size(); x++)
            {
                addAudio(getAudio(frames.get(x), correctedFrames.get(x)));
                addVoiceFrameErrors(correctedFrames.get(x).getErrors()[0]);
            }
        }
        else
        {
            //Encrypted audio processing not implemented
        }
    }

    /**
     * Wrapper for squelch state to process end of call actions.  At call end the encrypted call state established
     * flag is reset so that the encrypted audio state for the next call can be properly detected and we send an
     * END audio packet so that downstream processors like the audio recorder can properly close out a call sequence.
     */
    public class SquelchStateListener implements Listener<SquelchStateEvent>
    {
        @Override
        public void receive(SquelchStateEvent event)
        {
            if(event.getSquelchState() == SquelchState.SQUELCH)
            {
                endTransmission();
            }
        }
    }
}
