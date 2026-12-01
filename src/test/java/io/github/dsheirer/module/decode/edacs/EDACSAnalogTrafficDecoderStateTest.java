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

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.audio.AudioModule;
import io.github.dsheirer.channel.state.DecoderStateEvent;
import io.github.dsheirer.channel.state.DecoderStateEvent.Event;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.ProcessingChain;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSRadio;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests that an analog traffic channel keeps the identifiers of the assignment that started it.  The identifiers are
 * given to the channel state of a processing chain, as the channel processing manager does for a traffic channel, so
 * that the test covers the way they reach the decoder state and the audio module.
 */
class EDACSAnalogTrafficDecoderStateTest
{
    private static final Identifier TALKGROUP = new EDACSTalkgroup(1201);
    private static final Identifier RADIO = new EDACSRadio(70233, Role.FROM);

    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private EDACSAnalogTrafficDecoderState mState;
    private AudioModule mAudioModule;

    @BeforeEach
    void startTrafficChannel()
    {
        DecodeConfigEDACS decodeConfig = new DecodeConfigEDACS();
        decodeConfig.setVoiceMode(VoiceMode.ANALOG);
        SourceConfigTuner sourceConfig = new SourceConfigTuner();
        sourceConfig.setFrequency(853_900_000L);
        Channel channel = new Channel("T-Test", Channel.ChannelType.TRAFFIC);
        channel.setDecodeConfiguration(decodeConfig);
        channel.setSourceConfiguration(sourceConfig);

        ProcessingChain processingChain = new ProcessingChain(channel, new AliasModel());
        mState = new EDACSAnalogTrafficDecoderState(channel.getName(), new DecodeConfigNBFM());
        mState.addDecodeEventListener(mEvents::add);
        processingChain.addModule(mState);
        mAudioModule = new AudioModule(new AliasList("test"), 0, 60000, new ArrayList<>());
        processingChain.addModule(mAudioModule);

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

    private void send(Event event, State state)
    {
        mState.receiveDecoderStateEvent(new DecoderStateEvent(this, event, state));
    }

    private static void assertAssignmentIdentifiers(IDecodeEvent event)
    {
        assertEquals(List.of(TALKGROUP), event.getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(RADIO), event.getIdentifierCollection().getIdentifiers(Role.FROM));
    }

    @Test
    void callEventHasAssignmentIdentifiersWhenSquelchOpensAfterIdle()
    {
        //The NBFM decoder reports idle for each buffer while the squelch is closed, as it is when the channel starts.
        send(Event.CONTINUATION, State.IDLE);
        send(Event.CONTINUATION, State.IDLE);
        send(Event.START, State.CALL);

        assertEquals(1, mEvents.size());
        assertAssignmentIdentifiers(mEvents.get(0));
    }

    @Test
    void decoderStateKeepsAssignmentIdentifiersWhenACallEventEnds()
    {
        //On a running traffic channel the end of the audio also makes the channel state tear the channel down,
        //which this test leaves out.  Until the channel has stopped the squelch can open again, and the call
        //event that follows needs the identifiers.
        send(Event.START, State.CALL);
        send(Event.CONTINUATION, State.CALL);
        send(Event.END, State.CALL);
        send(Event.CONTINUATION, State.IDLE);
        mEvents.clear();
        send(Event.START, State.CALL);

        assertEquals(1, mEvents.size());
        assertAssignmentIdentifiers(mEvents.get(0));
    }

    @Test
    void talkgroupOfTheNbfmConfigurationDoesNotReplaceTheAssignmentTalkgroup()
    {
        send(Event.START, State.CALL);
        send(Event.CONTINUATION, State.CALL);

        assertEquals(List.of(TALKGROUP), mState.getIdentifierCollection().getIdentifiers(Role.TO));
    }

    @Test
    void audioModuleHasAssignmentIdentifiersWhenSquelchOpensAfterIdle()
    {
        //The audio module labels its audio segments with the identifiers it has, and follows the decoder state:
        //an identifier that the decoder state removes while it is idle is removed here too.
        send(Event.CONTINUATION, State.IDLE);
        send(Event.CONTINUATION, State.IDLE);
        send(Event.START, State.CALL);

        assertEquals(List.of(TALKGROUP), mAudioModule.getIdentifierCollection().getIdentifiers(Role.TO));
        assertEquals(List.of(RADIO), mAudioModule.getIdentifierCollection().getIdentifiers(Role.FROM));
    }
}
