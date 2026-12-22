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

package io.github.dsheirer.module.decode.tetrapol;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.tetrapol.channel.TetrapolChannel;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolTalkgroupIdentifier;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the TETRAPOL traffic channel manager's allocation of traffic channels for voice channel assignments.
 */
public class TetrapolTrafficChannelManagerTest
{
    private static final long CHANNEL_12_FREQUENCY = 393_440_000L;
    private static final long CHANNEL_13_FREQUENCY = 393_452_500L;
    private final List<ChannelStartProcessingRequest> mRequests = new ArrayList<>();
    private final List<IDecodeEvent> mEvents = new ArrayList<>();
    private final List<ChannelEvent> mChannelEvents = new ArrayList<>();
    private TetrapolTrafficChannelManager mManager;
    private DecodeConfigTetrapol mConfig;

    @BeforeEach
    public void setup()
    {
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        mConfig = config;
        config.setTrafficChannelPoolSize(1);
        config.setChannelMap(new ArrayList<>(List.of(new ChannelFrequency(12, CHANNEL_12_FREQUENCY, 0),
            new ChannelFrequency(13, CHANNEL_13_FREQUENCY, 0))));
        Channel parent = new Channel("Control", Channel.ChannelType.STANDARD);
        parent.setDecodeConfiguration(config);

        mRequests.clear();
        mEvents.clear();
        mChannelEvents.clear();
        mManager = new TetrapolTrafficChannelManager(parent);
        EventBus eventBus = new EventBus();
        eventBus.register(this);
        mManager.setInterModuleEventBus(eventBus);
        mManager.addDecodeEventListener(mEvents::add);
        mManager.setChannelEventListener(mChannelEvents::add);
    }

    @Subscribe
    public void request(ChannelStartProcessingRequest request)
    {
        mRequests.add(request);
    }

    private static MutableIdentifierCollection talkgroup(int group)
    {
        MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
        identifiers.update(TetrapolTalkgroupIdentifier.createTo(group));
        return identifiers;
    }

    @Test
    public void allocatesTrafficChannelWithScramblingCode()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        assertEquals(1, mRequests.size());
        ChannelStartProcessingRequest request = mRequests.getFirst();
        Channel trafficChannel = request.getChannel();
        assertTrue(trafficChannel.isTrafficChannel());
        assertEquals(CHANNEL_12_FREQUENCY, ((SourceConfigTuner)trafficChannel.getSourceConfiguration()).getFrequency());
        DecodeConfigTetrapol trafficConfig = (DecodeConfigTetrapol)trafficChannel.getDecodeConfiguration();
        assertEquals(104, trafficConfig.getScramblingCode());
        assertEquals(12, ((TetrapolChannel)request.getChannelDescriptor()).getChannelId());
        assertEquals(1, mManager.getAllocatedChannelCount());
    }

    @Test
    public void repeatedAssignmentUpdatesTheCall()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1500);
        assertEquals(1, mRequests.size());
        assertEquals(1, mManager.getAllocatedChannelCount());
    }

    /**
     * The control channel stops repeating the assignment when the call ends: an assignment after a longer gap starts
     * a new call, and the ended call's event keeps the time of its last repeat.
     */
    @Test
    public void assignmentAfterGapStartsNewCall()
    {
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 1000);
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 1500);
        IDecodeEvent first = mEvents.getLast();
        long gap = TetrapolTrafficChannelManager.CALL_STALE_THRESHOLD_MS + 1;
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 1500 + gap);
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 2000 + gap);

        assertNotSame(first, mEvents.getLast());
        assertEquals(500, first.getDuration());
        assertEquals(500, mEvents.getLast().getDuration());
    }

    /**
     * A recording that restarts replays earlier timestamps: the replayed assignment starts a new call instead of
     * extending the call from the previous pass.
     */
    @Test
    public void restartedTimestampsStartNewCall()
    {
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 20_000);
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 22_000);
        IDecodeEvent first = mEvents.getLast();
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 13_000);

        assertNotSame(first, mEvents.getLast());
        assertEquals(2000, first.getDuration());
    }

    /**
     * A traffic channel that is still processing the channel stays allocated when a new call starts after a gap.
     */
    @Test
    public void assignmentAfterGapKeepsTrafficChannel()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        mManager.processChannelGrant(12, 104, false, talkgroup(1234),
            2000 + TetrapolTrafficChannelManager.CALL_STALE_THRESHOLD_MS);

        assertEquals(1, mRequests.size());
        assertEquals(1, mManager.getAllocatedChannelCount());
        assertTrue(mChannelEvents.isEmpty());
    }

    /**
     * The control channel announces a dedicated data channel: a traffic channel decodes it with its downlink
     * scrambling code, once while it runs.
     */
    @Test
    public void dataChannelStartsTrafficChannel()
    {
        mManager.processDataChannel(13, 16, 1000);
        mManager.processDataChannel(13, 16, 12_000);

        assertEquals(1, mRequests.size());
        Channel trafficChannel = mRequests.getFirst().getChannel();
        assertEquals(CHANNEL_13_FREQUENCY, ((SourceConfigTuner)trafficChannel.getSourceConfiguration()).getFrequency());
        DecodeConfigTetrapol trafficConfig = (DecodeConfigTetrapol)trafficChannel.getDecodeConfiguration();
        assertEquals(16, trafficConfig.getScramblingCode());
        assertTrue(trafficConfig.isDataChannel());
        assertEquals("Dedicated Data Channel", mEvents.getLast().getDetails());

        //It returns to the pool when it stops, and the next announcement starts it again
        mManager.getChannelEventListener().receive(new ChannelEvent(trafficChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        assertEquals(0, mManager.getAllocatedChannelCount());
        mManager.processDataChannel(13, 16, 23_000);
        assertEquals(2, mRequests.size());
    }

    @Test
    public void ignoredDataChannelIsNotFollowed()
    {
        mConfig.setIgnoreDataCalls(true);
        mManager.processDataChannel(13, 16, 1000);
        assertEquals(0, mRequests.size());
    }

    @Test
    public void unmappedDataChannelIsNotFollowed()
    {
        mManager.processDataChannel(99, 16, 1000);
        assertEquals(0, mRequests.size());
    }

    private static MutableIdentifierCollection talkgroupAndRadio(int group, int radio)
    {
        MutableIdentifierCollection identifiers = talkgroup(group);
        identifiers.update(TetrapolRadioIdentifier.createFrom(radio));
        return identifiers;
    }

    private static String from(IDecodeEvent event)
    {
        return event.getIdentifierCollection().getIdentifiers(Role.FROM).stream().map(Object::toString).findFirst()
            .orElse(null);
    }

    /**
     * The traffic channel reports the talking party of the call: the control channel's grant event shows it.
     */
    @Test
    public void trafficChannelUpdatesGrantEvent()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(751), 1000);
        IDecodeEvent grant = mEvents.getLast();
        TetrapolChannel channel = (TetrapolChannel)mRequests.getFirst().getChannelDescriptor();

        mManager.processTrafficCall(channel, talkgroupAndRadio(751, 260717596), 1200);
        assertSame(grant, mEvents.getLast());
        assertEquals("260-7-17-596", from(grant));

        //The control channel repeats the grant: the event keeps the talking party
        mManager.processChannelGrant(12, 104, false, talkgroup(751), 1500);
        mManager.processTrafficCallEnd(channel, 1600);
        assertSame(grant, mEvents.getLast());
        assertEquals("260-7-17-596", from(grant));
        assertEquals(600, grant.getDuration());
    }

    /**
     * A different talking party on the channel is a new transmission with its own event, which the grant repeats then
     * update.
     */
    @Test
    public void newTalkingPartyStartsNewEvent()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(751), 1000);
        TetrapolChannel channel = (TetrapolChannel)mRequests.getFirst().getChannelDescriptor();
        mManager.processTrafficCall(channel, talkgroupAndRadio(751, 260717596), 1200);
        IDecodeEvent first = mEvents.getLast();

        mManager.processTrafficCall(channel, talkgroupAndRadio(751, 260717638), 3000);
        IDecodeEvent second = mEvents.getLast();
        assertNotSame(first, second);
        assertEquals("260-7-17-596", from(first));
        assertEquals("260-7-17-638", from(second));
        assertEquals(1, second.getIdentifierCollection().getIdentifiers(Role.FROM).size());

        mManager.processChannelGrant(12, 104, false, talkgroup(751), 3500);
        assertSame(second, mEvents.getLast());
        assertEquals(1, mRequests.size());
    }

    @Test
    public void unmappedChannelIsNotFollowed()
    {
        mManager.processChannelGrant(99, 104, false, talkgroup(1234), 1000);
        assertEquals(0, mRequests.size());
        assertTrue(mEvents.getLast().getDetails().contains("No Frequency"), mEvents.getLast().getDetails());
    }

    @Test
    public void poolLimitsTrafficChannels()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        mManager.processChannelGrant(13, 105, false, talkgroup(2345), 1000);
        assertEquals(1, mRequests.size());
        assertEquals(TetrapolTrafficChannelManager.MAX_TRAFFIC_CHANNELS_EXCEEDED, mEvents.getLast().getDetails());
    }

    @Test
    public void stoppedTrafficChannelReturnsToPool()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        Channel trafficChannel = mRequests.getFirst().getChannel();
        mManager.getChannelEventListener().receive(new ChannelEvent(trafficChannel,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        assertEquals(0, mManager.getAllocatedChannelCount());

        mManager.processChannelGrant(13, 105, false, talkgroup(2345), 2000);
        assertEquals(2, mRequests.size());
        assertEquals(105, ((DecodeConfigTetrapol)mRequests.getLast().getChannel().getDecodeConfiguration())
            .getScramblingCode());
    }

    @Test
    public void newCallOnChannelReplacesTheCall()
    {
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1000);
        Channel first = mRequests.getFirst().getChannel();
        mManager.processChannelGrant(12, 104, false, talkgroup(2345), 2000);

        //The first call's traffic channel is disabled, and the pool's only channel returns once it stops
        assertEquals(ChannelEvent.Event.REQUEST_DISABLE, mChannelEvents.getLast().getEvent());
        assertEquals(1, mRequests.size());
        mManager.getChannelEventListener().receive(new ChannelEvent(first,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        mManager.processChannelGrant(12, 104, false, talkgroup(2345), 2500);
        assertEquals(2, mRequests.size());
        assertEquals(1, mManager.getAllocatedChannelCount());
    }

    /**
     * The encryption follows the latest assignment of the channel, also when the same talkgroup changes it.
     */
    @Test
    public void encryptionFollowsLatestAssignment()
    {
        mManager.processChannelGrant(12, 104, true, talkgroup(1234), 1000);
        TetrapolChannel channel = (TetrapolChannel)mRequests.getFirst().getChannelDescriptor();
        assertTrue(mManager.isEncrypted(channel));
        mManager.processChannelGrant(12, 104, false, talkgroup(1234), 1500);
        assertFalse(mManager.isEncrypted(channel));
        mManager.processChannelGrant(12, 104, true, talkgroup(1234), 2000);
        assertTrue(mManager.isEncrypted(channel));
    }
}
