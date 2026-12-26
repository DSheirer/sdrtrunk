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
package io.github.dsheirer.module.decode.p25;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.MutableIdentifierCollection;
import io.github.dsheirer.module.decode.p25.hvd.DecodeConfigP25HVD;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderState;
import io.github.dsheirer.module.decode.p25.phase1.P25P1MessageProcessor;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.Opcode;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.harris.osp.L3HarrisHVDChannelAnnouncement;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.FrequencyBandUpdate;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.FrequencyBandUpdateTDMA;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class L3HarrisHVDChannelAnnouncementTest
{
    private static final P25P1DataUnitID DUID = P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1;
    private static final long HVD = 859_887_500L;
    private final List<ChannelStartProcessingRequest> mRequests = new ArrayList<>();
    private final P25P1MessageProcessor mProcessor = new P25P1MessageProcessor();
    private final Channel mParent = new Channel("Amsterdam");
    private final DecodeConfigP25Phase1 mConfig = new DecodeConfigP25Phase1();
    private P25TrafficChannelManager mManager;
    private P25P1DecoderState mState;

    private void setup(boolean ignore, int pool)
    {
        mConfig.setTrafficChannelPoolSize(pool);
        mConfig.setIgnoreDataCalls(ignore);
        mParent.setDecodeConfiguration(mConfig);
        mManager = new P25TrafficChannelManager(mParent);
        EventBus bus = new EventBus();
        bus.register(this);
        mManager.setInterModuleEventBus(bus);
        mManager.setCurrentControlFrequency(855_812_500L, mParent);
        mState = new P25P1DecoderState(mParent, mManager);
        mProcessor.setMessageListener(mState::receive);
    }

    @Subscribe
    public void start(ChannelStartProcessingRequest request)
    {
        mRequests.add(request);
    }

    //Decoded Amsterdam TSBK. Only the first of the two channels is started.
    private L3HarrisHVDChannelAnnouncement announcement()
    {
        return new L3HarrisHVDChannelAnnouncement(DUID, CorrectedBinaryMessage.loadHex("81A4110D858E8622FFFF1513"),
            105, 1000);
    }

    @Test
    void announcementWithoutChannelsNeverStarts()
    {
        setup(false, 1);
        band();
        var message = new L3HarrisHVDChannelAnnouncement(DUID,
            CorrectedBinaryMessage.loadHex("81A4110DFFFFFFFFFFFF0000"), 105, 1000);
        mProcessor.receive(message);
        assertFalse(message.hasChannel());
        assertTrue(mRequests.isEmpty());
    }

    @Test
    void listsAllChannels()
    {
        setup(true, 1);
        band();
        var message = announcement();
        mProcessor.receive(message);
        assertEquals(List.of(HVD, 860_812_500L),
            message.getHVDChannels().stream().map(APCO25Channel::getDownlinkFrequency).toList());
        assertEquals(message.getHVDChannels().getFirst(), message.getChannel());
        assertEquals(3, mState.getActivitySummary().split("HVD Data \\(Announced\\)", -1).length);
    }

    private void band()
    {
        mProcessor.receive(new FrequencyBandUpdateTDMA(DUID, CorrectedBinaryMessage.loadHex("B300833840640A250BC002AA"),
            105, 500));
    }

    @Test
    void waitsForBandAndStartsOneCarrier()
    {
        setup(false, 3);
        mProcessor.receive(announcement());
        assertTrue(mRequests.isEmpty());
        band();
        var invalid = announcement();
        invalid.setValid(false);
        mProcessor.receive(invalid);
        assertTrue(mRequests.isEmpty());
        var message = announcement();
        assertEquals(Opcode.HARRIS_OSP_HVD_CHANNEL_ANNOUNCEMENT, message.getOpcode());
        mProcessor.receive(message);
        mProcessor.receive(announcement());
        assertEquals(1, mRequests.size());
        ChannelStartProcessingRequest request = mRequests.getFirst();
        assertEquals(HVD, request.getChannelDescriptor().getDownlinkFrequency());
        Channel child = request.getChannel();
        assertTrue(child.isTrafficChannel());
        assertEquals(HVD, ((SourceConfigTuner)child.getSourceConfiguration()).getFrequency());
        assertInstanceOf(DecodeConfigP25HVD.class, child.getDecodeConfiguration());
        assertEquals(1, child.getDecodeConfiguration().getTimeslotCount());
    }

    @Test
    void noDataCallsStillShowsAnnouncement()
    {
        setup(true, 1);
        band();
        mProcessor.receive(announcement());
        assertTrue(mRequests.isEmpty());
        assertTrue(mState.getActivitySummary().contains("HVD Data (Announced)"));
    }

    @Test
    void noPoolNoStart()
    {
        setup(false, 0);
        band();
        mProcessor.receive(announcement());
        assertTrue(mRequests.isEmpty());
    }

    @Test
    void protectsControlChannelAndRestoresPoolForVoice()
    {
        setup(false, 1);
        band();
        mManager.setCurrentControlFrequency(HVD, mParent);
        mProcessor.receive(announcement());
        assertTrue(mRequests.isEmpty());
        mManager.setCurrentControlFrequency(855_812_500L, mParent);
        mProcessor.receive(announcement());
        Channel child = mRequests.getFirst().getChannel();
        mManager.getChannelEventListener().receive(new ChannelEvent(child,
            ChannelEvent.Event.NOTIFICATION_PROCESSING_START_REJECTED));
        assertSame(mConfig, child.getDecodeConfiguration());
        mProcessor.receive(announcement());
        assertEquals(2, mRequests.size());
        mManager.getChannelEventListener().receive(new ChannelEvent(child, ChannelEvent.Event.NOTIFICATION_PROCESSING_STOP));
        APCO25Channel voice = APCO25Channel.create(0, 319);
        voice.setFrequencyBand(new FrequencyBandUpdate(DUID, CorrectedBinaryMessage.loadHex("BD000322D0640A250BC0CC4E"),
            105, 1200));
        MutableIdentifierCollection identifiers = new MutableIdentifierCollection();
        identifiers.update(APCO25Talkgroup.create(123));
        mManager.processP1ControlDirectedChannelGrant(voice, VoiceServiceOptions.createUnencrypted(), identifiers,
            Opcode.OSP_GROUP_VOICE_CHANNEL_GRANT, 1500, "test");
        assertEquals(3, mRequests.size());
        assertSame(mConfig, mRequests.getLast().getChannel().getDecodeConfiguration());
    }
}
