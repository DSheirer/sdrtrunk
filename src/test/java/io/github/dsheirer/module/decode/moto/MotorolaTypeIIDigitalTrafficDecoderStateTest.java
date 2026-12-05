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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIIRadioIdentifier;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1TestEncoder;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU1Message;
import io.github.dsheirer.module.decode.p25.phase1.message.ldu.LDU2Message;
import io.github.dsheirer.module.decode.p25.phase1.message.tdu.TDUMessage;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests the decoder state of a digital traffic channel: P25 Phase 1 voice frames keep the call going, the call has
 * the identifiers of the grant that started the channel, and an encrypted call is reported as encrypted.
 */
class MotorolaTypeIIDigitalTrafficDecoderStateTest
{
    private static final Identifier TALKGROUP = new MotorolaTypeIITalkgroup(59184);
    private static final Identifier RADIO = new MotorolaTypeIIRadioIdentifier(58935, Role.FROM);
    private static final int NAC = 0x293;
    private static final int ALGORITHM_UNENCRYPTED = 0x80;
    private static final int ALGORITHM_AES_256 = 0x84;

    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private final List<DecoderStateEvent> mStateEvents = new ArrayList<>();
    private MotorolaTypeIIDigitalTrafficDecoderState mState;
    private long mTimestamp = 1_000;

    @BeforeEach
    void startTrafficChannel()
    {
        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(854_737_500L);
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        config.setDigitalVoice(true);
        Channel channel = new Channel("T-Test", Channel.ChannelType.TRAFFIC);
        channel.setDecodeConfiguration(config);
        channel.setSourceConfiguration(sourceConfig);

        ProcessingChain processingChain = new ProcessingChain(channel, new AliasModel());
        mState = new MotorolaTypeIIDigitalTrafficDecoderState();
        mState.addDecodeEventListener(mEvents::add);
        processingChain.addModule(mState);
        mState.setDecoderStateListener(mStateEvents::add);

        for(Identifier identifier : List.of(TALKGROUP, RADIO))
        {
            processingChain.getChannelState().updateChannelStateIdentifiers(
                new IdentifierUpdateNotification(identifier, IdentifierUpdateNotification.Operation.ADD, 0));
        }

        //The modules of a processing chain start in the order they were added: the channel state, then the decoder
        //state.
        processingChain.getChannelState().start();
        mState.start();
    }

    private void voice()
    {
        mState.receive(new LDU1Message(P25P1TestEncoder.ldu(new int[24]), NAC, mTimestamp += 180));
    }

    /**
     * Voice frame with the encryption sync of the call
     */
    private void voice(int algorithm)
    {
        BinaryMessage sync = new BinaryMessage(96);
        sync.load(72, 8, algorithm);
        sync.load(80, 16, algorithm == ALGORITHM_UNENCRYPTED ? 0 : 0xBEEF);
        int[] data = new int[16];

        for(int x = 0; x < 16; x++)
        {
            data[x] = sync.getInt(x * 6, x * 6 + 5);
        }

        CorrectedBinaryMessage message = P25P1TestEncoder.ldu(P25P1TestEncoder.encodeReedSolomon(data, 8));
        mState.receive(new LDU2Message(message, NAC, mTimestamp += 180));
    }

    private void terminator()
    {
        mState.receive(new TDUMessage(new CorrectedBinaryMessage(28), NAC, mTimestamp += 20));
    }

    private DecoderStateEvent lastStateEvent()
    {
        return mStateEvents.get(mStateEvents.size() - 1);
    }

    private IDecodeEvent lastEvent()
    {
        return mEvents.get(mEvents.size() - 1);
    }

    @Test
    void startedChannelIsInTheCallState()
    {
        //The fade timer of the channel runs from the call state, so a channel that never has voice is torn down
        assertEquals(Event.START, lastStateEvent().getEvent());
        assertEquals(State.CALL, lastStateEvent().getState());
        assertTrue(mEvents.isEmpty(), "no call event until there is voice");
    }

    @Test
    void voiceIsOneCallWithTheGrantIdentifiers()
    {
        voice();
        voice(ALGORITHM_UNENCRYPTED);
        voice();

        assertEquals(1, mEvents.stream().distinct().count());
        IDecodeEvent event = lastEvent();
        assertEquals(DecodeEventType.CALL, event.getEventType());
        assertEquals(Protocol.MOTOROLA_TYPE_II, event.getProtocol());
        assertEquals(MotorolaTypeIIDigitalTrafficDecoderState.DIGITAL_VOICE, event.getDetails());
        assertEquals(List.of(TALKGROUP), event.getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(RADIO), event.getIdentifierCollection().getIdentifiers(Role.FROM));
        assertEquals(360, event.getDuration());
        assertEquals(Event.CONTINUATION, lastStateEvent().getEvent());
        assertEquals(State.CALL, lastStateEvent().getState());
    }

    @Test
    void terminatorEndsTheCallAndTheNextVoiceIsANewCall()
    {
        voice();
        voice(ALGORITHM_UNENCRYPTED);
        terminator();

        assertEquals(State.ACTIVE, lastStateEvent().getState());
        IDecodeEvent first = lastEvent();
        assertTrue(first.getTimeEnd() > 0);

        //The channel stays up for a while after a transmission.  The next one has the same identifiers.
        terminator();
        voice();

        assertEquals(2, mEvents.stream().distinct().count());
        assertEquals(List.of(TALKGROUP), lastEvent().getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(RADIO), lastEvent().getIdentifierCollection().getIdentifiers(Role.FROM));
    }

    @Test
    void encryptedVoiceIsReportedAsEncrypted()
    {
        voice();
        assertEquals(DecodeEventType.CALL, lastEvent().getEventType());

        voice(ALGORITHM_AES_256);
        assertEquals(DecodeEventType.CALL_ENCRYPTED, lastEvent().getEventType());
        assertEquals(State.ENCRYPTED, lastStateEvent().getState());

        //The channel state does not go from encrypted back to call, so voice keeps the encrypted state current
        terminator();
        voice();
        assertEquals(State.ENCRYPTED, lastStateEvent().getState());
    }

    @Test
    void stoppedChannelEndsTheCall()
    {
        voice();
        mState.stop();
        assertTrue(lastEvent().getTimeEnd() > 0);
    }
}
