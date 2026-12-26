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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the playlist channel that the signal analysis creates for an identified protocol
 */
public class AnalysisChannelTest
{
    @Test
    void everyProtocolCandidateCreatesAChannelThatBuildsDecoders()
    {
        for(ProtocolCandidate candidate: CandidateFactory.create())
        {
            if(candidate.getGroup() != CandidateGroup.PROTOCOL)
            {
                continue;
            }

            Channel channel = AnalysisChannel.create(snapshot(candidate.getName(), 1.0, 460_500_000L));
            assertNotNull(channel, candidate.getName());
            assertEquals(460_500_000L, ((SourceConfigTuner)channel.getSourceConfiguration()).getFrequency());
            List<Module> modules = DecoderFactory.getPrimaryModules(new ChannelMapModel(), channel, new AliasModel(),
                new Settings(), null, null);
            assertFalse(modules.isEmpty(), candidate.getName());
        }
    }

    @Test
    void candidateSettingsCarryIntoTheChannel()
    {
        assertEquals(Modulation.CQPSK, ((DecodeConfigP25Phase1)CandidateFactory
            .createDecodeConfiguration("P25 Phase 1 LSM")).getModulation());
        assertEquals(Modulation.C4FM, ((DecodeConfigP25Phase1)CandidateFactory
            .createDecodeConfiguration("P25 Phase 1 C4FM")).getModulation());
        assertTrue(((DecodeConfigEDACS)CandidateFactory.createDecodeConfiguration("EDACS ESK")).isEsk());
        assertNull(CandidateFactory.createDecodeConfiguration("CTCSS"));
    }

    @Test
    void onlyACertainIdentificationAtAKnownFrequencyIsPlayable()
    {
        assertTrue(AnalysisChannel.isPlayable(snapshot("DMR", 1.0, 460_500_000L)));
        assertFalse(AnalysisChannel.isPlayable(snapshot("DMR", 0.95, 460_500_000L)));
        assertFalse(AnalysisChannel.isPlayable(snapshot("DMR", 1.0, 0)));
        assertFalse(AnalysisChannel.isPlayable(null));
    }

    @Test
    void channelFrequencySnapsToTheRaster()
    {
        //6.25 kHz above 300 MHz, 2.5 kHz below; a carrier between channels keeps its own frequency
        assertEquals(460_500_000L, SignalHeuristics.getChannelFrequency(460_500_000L, 290.0));
        assertEquals(152_517_500L, SignalHeuristics.getChannelFrequency(152_517_500L, 74.0));
        assertEquals(851_428_100L, SignalHeuristics.getChannelFrequency(851_425_000L, 3100.0));
        assertEquals(460_500_000L, SignalHeuristics.getChannelFrequency(460_500_000L, Double.NaN));
    }

    @Test
    void detailsShowTheSystemBeforeTheSite()
    {
        ProtocolDetails details = new ProtocolDetails(null);
        details.add("LRA", "5");
        details.add("NAC", "3");
        details.add("Site", "1");
        details.add("System", "2");
        details.add("WACN", "4");
        details.add("Area", "9");
        assertEquals(List.of("WACN 4", "System 2", "Area 9", "Site 1", "NAC 3", "LRA 5"), details.getDetails());
    }

    private static AnalysisSnapshot snapshot(String protocol, double score, long channelFrequency)
    {
        CandidateResult result = new CandidateResult(protocol, CandidateGroup.PROTOCOL, score, 100, 0, null, null);
        return new AnalysisSnapshot(AnalysisState.COMPLETE, 30000, 0.0, 10000.0, 30.0, List.of(result), List.of(),
            null, channelFrequency);
    }
}
