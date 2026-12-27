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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.health.CallOutcome;
import io.github.dsheirer.health.CallTally;
import io.github.dsheirer.health.HealthRegistry;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.moto.channel.MotorolaTypeIIChannel;
import io.github.dsheirer.module.decode.moto.message.AnalogGroupGrant;
import io.github.dsheirer.module.decode.moto.message.AnalogPrivateCall;
import io.github.dsheirer.module.decode.moto.message.ChannelGrant;
import io.github.dsheirer.module.decode.moto.message.DigitalGroupGrant;
import io.github.dsheirer.module.decode.moto.message.GroupUpdate;
import io.github.dsheirer.module.decode.moto.message.Words;
import io.github.dsheirer.module.decode.moto.type.NoiseReduction;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests which channel grants the traffic channel manager follows.
 */
class MotorolaTypeIITrafficChannelManagerTest
{
    private static final int TALKGROUP = 33200;
    private static final int RADIO = 55631;
    private static final int STATUS_ENCRYPTED = 0x8;
    //856.7125 MHz in the rebanded 800 MHz bandplan
    private static final int CHANNEL_NUMBER = 228;
    private static final String PREFERRED_TUNER = "Tuner A";

    /**
     * Captures traffic channel start requests and decode events.
     */
    private static class Harness
    {
        private final Bandplan mBandplan = new Bandplan(new DecodeConfigMotorolaTypeII());
        private final MotorolaTypeIITrafficChannelManager mManager;
        private final List<SourceConfigTuner> mStarted = new ArrayList<>();
        private final List<Channel> mStartedChannels = new ArrayList<>();
        private final List<ChannelStartProcessingRequest> mRequests = new ArrayList<>();
        private final List<ChannelEvent> mChannelEvents = new ArrayList<>();
        private final CallTally mTally;
        private final List<IDecodeEvent> mEvents = new ArrayList<>();

        Harness()
        {
            this(new DecodeConfigMotorolaTypeII());
        }

        /**
         * @param config of the control channel
         */
        Harness(DecodeConfigMotorolaTypeII config)
        {
            Channel parent = new Channel("control");
            parent.setDecodeConfiguration(config);
            SourceConfigTuner sourceConfig = new SourceConfigTuner();
            sourceConfig.setFrequency(854_562_500);
            sourceConfig.setPreferredTuner(PREFERRED_TUNER);
            parent.setSourceConfiguration(sourceConfig);
            mManager = new MotorolaTypeIITrafficChannelManager(parent, config);
            mTally = HealthRegistry.getInstance().calls(parent);
            EventBus eventBus = new EventBus();
            eventBus.register(this);
            mManager.setInterModuleEventBus(eventBus);
            mManager.addDecodeEventListener(mEvents::add);
            mManager.setChannelEventListener(mChannelEvents::add);
        }

        @Subscribe
        public void start(ChannelStartProcessingRequest request)
        {
            mStarted.add((SourceConfigTuner)request.getChannel().getSourceConfiguration());
            mStartedChannels.add(request.getChannel());
            mRequests.add(request);
        }

        void grant(boolean digital, int address)
        {
            ChannelGrant message = digital ?
                new DigitalGroupGrant(System.currentTimeMillis(), Words.word(RADIO, true, 0x321),
                    Words.word(address, true, CHANNEL_NUMBER)) :
                new AnalogGroupGrant(System.currentTimeMillis(), Words.word(RADIO, true, 0x308),
                    Words.word(address, true, CHANNEL_NUMBER));
            MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
            identifiers.update(message.getIdentifiers());
            mManager.processChannelGrant(message, identifiers, new MotorolaTypeIIChannel(CHANNEL_NUMBER, mBandplan));
        }

        void analogGrant()
        {
            grant(false, TALKGROUP);
        }

        void grant(int talkgroup, int channelNumber)
        {
            ChannelGrant message = new AnalogGroupGrant(System.currentTimeMillis(), Words.word(RADIO, true, 0x308),
                Words.word(talkgroup, true, channelNumber));
            MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
            identifiers.update(message.getIdentifiers());
            mManager.processChannelGrant(message, identifiers, new MotorolaTypeIIChannel(channelNumber, mBandplan));
        }

        void update(int address)
        {
            mManager.processGroupUpdate(new GroupUpdate(System.currentTimeMillis(),
                Words.word(address, true, CHANNEL_NUMBER)), new MotorolaTypeIIChannel(CHANNEL_NUMBER, mBandplan));
        }

        void notify(Channel trafficChannel, ChannelEvent.Event event)
        {
            mManager.getChannelEventListener().receive(new ChannelEvent(trafficChannel, event));
        }

        IDecodeEvent lastEvent()
        {
            return mEvents.get(mEvents.size() - 1);
        }

        String lastDetails()
        {
            return mEvents.get(mEvents.size() - 1).getDetails();
        }
    }

    @Test
    void analogGrantStartsATrafficChannel()
    {
        Harness harness = new Harness();
        harness.analogGrant();

        assertEquals(1, harness.mStarted.size());
        assertEquals(856_712_500, harness.mStarted.get(0).getFrequency(), "traffic channel has the granted frequency");
        assertEquals(1, harness.mEvents.size());
        assertEquals(DecodeEventType.CALL_GROUP, harness.mEvents.get(0).getEventType());
    }

    @Test
    void identifiersOfTheGrantGoWithTheStartRequest()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        IdentifierCollection identifiers = harness.mRequests.get(0).getIdentifierCollection();
        assertEquals(TALKGROUP, identifiers.getIdentifiers(Role.TO).get(0).getValue());
        assertEquals(RADIO, identifiers.getIdentifiers(Role.FROM).get(0).getValue());
    }

    @Test
    void privateCallIsFollowed()
    {
        Harness harness = new Harness();
        int target = 50009;

        for(int repeat = 0; repeat < 2; repeat++)
        {
            ChannelGrant message = new AnalogPrivateCall(System.currentTimeMillis(), Words.word(target, false, 0x308),
                Words.word(RADIO, false, CHANNEL_NUMBER));
            MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
            identifiers.update(message.getIdentifiers());
            harness.mManager.processChannelGrant(message, identifiers,
                new MotorolaTypeIIChannel(CHANNEL_NUMBER, harness.mBandplan));
        }

        //The grant of a private call repeats for the duration of the call
        assertEquals(1, harness.mStarted.size());
        assertEquals(DecodeEventType.CALL_UNIT_TO_UNIT, harness.mEvents.get(0).getEventType());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1));
    }

    @Test
    void grantOnAChannelWithoutAFrequencyIsReported()
    {
        //Channel 0x230 is a channel of the domestic band plans that the rebanded plan has no frequency for
        Harness harness = new Harness();
        harness.grant(TALKGROUP, 0x230);
        assertTrue(harness.mStarted.isEmpty());
        assertTrue(harness.lastDetails().startsWith("Invalid Bandplan"));
        assertEquals(1, harness.mTally.get(CallOutcome.NO_FREQUENCY));
    }

    @Test
    void trafficChannelUsesThePreferredTunerOfTheControlChannel()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        assertEquals(PREFERRED_TUNER, harness.mStarted.get(0).getPreferredTuner());
    }

    @Test
    void encryptedGrantIsReportedAndNotFollowed()
    {
        //The status bit is set by this test, not captured from a system that uses encryption
        for(boolean digital : List.of(false, true))
        {
            Harness harness = new Harness();
            harness.grant(digital, TALKGROUP | STATUS_ENCRYPTED);

            assertTrue(harness.mStarted.isEmpty(), "an encrypted call is not followed");
            assertEquals(1, harness.mEvents.size());
            assertEquals("ENCRYPTED", harness.lastDetails());
            assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, harness.mEvents.get(0).getEventType());
        }
    }

    @Test
    void otherStatusBitsDoNotStopACall()
    {
        //Status values 1-7 are clear call types: announcement, emergency, patch, multi-select
        for(int status = 0; status < STATUS_ENCRYPTED; status++)
        {
            Harness harness = new Harness();
            harness.grant(false, TALKGROUP | status);
            assertEquals(1, harness.mStarted.size(), "status " + status);
        }
    }

    @Test
    void clearCallThatTurnsEncryptedIsStopped()
    {
        Harness harness = new Harness();
        List<ChannelEvent> channelEvents = harness.mChannelEvents;

        harness.analogGrant();
        assertEquals(1, harness.mStarted.size());

        harness.grant(false, TALKGROUP | STATUS_ENCRYPTED);
        assertEquals(1, harness.mStarted.size(), "no second traffic channel");
        assertEquals(1, channelEvents.size());
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, channelEvents.get(0).getEvent());
        assertEquals("ENCRYPTED", harness.lastDetails());
    }

    @Test
    void callThatTurnsEmergencyStaysOneCall()
    {
        Harness harness = new Harness();
        List<ChannelEvent> channelEvents = harness.mChannelEvents;

        harness.analogGrant();
        harness.grant(false, TALKGROUP | 2);

        assertEquals(1, harness.mStarted.size());
        assertTrue(channelEvents.isEmpty(), "the traffic channel keeps running");
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1));
    }

    @Test
    void encryptedCallThatTurnsClearIsFollowed()
    {
        Harness harness = new Harness();
        harness.grant(false, TALKGROUP | STATUS_ENCRYPTED);
        assertTrue(harness.mStarted.isEmpty());

        harness.analogGrant();
        assertEquals(1, harness.mStarted.size());
    }

    @Test
    void digitalGrantStartsADigitalTrafficChannel()
    {
        Harness harness = new Harness();
        harness.grant(true, TALKGROUP);

        assertEquals(1, harness.mStarted.size());
        assertTrue(decodeConfiguration(harness.mStartedChannels.get(0)).isDigitalVoice());
        assertEquals(1, harness.mEvents.size());

        //Repeated grants for the same call update the one event
        harness.grant(true, TALKGROUP);
        assertEquals(1, harness.mStarted.size());
        assertEquals(2, harness.mEvents.size());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1));
    }

    @Test
    void analogGrantStartsAnAnalogTrafficChannel()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        assertFalse(decodeConfiguration(harness.mStartedChannels.get(0)).isDigitalVoice());
    }

    @Test
    void trafficChannelReusedAfterADigitalCallIsAnalogForAnAnalogCall()
    {
        Harness harness = new Harness();
        harness.grant(true, TALKGROUP);
        Channel trafficChannel = harness.mStartedChannels.get(0);
        harness.notify(trafficChannel, ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP);

        //The pool is first in, first out.  Use the other traffic channels so that the first one comes round again.
        for(int x = 1; x < DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT; x++)
        {
            harness.grant(TALKGROUP + 16 * x, CHANNEL_NUMBER + x);
        }

        harness.analogGrant();
        assertEquals(trafficChannel, harness.mStartedChannels.get(harness.mStartedChannels.size() - 1));
        assertFalse(decodeConfiguration(trafficChannel).isDigitalVoice());
    }

    @Test
    void trafficChannelKeepsTheSettingsOfTheControlChannel()
    {
        Harness harness = new Harness();
        harness.grant(true, TALKGROUP);
        DecodeConfigMotorolaTypeII config = decodeConfiguration(harness.mStartedChannels.get(0));
        DecodeConfigMotorolaTypeII parent = new DecodeConfigMotorolaTypeII();
        assertEquals(parent.getBandplanType(), config.getBandplanType());
        assertEquals(parent.getAnalogDeemphasis(), config.getAnalogDeemphasis());
        assertEquals(parent.getTrafficChannelPoolSize(), config.getTrafficChannelPoolSize());
        assertEquals(parent.getSite(), config.getSite());
    }

    @Test
    void trafficChannelUsesTheNoiseReductionOfTheControlChannel()
    {
        DecodeConfigMotorolaTypeII parent = new DecodeConfigMotorolaTypeII();
        parent.setNoiseReduction(NoiseReduction.STRONG);
        Harness harness = new Harness(parent);
        harness.analogGrant();
        assertEquals(NoiseReduction.STRONG, decodeConfiguration(harness.mStartedChannels.get(0)).getNoiseReduction());
    }

    private static DecodeConfigMotorolaTypeII decodeConfiguration(Channel trafficChannel)
    {
        return (DecodeConfigMotorolaTypeII)trafficChannel.getDecodeConfiguration();
    }

    @Test
    void digitalCallThatTurnsAnalogIsANewCall()
    {
        Harness harness = new Harness();
        harness.grant(true, TALKGROUP);
        assertEquals(1, harness.mStarted.size());

        harness.analogGrant();
        assertEquals(2, harness.mStarted.size());
        assertFalse(decodeConfiguration(harness.mStartedChannels.get(1)).isDigitalVoice());
        assertEquals(2, harness.mEvents.stream().distinct().count(), "the analog call is a new call event");
        assertTrue(harness.mChannelEvents.stream().anyMatch(event ->
            event.getChannel() == harness.mStartedChannels.get(0) &&
            event.getEvent() == ChannelEvent.Event.REQUEST_DISABLE), "the digital traffic channel is stopped");
    }

    @Test
    void stoppedTrafficChannelEndsTheCallAndReturnsToThePool()
    {
        Harness harness = new Harness();
        int pool = new DecodeConfigMotorolaTypeII().getTrafficChannelPoolSize();
        harness.analogGrant();
        harness.notify(harness.mStartedChannels.get(0), ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP);
        assertEquals(2, harness.mEvents.size(), "the call event is sent again when the call ends");
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1));

        //Every traffic channel of the pool is available again
        for(int x = 1; x <= pool; x++)
        {
            harness.grant(TALKGROUP + 16 * x, CHANNEL_NUMBER + x);
        }

        assertEquals(1 + pool, harness.mStarted.size());
    }

    @Test
    void replacedCallReturnsItsTrafficChannelToThePoolWhenItStops()
    {
        Harness harness = new Harness();
        int pool = new DecodeConfigMotorolaTypeII().getTrafficChannelPoolSize();

        //Another talkgroup is granted the same channel while the first call is still being followed
        harness.analogGrant();
        harness.grant(TALKGROUP + 16, CHANNEL_NUMBER);
        assertEquals(2, harness.mStarted.size());
        assertEquals(1, harness.mChannelEvents.size());
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, harness.mChannelEvents.get(0).getEvent());
        assertEquals(harness.mStartedChannels.get(0), harness.mChannelEvents.get(0).getChannel());
        assertEquals(3, harness.mEvents.size());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1), "the event of the first call is sent again as it ends");

        //The first traffic channel stops after the second call has taken its place
        harness.notify(harness.mStartedChannels.get(0), ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP);
        assertEquals(3, harness.mEvents.size(), "the second call is not ended");

        for(int x = 1; x < pool; x++)
        {
            harness.grant(TALKGROUP + 16, CHANNEL_NUMBER + x);
        }

        assertEquals(1 + pool, harness.mStarted.size(), "the first traffic channel is in the pool again");

        //The second call ends when its own traffic channel stops
        harness.notify(harness.mStartedChannels.get(1), ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP);
        assertEquals(harness.mEvents.get(2), harness.lastEvent(), "the event of the second call is sent again");
    }

    @Test
    void callsAreCountedByOutcome()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        assertEquals(1, harness.mTally.getStarted());
        assertEquals(1, harness.mTally.get(CallOutcome.RECORDED));

        //A repeated grant is the same call
        harness.analogGrant();
        assertEquals(1, harness.mTally.getStarted());

        //A start that no tuner can take moves the call from recorded to no source
        harness.notify(harness.mStartedChannels.get(0), ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED);
        assertEquals(0, harness.mTally.get(CallOutcome.RECORDED));
        assertEquals(1, harness.mTally.get(CallOutcome.NO_SOURCE));

        Harness encrypted = new Harness();
        encrypted.grant(false, TALKGROUP | STATUS_ENCRYPTED);
        assertEquals(1, encrypted.mTally.get(CallOutcome.ENCRYPTED));

        Harness digital = new Harness();
        digital.grant(true, TALKGROUP);
        assertEquals(1, digital.mTally.get(CallOutcome.RECORDED));
    }

    @Test
    void managerStopDisablesTheTrafficChannels()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        harness.mManager.stop();
        assertEquals(1, harness.mChannelEvents.size());
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, harness.mChannelEvents.get(0).getEvent());

        //The stop notification that follows ends the call
        harness.notify(harness.mStartedChannels.get(0), ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP);
        assertEquals(harness.mEvents.get(0), harness.lastEvent());
        assertEquals(2, harness.mEvents.size());
    }

    @Test
    void rejectedStartKeepsTheCallEventAndReturnsTheTrafficChannel()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        harness.notify(harness.mStartedChannels.get(0), ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED);
        assertTrue(harness.lastDetails().startsWith(MotorolaTypeIITrafficChannelManager.CHANNEL_START_REJECTED));

        //The grant repeats: the event is updated and no other traffic channel is requested
        harness.analogGrant();
        assertEquals(1, harness.mStarted.size());
        assertEquals(harness.mEvents.get(0), harness.lastEvent());

        //Every traffic channel of the pool is available for other calls
        int pool = new DecodeConfigMotorolaTypeII().getTrafficChannelPoolSize();

        for(int x = 1; x <= pool; x++)
        {
            harness.grant(TALKGROUP + 16 * x, CHANNEL_NUMBER + x);
        }

        assertEquals(1 + pool, harness.mStarted.size());
    }

    @Test
    void groupUpdateKeepsTheCallCurrent()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        harness.update(TALKGROUP);
        assertEquals(1, harness.mStarted.size());
        assertEquals(harness.mEvents.get(0), harness.lastEvent());
        assertTrue(harness.mChannelEvents.isEmpty());
    }

    @Test
    void groupUpdateForAnotherTalkgroupEndsTheCall()
    {
        //The grant for the second call was missed.  An update does not say if a call is analog or digital.
        Harness harness = new Harness();
        harness.analogGrant();
        harness.update(TALKGROUP + 16);

        assertEquals(1, harness.mChannelEvents.size());
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, harness.mChannelEvents.get(0).getEvent());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1), "the event of the first call is sent again as it ends");
        assertEquals(1, harness.mStarted.size(), "the second call is not followed");
        assertEquals(DecodeEventType.CALL_IN_PROGRESS, harness.lastEvent().getEventType());
    }

    @Test
    void groupUpdateFlaggedEncryptedEndsAClearCall()
    {
        Harness harness = new Harness();
        harness.analogGrant();
        harness.update(TALKGROUP | STATUS_ENCRYPTED);
        assertEquals(1, harness.mChannelEvents.size());
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, harness.mChannelEvents.get(0).getEvent());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1), "the event of the clear call is sent again as it ends");
        assertEquals(DecodeEventType.CALL_GROUP_ENCRYPTED, harness.lastEvent().getEventType());
    }

    @Test
    void groupUpdateWithoutAGrantIsReportedAsOneCall()
    {
        Harness harness = new Harness();
        harness.update(TALKGROUP);
        harness.update(TALKGROUP);
        assertTrue(harness.mStarted.isEmpty());
        assertEquals(2, harness.mEvents.size());
        assertEquals(harness.mEvents.get(0), harness.mEvents.get(1));
        assertEquals(DecodeEventType.CALL_IN_PROGRESS, harness.lastEvent().getEventType());

        //A grant for the call starts following it
        harness.analogGrant();
        assertEquals(1, harness.mStarted.size());
    }

    @Test
    void grantsBeyondThePoolAreReported()
    {
        Harness harness = new Harness();
        int pool = new DecodeConfigMotorolaTypeII().getTrafficChannelPoolSize();

        for(int x = 0; x <= pool; x++)
        {
            ChannelGrant message = new AnalogGroupGrant(System.currentTimeMillis(), Words.word(RADIO, true, 0x308),
                Words.word(TALKGROUP + 16 * x, true, CHANNEL_NUMBER + x));
            MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
            identifiers.update(message.getIdentifiers());
            harness.mManager.processChannelGrant(message, identifiers,
                new MotorolaTypeIIChannel(CHANNEL_NUMBER + x, harness.mBandplan));
        }

        assertEquals(pool, harness.mStarted.size());
        assertEquals(MotorolaTypeIITrafficChannelManager.MAX_TRAFFIC_CHANNELS_EXCEEDED, harness.lastDetails());
    }
}
