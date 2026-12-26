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
package io.github.dsheirer.module.decode.p25.phase2.message.mac;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.identifier.patch.PatchGroupManager;
import io.github.dsheirer.module.decode.event.ActivitySummary;
import io.github.dsheirer.module.decode.p25.P25TrafficChannelManager;
import io.github.dsheirer.module.decode.p25.hvd.DecodeConfigP25HVD;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp.FrequencyBandUpdateTDMA;
import io.github.dsheirer.module.decode.p25.phase2.DecodeConfigP25Phase2;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderState;
import io.github.dsheirer.module.decode.p25.phase2.P25P2NetworkConfigurationMonitor;
import io.github.dsheirer.module.decode.p25.phase2.enumeration.DataUnitID;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructure;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.l3harris.L3HarrisHVDChannelAnnouncement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks the Phase 2 form of the announcement, using messages from two sites.
 */
class L3HarrisHVDChannelAnnouncementMacTest
{
    private static final String THREE_CHANNELS = "81A40C09110D830A83F28536";
    private static final String NO_CHANNELS = "81A4120F110DFFFFFFFFFFFFFFFFFFFFFFFF";

    /** Parses the structure after the PDU header octet, with another structure after it */
    private static L3HarrisHVDChannelAnnouncement parse(String message)
    {
        MacStructure structure = MacMessageFactory.createMacStructure(
            CorrectedBinaryMessage.loadHex("1C" + message + "7A0102030405060708"), 8);
        assertEquals(MacOpcode.L3HARRIS_81_HVD_CHANNEL_ANNOUNCEMENT, structure.getOpcode());
        return assertInstanceOf(L3HarrisHVDChannelAnnouncement.class, structure);
    }

    private static String summary(L3HarrisHVDChannelAnnouncement... announcements)
    {
        P25P2NetworkConfigurationMonitor monitor = new P25P2NetworkConfigurationMonitor();

        for(L3HarrisHVDChannelAnnouncement announcement: announcements)
        {
            monitor.processMacMessage(new MacMessage(1, DataUnitID.UNSCRAMBLED_LCCH, announcement.getMessage(), 0,
                announcement));
        }

        ActivitySummary summary = new ActivitySummary("test");
        monitor.addActivitySummary(summary);
        return summary.toString();
    }

    @Test
    void listsChannels()
    {
        L3HarrisHVDChannelAnnouncement message = parse(THREE_CHANNELS);
        assertEquals("[8-778, 8-1010, 8-1334]", message.getHVDChannels().toString());
        assertEquals(3, message.getChannels().size());
        assertTrue(message.toString().endsWith("MSG:" + THREE_CHANNELS));
        assertTrue(summary(message).contains("HVD Data (Announced)"));
    }

    @Test
    void noChannels()
    {
        L3HarrisHVDChannelAnnouncement message = parse(NO_CHANNELS);
        assertTrue(message.getHVDChannels().isEmpty());
        assertTrue(message.toString().contains("NO CHANNELS"));
        assertFalse(summary(parse(THREE_CHANNELS), message).contains("HVD Data"));
    }

    /** Traffic channel start requests, using a control channel at the frequency */
    private static List<ChannelStartProcessingRequest> requests(String message, boolean ignoreDataCalls,
                                                                long controlFrequency)
    {
        DecodeConfigP25Phase2 config = new DecodeConfigP25Phase2();
        config.setIgnoreDataCalls(ignoreDataCalls);
        config.setTrafficChannelPoolSize(3);
        Channel parent = new Channel("Test");
        parent.setDecodeConfiguration(config);
        P25TrafficChannelManager manager = new P25TrafficChannelManager(parent);
        List<ChannelStartProcessingRequest> requests = new ArrayList<>();
        EventBus bus = new EventBus();
        bus.register(new Object()
        {
            @Subscribe
            public void start(ChannelStartProcessingRequest request)
            {
                requests.add(request);
            }
        });
        manager.setInterModuleEventBus(bus);
        manager.setCurrentControlFrequency(controlFrequency, parent);
        L3HarrisHVDChannelAnnouncement announcement = parse(message);
        FrequencyBandUpdateTDMA band = new FrequencyBandUpdateTDMA(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1,
            CorrectedBinaryMessage.loadHex("B300833840640A250BC002AA"), 0, 0);
        announcement.getHVDChannels().forEach(channel -> channel.setFrequencyBand(band));
        P25P2DecoderState state = new P25P2DecoderState(parent, 1, manager, new PatchGroupManager());

        //The announcement repeats
        for(int x = 0; x < 3; x++)
        {
            state.receive(new MacMessage(1, DataUnitID.UNSCRAMBLED_LCCH, announcement.getMessage(), x, announcement));
        }

        return requests;
    }

    @Test
    void startsFirstChannelOnce()
    {
        List<ChannelStartProcessingRequest> requests = requests(THREE_CHANNELS, false, 851_000_000L);
        assertEquals(1, requests.size());
        assertEquals(855_862_500L, requests.getFirst().getChannelDescriptor().getDownlinkFrequency());
        assertTrue(requests.getFirst().getChannel().isTrafficChannel());
        assertInstanceOf(DecodeConfigP25HVD.class, requests.getFirst().getChannel().getDecodeConfiguration());
    }

    @Test
    void doesNotStart()
    {
        assertTrue(requests(THREE_CHANNELS, true, 851_000_000L).isEmpty(), "Ignore data calls");
        assertTrue(requests(THREE_CHANNELS, false, 855_862_500L).isEmpty(), "Current control channel");
        assertTrue(requests(NO_CHANNELS, false, 851_000_000L).isEmpty(), "No channels");
    }

    @Test
    void truncated()
    {
        CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex("1C81A40C09110D830A83");
        assertEquals("[8-778]", new L3HarrisHVDChannelAnnouncement(message, 8).getHVDChannels().toString());
    }
}
