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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.DgpsCandidate;
import io.github.dsheirer.module.analyze.Fsk4BurstCandidate;
import io.github.dsheirer.module.analyze.HvdSmrCandidate;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Channels of a whole survey's playlist
 */
class SurveyPlaylistTest
{
    private static int sId;

    private static SurveyEntry entry(long frequency, SurveyEntry.Status status, String protocol, String channelType)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(++sId);
        entry.setFrequency(frequency);
        entry.setBandwidth(11000);
        entry.setStatus(status);
        entry.setProtocol(protocol);
        entry.setChannelType(channelType);
        entry.setDetails(new LinkedHashMap<>(Map.of()));
        return entry;
    }

    private static Channel channel(SurveyEntry entry)
    {
        return SurveyPlaylist.createPlaylistChannel(entry, "Survey");
    }

    /**
     * Test: control channels and conventional repeaters get their protocol's decoder, and the traffic and data
     * channels of trunked systems are left out
     */
    @Test
    void controlAndConventionalChannels()
    {
        SurveyEntry control = entry(851_012_500, SurveyEntry.Status.IDENTIFIED, "P25 Phase 1 C4FM", "Control");
        SurveyEntry repeater = entry(453_100_000, SurveyEntry.Status.IDENTIFIED, "DMR", "Voice");
        SurveyEntry ltr = entry(857_512_500, SurveyEntry.Status.IDENTIFIED, "LTR", "Repeater");

        assertEquals(DecoderType.P25_PHASE1, channel(control).getDecodeConfiguration().getDecoderType());
        assertEquals(851_012_500, ((SourceConfigTuner)channel(control).getSourceConfiguration()).getFrequency());
        assertEquals(DecoderType.DMR, channel(repeater).getDecodeConfiguration().getDecoderType());
        assertEquals(DecoderType.LTR, channel(ltr).getDecodeConfiguration().getDecoderType());

        assertNull(channel(entry(852_000_000, SurveyEntry.Status.IDENTIFIED, "P25 Phase 1 C4FM", "Traffic")));
        assertNull(channel(entry(852_100_000, SurveyEntry.Status.IDENTIFIED, "DMR", "Data")));
        assertNull(channel(entry(852_200_000, SurveyEntry.Status.IDENTIFIED, "DMR",
            CandidateFactory.ENHANCED_DATA_REVERT)));
    }

    /**
     * Test: standalone data protocols are not traffic channels of a trunked system, so each gets a channel
     */
    @Test
    void standaloneDataProtocolsGetPlaylistChannels()
    {
        for(String protocol: List.of(DgpsCandidate.NAME, Fsk4BurstCandidate.NAME, HvdSmrCandidate.NAME))
        {
            SurveyEntry data = entry(413_000_000, SurveyEntry.Status.IDENTIFIED, protocol, "Data");
            assertFalse(SurveyPlaylist.isFollowedChannel(data), protocol);
            assertTrue(SurveyPlaylist.isPlaylistCandidate(data), protocol);
            assertNotNull(channel(data), protocol);
        }

        SurveyEntry dgps = entry(413_000_000, SurveyEntry.Status.IDENTIFIED, DgpsCandidate.NAME, "Data");
        assertEquals(DecoderType.DGPS, channel(dgps).getDecodeConfiguration().getDecoderType());
        assertEquals(1, SurveyPlaylist.createChannels(new SurveyResults(), List.of(dgps)).size());
        SurveyPlaylist.PlaylistChannels playlist = SurveyPlaylist.createPlaylistChannels(new SurveyResults(),
            List.of(dgps));
        assertEquals(1, playlist.channels().size());
        assertEquals(1, playlist.conventional());
        assertEquals(0, playlist.followed());
    }

    /**
     * Test: a signal of unknown protocol, analyzed or not, gets an NBFM decoder, as wide as the signal
     */
    @Test
    void unknownProtocolGetsNBFM()
    {
        SurveyEntry unknown = entry(462_562_500, SurveyEntry.Status.UNIDENTIFIED, SurveyFingerprint.UNKNOWN, null);
        SurveyEntry detected = entry(462_587_500, SurveyEntry.Status.DETECTED, null, null);
        detected.setBandwidth(16000);

        Channel channel = channel(unknown);
        assertEquals(DecoderType.NBFM, channel.getDecodeConfiguration().getDecoderType());
        assertEquals(DecodeConfigAnalog.Bandwidth.BW_12_5,
            ((DecodeConfigNBFM)channel.getDecodeConfiguration()).getBandwidth());
        assertTrue(channel.getName().startsWith(SurveyFingerprint.UNKNOWN), channel.getName());
        assertEquals(DecodeConfigAnalog.Bandwidth.BW_25_0,
            ((DecodeConfigNBFM)channel(detected).getDecodeConfiguration()).getBandwidth());
    }

    /**
     * Test: carriers and wideband signals are left out, and a possible identification keeps its protocol's decoder
     */
    @Test
    void carriersWidebandAndPossible()
    {
        assertNull(channel(entry(460_000_000, SurveyEntry.Status.UNIDENTIFIED, SurveyFingerprint.CARRIER, null)));
        assertNull(channel(entry(460_100_000, SurveyEntry.Status.UNIDENTIFIED, SurveyFingerprint.WIDEBAND, null)));

        Channel possible = channel(entry(460_200_000, SurveyEntry.Status.POSSIBLE, "DMR", "Voice"));
        assertEquals(DecoderType.DMR, possible.getDecodeConfiguration().getDecoderType());
        assertTrue(possible.getName().endsWith("(Possible)"), possible.getName());
    }

    /**
     * Test: the counts of each kind of channel, and of the signals left out
     */
    @Test
    void counts()
    {
        List<SurveyEntry> entries = List.of(
            entry(851_012_500, SurveyEntry.Status.IDENTIFIED, "P25 Phase 1 C4FM", "Control"),
            entry(851_512_500, SurveyEntry.Status.IDENTIFIED, "P25 Phase 1 C4FM", "Traffic"),
            entry(852_012_500, SurveyEntry.Status.IDENTIFIED, "P25 Phase 1 C4FM", "Traffic"),
            entry(453_100_000, SurveyEntry.Status.IDENTIFIED, "DMR", "Voice"),
            entry(462_562_500, SurveyEntry.Status.UNIDENTIFIED, SurveyFingerprint.UNKNOWN, null),
            entry(460_000_000, SurveyEntry.Status.UNIDENTIFIED, SurveyFingerprint.CARRIER, null));

        SurveyPlaylist.PlaylistChannels playlist = SurveyPlaylist.createPlaylistChannels(new SurveyResults(), entries);
        assertEquals(3, playlist.channels().size());
        assertEquals(1, playlist.control());
        assertEquals(1, playlist.conventional());
        assertEquals(1, playlist.unknown());
        assertEquals(2, playlist.followed());
        assertEquals(1, playlist.other());
    }
}
