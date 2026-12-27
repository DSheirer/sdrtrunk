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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.analyze.AFSKMode;
import io.github.dsheirer.module.analyze.DataCandidate;
import io.github.dsheirer.module.analyze.HvdSmrCandidate;
import io.github.dsheirer.module.analyze.OpenSkyCandidate;
import io.github.dsheirer.module.survey.SurveyReference.Comparison;
import io.github.dsheirer.module.survey.SurveyReference.Status;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex.RankedCandidate;
import io.github.dsheirer.service.radioreference.SiteRecord;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Comparisons of survey entries with radio reference listings, from real listings and survey results around
 * Syracuse, NY
 */
public class SurveyReferenceTest
{
    private static final SiteRecord CNYICC_ONEIDA = site(5, "Project 25 Phase II",
        "APCO-25 Common Air Interface Exclusive", "2A5", new SiteRecord.SiteChannel(151_010_000, 0, "Control"),
        new SiteRecord.SiteChannel(453_587_500, 0, null));
    private static final SiteRecord LTR_SITE = site(9, "LTR Standard", "Analog", null,
        new SiteRecord.SiteChannel(461_775_000, 3, null));
    private static final SiteRecord MPT_SITE = site(11, "MPT-1327 Standard", "Analog", null,
        new SiteRecord.SiteChannel(454_175_000, 0, null));

    private static SiteRecord site(int siteId, String protocol, String voice, String nac,
                                   SiteRecord.SiteChannel... channels)
    {
        return new SiteRecord(100, "System", protocol, voice, siteId, siteId, null, null, 43.0, -76.0, 20.0, nac, 1, 0,
            List.of(channels));
    }

    private static FrequencyCandidate siteCandidate(SiteRecord site, long frequency, String use)
    {
        return new FrequencyCandidate(frequency, site.systemName(), null, site.protocol(), null, use, false, "Site",
            43.0, -76.0, site.systemId(), site.siteId());
    }

    private static FrequencyCandidate conventional(long frequency, String mode, String tone)
    {
        return new FrequencyCandidate(frequency, "Dispatch", null, mode, tone, null, false, "County", 43.0, -76.0,
            null, null);
    }

    private static SurveyEntry entry(long frequency, String protocol, String channelType, String... details)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setFrequency(frequency);
        entry.setProtocol(protocol);
        entry.setChannelType(channelType);
        Map<String,String> map = new LinkedHashMap<>();

        for(int x = 0; x + 1 < details.length; x += 2)
        {
            map.put(details[x], details[x + 1]);
        }

        entry.setDetails(map);
        return entry;
    }

    private static Comparison compare(SurveyEntry entry, FrequencyCandidate... candidates)
    {
        List<RankedCandidate> ranked = java.util.Arrays.stream(candidates)
            .map(candidate -> new RankedCandidate(candidate, 10.0, 0)).toList();
        return SurveyReference.compare(entry, ranked, (system, site) ->
            List.of(CNYICC_ONEIDA, LTR_SITE, MPT_SITE).stream().filter(s -> s.siteId() == site).findFirst()
                .orElse(null));
    }

    @Test
    void matchesAPhase1ControlChannelOfAPhase2System()
    {
        SurveyEntry entry = entry(151_010_000, "P25 Phase 1 LSM", "Control", "WACN", "781824/xBEE00", "System",
            "686/x2AE", "Site", "5/x05", "NAC", "677/x2A5");
        Comparison comparison = compare(entry, siteCandidate(CNYICC_ONEIDA, 151_010_000, "Control"));
        assertEquals(Status.MATCH, comparison.status(), comparison.toString());
        assertTrue(comparison.agreements().contains("NAC: 2A5"));
    }

    @Test
    void partlyMatchesADifferentNacOrChannelType()
    {
        SurveyEntry nac = entry(453_587_500, "P25 Phase 1 LSM", "Traffic", "NAC", "672/x2A0");
        assertEquals(Status.PARTIAL, compare(nac, siteCandidate(CNYICC_ONEIDA, 453_587_500, null)).status());

        SurveyEntry control = entry(453_587_500, "P25 Phase 1 LSM", "Control", "NAC", "677/x2A5");
        Comparison comparison = compare(control, siteCandidate(CNYICC_ONEIDA, 453_587_500, null));
        assertEquals(Status.PARTIAL, comparison.status());
        assertTrue(comparison.differences().contains("Listed as a voice channel"));
    }

    @Test
    void doesNotCheckTheChannelTypeOfASiteWithoutControlChannelMarks()
    {
        SurveyEntry entry = entry(454_175_000, "MPT-1327", "Control", "System", "28689");
        assertEquals(Status.MATCH, compare(entry, siteCandidate(MPT_SITE, 454_175_000, null)).status());
    }

    @Test
    void mismatchesAnotherProtocol()
    {
        SurveyEntry entry = entry(453_662_500, "P25 Phase 1 C4FM", "Voice", "NAC", "1805/x70D");
        Comparison comparison = compare(entry, conventional(453_662_500, "FMN", "173.8 PL"));
        assertEquals(Status.MISMATCH, comparison.status());
        assertEquals(List.of("Listed as FMN"), comparison.differences());
    }

    @Test
    void keepsTheBestOfSeveralListings()
    {
        SurveyEntry entry = entry(453_662_500, "P25 Phase 1 C4FM", "Voice", "NAC", "1805/x70D");
        Comparison comparison = compare(entry, conventional(453_662_500, "FMN", null),
            conventional(453_662_500, "P25", "70D NAC"));
        assertEquals(Status.MATCH, comparison.status());
        assertEquals("P25", comparison.getListedProtocol());
    }

    @Test
    void comparesConventionalTones()
    {
        SurveyEntry fm = entry(453_850_000, SurveyFingerprint.ANALOG_FM, "Voice");
        fm.setSignaling(List.of("CTCSS Tone 82.5 Hz"));
        assertEquals(Status.MATCH, compare(fm, conventional(453_850_000, "FMN", "82.5 PL")).status());
        assertEquals(Status.PARTIAL, compare(fm, conventional(453_850_000, "FMN", "100.0 PL")).status());

        SurveyEntry dcs = entry(153_866_250, SurveyFingerprint.ANALOG_FM, "Voice");
        dcs.setSignaling(List.of("DCS DCS-627"));
        assertEquals(Status.MATCH, compare(dcs, conventional(153_866_250, "FMN", "627 DPL")).status());

        SurveyEntry dmr = entry(154_515_000, "DMR", null, "DCC", "DCC:1");
        assertEquals(Status.MATCH, compare(dmr, conventional(154_515_000, "DMR", "CC 1 TG 1 SL 1")).status());
        assertEquals(Status.PARTIAL, compare(dmr, conventional(154_515_000, "DMR", "CC 2 TG 1 SL 1")).status());

        SurveyEntry nxdn = entry(452_212_500, "NXDN96", null, "RAN", "4");
        assertEquals(Status.MATCH, compare(nxdn, conventional(452_212_500, "NXDN96", "4 RAN")).status());
        assertEquals(Status.PARTIAL, compare(nxdn, conventional(452_212_500, "NXDN48", "4 RAN")).status());
    }

    @Test
    void anUndetectedToneIsNotADifference()
    {
        SurveyEntry fm = entry(461_600_000, SurveyFingerprint.ANALOG_FM, "Voice");
        assertEquals(Status.MATCH, compare(fm, conventional(461_600_000, "FMN", "146.2 PL")).status());
    }

    @Test
    void comparesTheLcnOfAnLtrRepeater()
    {
        assertEquals(Status.MATCH, compare(entry(461_775_000, "LTR", "Repeater", "LCN", "3"),
            siteCandidate(LTR_SITE, 461_775_000, null)).status());
        assertEquals(Status.PARTIAL, compare(entry(461_775_000, "LTR", "Repeater", "LCN", "4"),
            siteCandidate(LTR_SITE, 461_775_000, null)).status());
        //The survey should have decoded the repeater's LTR data
        assertEquals(Status.PARTIAL, compare(entry(461_775_000, SurveyFingerprint.ANALOG_FM, "Voice"),
            siteCandidate(LTR_SITE, 461_775_000, null)).status());
    }

    @Test
    void trunkedChannelListedAsConventionalIsAPartialMatch()
    {
        SurveyEntry entry = entry(453_362_500, "P25 Phase 1 LSM", "Traffic", "NAC", "1805/x70D");
        Comparison comparison = compare(entry, conventional(453_362_500, "P25", "70D NAC"));
        assertEquals(Status.PARTIAL, comparison.status());
        assertTrue(comparison.differences().contains("Listed as a conventional frequency"));
    }

    @Test
    void unidentifiedSignalsAreListedOrNotListed()
    {
        SurveyEntry unknown = entry(150_800_000, SurveyFingerprint.UNKNOWN, null);
        assertEquals(Status.LISTED, compare(unknown, conventional(150_800_000, "FMN", null)).status());
        assertEquals(Status.NOT_LISTED, compare(unknown).status());
        assertEquals(Status.NOT_LISTED, compare(entry(150_800_000, "DMR", null)).status());
    }

    @Test
    void phase2OnAPhase1SystemIsAPartialMatch()
    {
        SurveyEntry entry = entry(460_500_000, "P25 Phase 2", "Traffic");
        assertEquals(Status.PARTIAL, compare(entry, conventional(460_500_000, "Project 25 Phase I", null)).status());
        assertEquals(Status.MATCH, compare(entry, siteCandidate(CNYICC_ONEIDA, 453_587_500, null)).status());
    }

    /**
     * Test: the analyzer's data modes agree with listings of the service: as telemetry, or by the modulation that
     * carries it.  AIS's GMSK is only partly described by an FM listing.
     */
    @Test
    void openSkyMatchesTheDetectedRate()
    {
        SurveyEntry signal = entry(856_062_500, OpenSkyCandidate.NAME, null);
        signal.setStatus(SurveyEntry.Status.IDENTIFIED);
        assertTrue(SurveySummary.isTrunkedProtocol(signal.getProtocol()));
        assertFalse(SurveyVoice.isVoiceCandidate(signal));
        assertEquals(Status.MATCH, compare(signal, conventional(856_062_500, "OpenSky 9600 baud", null)).status());
        assertEquals(Status.MISMATCH, compare(signal, conventional(856_062_500, "OpenSky 4800 baud", null)).status());
        assertEquals(Status.MISMATCH, compare(signal, conventional(856_062_500, "P25", null)).status());
    }

    @Test
    void dataModesMatchTelemetryOrTheirCarriersMode()
    {
        String acars = DataCandidate.Mode.ACARS.getLabel();
        assertEquals(Status.MATCH, compare(entry(131_550_000, acars, null), conventional(131_550_000, "AM", null))
            .status());
        assertEquals(Status.MATCH, compare(entry(131_550_000, acars, null), conventional(131_550_000, "Telm", null))
            .status());
        assertEquals(Status.MISMATCH, compare(entry(131_550_000, acars, null), conventional(131_550_000, "FMN", null))
            .status());

        String ais = DataCandidate.Mode.AIS.getLabel();
        assertEquals(Status.MATCH, compare(entry(161_975_000, ais, null), conventional(161_975_000, "Telm", null))
            .status());
        assertEquals(Status.PARTIAL, compare(entry(161_975_000, ais, null), conventional(161_975_000, "FM", null))
            .status());
        assertEquals(Status.MISMATCH, compare(entry(161_975_000, ais, null), conventional(161_975_000, "P25", null))
            .status());

        String hvd = HvdSmrCandidate.NAME;
        assertEquals(Status.MATCH, compare(entry(851_500_000, hvd, null), conventional(851_500_000, "Telm", null))
            .status());
        assertEquals(Status.PARTIAL, compare(entry(851_500_000, hvd, null), conventional(851_500_000, "P25", null))
            .status());
        assertEquals(Status.MISMATCH, compare(entry(851_500_000, hvd, null), conventional(851_500_000, "FMN", null))
            .status());

        for(String fmData: List.of(DataCandidate.APRS, DataCandidate.Mode.AX25.getLabel(),
            DataCandidate.Mode.DSC.getLabel(), DataCandidate.Mode.SAME.getLabel(), AFSKMode.BELL_202.getLabel()))
        {
            assertEquals(Status.MATCH, compare(entry(162_550_000, fmData, null), conventional(162_550_000, "FM", null))
                .status(), fmData);
            assertEquals(Status.MATCH, compare(entry(162_550_000, fmData, null),
                conventional(162_550_000, "Telm", null)).status(), fmData);
            assertEquals(Status.MISMATCH, compare(entry(162_550_000, fmData, null),
                conventional(162_550_000, "DMR", null)).status(), fmData);
        }
    }
}
