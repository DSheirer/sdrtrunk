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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.tetrapol.channel.TetrapolChannel;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.DedicatedDataChannelDescription;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.NeighbouringCell;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Tsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduFactory;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Channel plan frequencies, and the dedicated data channel description, with the values of the 392.30 MHz control
 * channel recording: group activations of channel 2480 (393.44 MHz) and 2516 (393.80 MHz), and a dedicated data
 * channel 2385 (392.49 MHz).
 */
public class ChannelPlanTest
{
    /**
     * D_DDCH_DESCRIPTION TSDU from the recording: CODOP 97, 1 channel, CHANNEL_ID 0x951 (2385), uplink SCR 0x3F (63)
     * and downlink SCR 0x10 (16).
     */
    private static final int[] DDCH_DESCRIPTION = {0x97, 0x19, 0x51, 0x3F, 0x10};

    /**
     * D_NEIGHBOURING_CELL TSDU with the 3 neighbour cells of the recording: BN_NB 0, CHANNEL_ID 2245, 2247 and 2238,
     * and ADJACENT_PARAM 0x83 (same base network, different location area, RXLEV_ACCESS 3).
     */
    private static final int[] NEIGHBOURING_CELL = {0x94, 0x03, 0x00, 0x08, 0xC5, 0x83, 0x08, 0xC7, 0x83, 0x08, 0xBE,
        0x83};

    private static DecodeConfigTetrapol channelPlan()
    {
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        config.setChannelSpacing(10_000);
        config.setReferenceChannelId(2480);
        config.setReferenceFrequency(393_440_000L);
        return config;
    }

    private static CorrectedBinaryMessage octets(int[] octets)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(octets.length * 8);

        for(int x = 0; x < octets.length * 8; x++)
        {
            if(((octets[x / 8] >> (7 - x % 8)) & 1) == 1)
            {
                message.set(x);
            }
        }

        return message;
    }

    @Test
    public void channelPlanFrequencies()
    {
        DecodeConfigTetrapol config = channelPlan();
        assertTrue(config.hasChannelPlan());
        assertEquals(393_800_000L, config.getDownlinkFrequency(2516));
        assertEquals(392_490_000L, config.getDownlinkFrequency(2385));
        assertEquals(368_640_000L, config.getDownlinkFrequency(0), "Base frequency");

        //The base frequency as the reference gives the same plan
        DecodeConfigTetrapol base = new DecodeConfigTetrapol();
        base.setChannelSpacing(10_000);
        base.setReferenceFrequency(368_640_000L);
        assertEquals(393_440_000L, base.getDownlinkFrequency(2480));
    }

    @Test
    public void channelMapOverridesChannelPlan()
    {
        DecodeConfigTetrapol config = channelPlan();
        config.setChannelMap(new ArrayList<>(List.of(new ChannelFrequency(2516, 400_000_000L, 410_000_000L))));
        assertEquals(400_000_000L, config.getDownlinkFrequency(2516));
        assertEquals(410_000_000L, config.getUplinkFrequency(2516));
        assertEquals(393_440_000L, config.getDownlinkFrequency(2480));
        assertEquals(0, config.getUplinkFrequency(2480), "The channel plan doesn't cover the uplink");

        TetrapolChannel channel = TetrapolChannel.create(2385, 16, config);
        assertTrue(channel.hasFrequency());
        assertEquals(392_490_000L, channel.getDownlinkFrequency());
    }

    @Test
    public void noChannelPlan()
    {
        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        assertFalse(config.hasChannelPlan());
        assertEquals(0, config.getDownlinkFrequency(2480));

        //A spacing without a reference frequency isn't a channel plan
        config.setChannelSpacing(10_000);
        assertFalse(config.hasChannelPlan());
        assertFalse(TetrapolChannel.create(2480, 104, config).hasFrequency());
    }

    @Test
    public void dedicatedDataChannelDescription()
    {
        Tsdu tsdu = TsduFactory.create(octets(DDCH_DESCRIPTION), 0, 0, TetrapolLogicalChannel.SDCH);
        DedicatedDataChannelDescription description = assertInstanceOf(DedicatedDataChannelDescription.class, tsdu);
        assertEquals(1, description.getChannelCount());
        assertEquals(2385, description.getChannelId(0));
        assertEquals(63, description.getUplinkScramblingCode(0));
        assertEquals(16, description.getDownlinkScramblingCode(0));
        assertTrue(description.toString().contains("[CHANNEL:2385 UP SCR:63 DOWN SCR:16]"), description.toString());
    }

    @Test
    public void neighbouringCellParameters()
    {
        Tsdu tsdu = TsduFactory.create(octets(NEIGHBOURING_CELL), 0, 0, TetrapolLogicalChannel.SDCH);
        NeighbouringCell cells = assertInstanceOf(NeighbouringCell.class, tsdu);
        assertEquals(3, cells.getCellCount());
        assertEquals(2245, cells.getChannelId(0));
        assertEquals(0, cells.getBnNumber(0));
        assertTrue(cells.isSameBaseNetwork(0));
        assertFalse(cells.isSameLocationArea(0));
        assertFalse(cells.isExperimental(0));
        assertEquals(3, cells.getRxLevelAccess(0));
        assertEquals("SAME (26)", cells.getBaseNetworkDescription(0, 26));
        assertTrue(cells.toString().contains("[CHANNEL:2245 BN:SAME LOC AREA:DIFFERENT RXLEV ACCESS:3]"),
            cells.toString());
    }

    @Test
    public void channelDetailsShowDedicatedDataChannel()
    {
        Channel parent = new Channel("Control", Channel.ChannelType.STANDARD);
        parent.setDecodeConfiguration(channelPlan());
        TetrapolDecoderState state = new TetrapolDecoderState(new TetrapolTrafficChannelManager(parent), false);
        state.addDecodeEventListener(event -> {});
        state.start();
        state.receive(TsduFactory.create(octets(DDCH_DESCRIPTION), 0, 0, TetrapolLogicalChannel.SDCH));
        state.receive(TsduFactory.create(octets(NEIGHBOURING_CELL), 0, 0, TetrapolLogicalChannel.SDCH));

        String summary = state.getActivitySummary();
        assertTrue(summary.contains("Dedicated Data Channels"), summary);
        assertTrue(summary.contains("2385"), summary);
        assertTrue(summary.contains("392.49000 MHz"), summary);
        assertTrue(summary.contains("391.09000 MHz"), summary);
        assertTrue(summary.contains("Different"), summary);
    }
}
