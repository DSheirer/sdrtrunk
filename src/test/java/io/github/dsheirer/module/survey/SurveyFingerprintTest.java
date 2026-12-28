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
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateFactory;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.DataCandidate;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.analyze.OpcodeCount;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class SurveyFingerprintTest
{
    private static AnalysisSnapshot snapshot(double bandwidth, double snr, CandidateResult... candidates)
    {
        return new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0, bandwidth, snr, List.of(candidates), List.of(),
            null, 423_262_500);
    }

    /**
     * Test: a short analysis that can't tell the EDACS addressing keeps the flavor that an earlier one found
     */
    @Test
    void shortAnalysisKeepsTheEdacsFlavor()
    {
        SurveyEntry entry = new SurveyEntry();
        Map<String,String> details = Map.of("Channel Type", "Control", "Site", "19");
        CandidateResult flavor = new CandidateResult("EDACS Standard", CandidateGroup.PROTOCOL, 1.0, 90, 0, null,
            null, details);
        CandidateResult plain = new CandidateResult("EDACS", CandidateGroup.PROTOCOL, 0.95, 30, 0, null, null,
            Map.of("Channel Type", "Control"));
        SurveyFingerprint.apply(entry, snapshot(12000, 20, plain), 1);
        assertEquals("EDACS", entry.getProtocol());
        SurveyFingerprint.apply(entry, snapshot(12000, 20, flavor), 2);
        assertEquals("EDACS Standard", entry.getProtocol());
        SurveyFingerprint.apply(entry, snapshot(12000, 20, plain), 3);
        assertEquals("EDACS Standard", entry.getProtocol());
        assertEquals("19", entry.getDetails().get("Site"));
        assertEquals("Control", entry.getChannelType());
        assertTrue(SurveySummary.isTrunkedProtocol(entry.getProtocol()));
    }

    /**
     * Test: a signal measured above the noise floor is found
     */
    @Test
    void measuredSignalIsFound()
    {
        assertTrue(SurveyFingerprint.hasSignal(snapshot(12_000, 15, new CandidateResult[0])));
    }

    /**
     * Test: a signal that fills the passband, e.g. a TETRA main carrier, has no measurement, but a protocol that
     * decoded it shows that it's there.  A stray valid message of a low scoring protocol doesn't.
     */
    @Test
    void decodedSignalThatFillsThePassbandIsFound()
    {
        CandidateResult tetra = new CandidateResult("TETRA", CandidateGroup.PROTOCOL, 1.0, 568, 0, null, null);
        CandidateResult stray = new CandidateResult("LJ1200", CandidateGroup.PROTOCOL, 0.1, 1, 0, null, null);

        assertTrue(SurveyFingerprint.hasSignal(snapshot(0, Double.NaN, tetra)));
        assertFalse(SurveyFingerprint.hasSignal(snapshot(0, Double.NaN, stray)));
        assertFalse(SurveyFingerprint.hasSignal(snapshot(0, Double.NaN)));
        assertFalse(SurveyFingerprint.hasSignal(null));
    }

    /**
     * Test: a weak signal measures narrower than it is.  Once identified, it's as wide as its protocol's channel:
     * TETRA measured at 900 Hz is 25 kHz wide, and NXDN48 6.25 kHz.
     */
    @Test
    void identifiedSignalHasItsProtocolsChannelWidth()
    {
        SurveyEntry tetra = new SurveyEntry();
        SurveyFingerprint.apply(tetra, snapshot(900, 4,
            new CandidateResult("TETRA", CandidateGroup.PROTOCOL, 1.0, 120, 0, null, null)), 1000);
        assertEquals(SurveyEntry.Status.IDENTIFIED, tetra.getStatus());
        assertEquals(25_000.0, tetra.getBandwidth());

        SurveyEntry nxdn = new SurveyEntry();
        SurveyFingerprint.apply(nxdn, snapshot(2_100, 4,
            new CandidateResult("NXDN48", CandidateGroup.PROTOCOL, 0.95, 40, 0, null, null)), 1000);
        assertEquals(6_250.0, nxdn.getBandwidth());
    }

    /**
     * Test: an identified MPT-1327 signal is 12.5 kHz wide, whether it measured narrower or wider.  A possible one keeps
     * its measured width.
     */
    @Test
    void identifiedMpt1327IsANarrowbandChannelWide()
    {
        for(double measured: new double[]{6_000, 16_000})
        {
            SurveyEntry entry = new SurveyEntry();
            SurveyFingerprint.apply(entry, snapshot(measured, 18,
                new CandidateResult("MPT-1327", CandidateGroup.PROTOCOL, 0.95, 20, 0, null, null)), 1000);
            assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
            assertEquals(12_500.0, entry.getBandwidth());
        }

        SurveyEntry possible = new SurveyEntry();
        SurveyFingerprint.apply(possible, snapshot(6_000, 18,
            new CandidateResult("MPT-1327", CandidateGroup.PROTOCOL, 0.6, 4, 0, null, null)), 1000);
        assertEquals(6_000.0, possible.getBandwidth());
    }

    /**
     * Test: a confirmed pager signal is 12.5 kHz wide, or 25 kHz when it measures wider than 12.5 kHz.  A later narrow
     * measurement, e.g. between pages, doesn't shrink it.
     */
    @Test
    void confirmedPagerHasAPagingChannelsWidth()
    {
        CandidateResult pager = new CandidateResult(CandidateFactory.PAGER, CandidateGroup.SIGNALING, 0.95, 12, 0, null,
            null);

        for(double[] widths: new double[][]{{0, 12_500}, {7_000, 12_500}, {12_500, 12_500}, {14_000, 25_000},
            {25_000, 25_000}})
        {
            SurveyEntry entry = new SurveyEntry();
            SurveyFingerprint.apply(entry, snapshot(widths[0], 18, pager), 1000);
            assertEquals(SurveyFingerprint.PAGER, entry.getProtocol());
            assertEquals(widths[1], entry.getBandwidth(), "Measured " + widths[0]);
            SurveyFingerprint.apply(entry, snapshot(3_000, 5, pager), 2000);
            assertEquals(widths[1], entry.getBandwidth(), "Measured " + widths[0] + ", then narrower");
        }
    }

    /**
     * Test: a possible identification isn't sure of the protocol, so it keeps the measured width
     */
    @Test
    void possibleSignalKeepsItsMeasuredWidth()
    {
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(7_000, 10,
            new CandidateResult("DMR", CandidateGroup.PROTOCOL, 0.6, 3, 0, null, null)), 1000);
        assertEquals(SurveyEntry.Status.POSSIBLE, entry.getStatus());
        assertEquals(7_000.0, entry.getBandwidth());
    }

    /**
     * Test: a later analysis of a quiet moment keeps the earlier identification, and its narrow measurement doesn't
     * replace the protocol's channel width
     */
    @Test
    void keptIdentificationKeepsItsProtocolsChannelWidth()
    {
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(24_000, 20,
            new CandidateResult("TETRA", CandidateGroup.PROTOCOL, 1.0, 500, 0, null, null)), 1000);
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        SurveyFingerprint.apply(entry, snapshot(900, 3,
            new CandidateResult("TETRA", CandidateGroup.PROTOCOL, 0.2, 1, 3, null, null)), 2000);
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals("TETRA", entry.getProtocol());
        assertEquals(25_000.0, entry.getBandwidth());
    }

    /**
     * Test: an unidentified signal that isn't on the air all of the time, e.g. a repeater input, keeps the widest
     * width measured: a later analysis of a quiet moment or a burst's edge doesn't shrink it
     */
    @Test
    void laterNarrowMeasurementDoesNotShrinkTheSignal()
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setBandwidth(30_000);
        SurveyFingerprint.apply(entry, snapshot(22_000, 12, new CandidateResult[0]), 1000);
        assertEquals(22_000.0, entry.getBandwidth(), "The first analysis replaces the detector's width");

        SurveyFingerprint.apply(entry, snapshot(1_200, 3, new CandidateResult[0]), 2000);
        assertEquals(22_000.0, entry.getBandwidth(), "A narrower measurement doesn't shrink it");

        SurveyFingerprint.apply(entry, snapshot(23_500, 14, new CandidateResult[0]), 3000);
        assertEquals(23_500.0, entry.getBandwidth(), "A wider measurement widens it");
    }

    /**
     * Test: a re-evaluation replaces the identification, even a stronger one, and the measured width: an unknown
     * 18 kBd signal that the re-evaluation decodes as TETRA becomes TETRA, 25 kHz wide
     */
    @Test
    void reevaluationReplacesTheIdentification()
    {
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(18_000, 12, new CandidateResult[0]), 1000);
        assertEquals(SurveyFingerprint.UNKNOWN, entry.getProtocol());

        SurveyFingerprint.reapply(entry, snapshot(0, Double.NaN,
            new CandidateResult("TETRA", CandidateGroup.PROTOCOL, 1.0, 400, 0, null, null)), 2000);
        assertEquals("TETRA", entry.getProtocol());
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals(25_000.0, entry.getBandwidth());
        assertEquals(2, entry.getAnalyses());
        assertEquals(2000, entry.getLastAnalyzed());

        //A weaker re-evaluation replaces a stronger identification, as apply() wouldn't
        SurveyFingerprint.reapply(entry, snapshot(6_000, 15,
            new CandidateResult("DMR", CandidateGroup.PROTOCOL, 0.6, 3, 0, null, null)), 3000);
        assertEquals("DMR", entry.getProtocol());
        assertEquals(SurveyEntry.Status.POSSIBLE, entry.getStatus());
        assertEquals(6_000.0, entry.getBandwidth(), "The re-evaluation's measurement replaces the width");
    }

    /**
     * Test: FM protocols are used on 12.5 and 25 kHz channels, so they keep their measured width
     */
    @Test
    void fmProtocolKeepsItsMeasuredWidth()
    {
        assertTrue(Double.isNaN(SurveyFingerprint.getChannelBandwidth("LTR")));
        assertTrue(Double.isNaN(SurveyFingerprint.getChannelBandwidth(SurveyFingerprint.ANALOG_FM)));
        assertEquals(12_500.0, SurveyFingerprint.getChannelBandwidth("P25 Phase 1 C4FM"));
    }

    /**
     * Test: an FM voice signal with a steady CTCSS tone is at least 12.5 kHz wide, the narrower FM voice channel,
     * however narrow it measures: also when a later analysis of a quiet moment keeps its identification.  A wider
     * measurement is kept, and FM voice without a tone keeps its measured width.
     */
    @Test
    void fmVoiceWithCtcssIsAtLeastANarrowbandChannelWide()
    {
        CandidateResult ctcss = new CandidateResult("CTCSS", CandidateGroup.SIGNALING, 0.95, 30, 0, null, null);
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(6_800, 18, ctcss), 1000);
        assertEquals(SurveyFingerprint.ANALOG_FM, entry.getProtocol());
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertTrue(SurveyFingerprint.hasToneSquelch(entry));
        assertEquals(12_500.0, entry.getBandwidth());

        //A quiet moment: no tone, narrow, keeps the identification and its tone
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        SurveyFingerprint.apply(entry, snapshot(2_000, 4, new CandidateResult[0]), 2000);
        assertEquals(SurveyFingerprint.ANALOG_FM, entry.getProtocol());
        assertEquals(12_500.0, entry.getBandwidth());

        //Wider is kept
        SurveyFingerprint.apply(entry, snapshot(16_000, 20, ctcss), 3000);
        assertEquals(16_000.0, entry.getBandwidth());

        //A re-evaluation that finds the tone measures it again, but not narrower than the channel
        SurveyFingerprint.reapply(entry, snapshot(9_000, 18, ctcss), 4000);
        assertEquals(12_500.0, entry.getBandwidth());

        //FM voice without a tone, outside the land mobile bands (no frequency), keeps its measured width
        SurveyEntry noTone = new SurveyEntry();
        SurveyFingerprint.apply(noTone, new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0, 7_000, 18, List.of(),
            List.of(new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, "FM")), null, 0), 1000);
        assertEquals(SurveyFingerprint.ANALOG_FM, noTone.getProtocol());
        assertFalse(SurveyFingerprint.hasToneSquelch(noTone));
        assertEquals(7_000.0, noTone.getBandwidth());

        //A tone on a signal a protocol decoder identified isn't FM voice
        SurveyEntry dmr = new SurveyEntry();
        dmr.setProtocol("DMR");
        dmr.setSignaling(List.of("CTCSS Tone: 100.0 Hz"));
        assertFalse(SurveyFingerprint.hasToneSquelch(dmr));
    }

    /**
     * Test: in the land mobile bands, FM voice is at least 12.5 kHz wide without a tone.  Outside them, e.g. 27 MHz CB,
     * FM voice without a tone keeps its measured width, and with one, gets the floor.  The floor is only for FM voice.
     */
    @Test
    void fmVoiceInTheLandMobileBandsIsAtLeastANarrowbandChannelWide()
    {
        for(long frequency: List.of(30_000_000L, 46_500_000L, 138_000_000L, 155_000_000L, 174_000_000L,
            453_662_500L, 511_000_000L, 770_000_000L, 851_012_500L, 866_000_000L, 935_000_000L))
        {
            assertTrue(SurveyFingerprint.isLandMobileBand(frequency), Long.toString(frequency));
            assertEquals(12_500.0, fmVoice(frequency, 6_000).getBandwidth(), Long.toString(frequency));
        }

        //Below VHF, VHF outside its land mobile bands (6 m amateur, broadcast FM, airband, 220 MHz), 600 MHz, and
        //above 960 MHz
        for(long frequency: List.of(27_185_000L, 29_600_000L, 52_525_000L, 98_100_000L, 121_500_000L,
            223_500_000L, 600_000_000L, 1_296_000_000L))
        {
            assertFalse(SurveyFingerprint.isLandMobileBand(frequency), Long.toString(frequency));
            assertEquals(6_000.0, fmVoice(frequency, 6_000).getBandwidth(), Long.toString(frequency));
        }

        //A wider measurement is kept
        assertEquals(20_000.0, fmVoice(155_000_000L, 20_000).getBandwidth());

        //Digital voice on a 6.25 kHz channel in a land mobile band isn't FM voice
        SurveyEntry nxdn = new SurveyEntry();
        SurveyFingerprint.apply(nxdn, new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0, 4_000, 18,
            List.of(new CandidateResult("dPMR", CandidateGroup.PROTOCOL, 0.95, 40, 0, null, null)), List.of(), null,
            453_662_500L), 1000);
        assertEquals(6_250.0, nxdn.getBandwidth());

        //An unidentified signal keeps its measured width
        SurveyEntry unknown = new SurveyEntry();
        SurveyFingerprint.apply(unknown, new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0, 4_000, 18,
            List.of(), List.of(), null, 453_662_500L), 1000);
        assertEquals(SurveyFingerprint.UNKNOWN, unknown.getProtocol());
        assertEquals(4_000.0, unknown.getBandwidth());
    }

    /**
     * FM voice without a tone, analyzed at the frequency
     */
    private static SurveyEntry fmVoice(long frequency, double bandwidth)
    {
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0, bandwidth, 18,
            List.of(), List.of(new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, "FM")), null, frequency),
            1000);
        assertEquals(SurveyFingerprint.ANALOG_FM, entry.getProtocol());
        assertFalse(SurveyFingerprint.hasToneSquelch(entry));
        return entry;
    }

    /**
     * Test: a DCS code confirms FM voice as a CTCSS tone does, so the signal is at least 12.5 kHz wide.  Another
     * signaling name that starts with DCS isn't a DCS code.
     */
    @Test
    void fmVoiceWithDcsIsAtLeastANarrowbandChannelWide()
    {
        CandidateResult dcs = new CandidateResult("DCS", CandidateGroup.SIGNALING, 0.9, 12, 0, null, null);
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(5_500, 16, dcs), 1000);
        assertEquals(SurveyFingerprint.ANALOG_FM, entry.getProtocol());
        assertTrue(SurveyFingerprint.hasToneSquelch(entry));
        assertEquals(12_500.0, entry.getBandwidth());

        SurveyEntry other = new SurveyEntry();
        other.setProtocol(SurveyFingerprint.ANALOG_FM);
        other.setSignaling(List.of("DCSX 023"));
        assertFalse(SurveyFingerprint.hasToneSquelch(other));
        other.setSignaling(List.of("DCS Code: 023N"));
        assertTrue(SurveyFingerprint.hasToneSquelch(other));
    }

    @Test
    void dgpsStationLocationAppearsInSurveyDetails()
    {
        String location = "43.872469, -78.713043";
        CandidateResult result = new CandidateResult("DGPS", CandidateGroup.PROTOCOL, 0.99, 4, 0, null, null,
            Map.of("Source Location", location, "Reference Station", "13"));
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(12_000, 16, result), 1000);
        assertEquals("DGPS", entry.getProtocol());
        assertEquals("Data", entry.getChannelType());
        assertEquals(location, entry.getDetails().get("Source Location"));

        CandidateResult partial = new CandidateResult("DGPS", CandidateGroup.PROTOCOL, 0.95, 1, 0, null, null,
            Map.of("Reference Station", "13"));
        SurveyFingerprint.apply(entry, snapshot(12_000, 16, partial), 2000);
        assertEquals(location, entry.getDetails().get("Source Location"));

        CandidateResult other = new CandidateResult("DGPS", CandidateGroup.PROTOCOL, 0.95, 1, 0, null, null,
            Map.of("Reference Station", "14"));
        SurveyFingerprint.apply(entry, snapshot(12_000, 16, other), 3000);
        assertFalse(entry.getDetails().containsKey("Source Location"));
    }

    /**
     * Test: the analyzer's data services on fixed 25 kHz channels get that width, and data carried in FM audio keeps
     * its measured width, as FM does
     */
    @Test
    void dataModesHaveTheirServicesChannelWidth()
    {
        for(DataCandidate.Mode mode: List.of(DataCandidate.Mode.AIS, DataCandidate.Mode.ACARS,
            DataCandidate.Mode.DSC, DataCandidate.Mode.SAME))
        {
            assertEquals(25_000.0, SurveyFingerprint.getChannelBandwidth(mode.getLabel()), mode.getLabel());
        }

        assertTrue(Double.isNaN(SurveyFingerprint.getChannelBandwidth(DataCandidate.Mode.AX25.getLabel())));
        assertTrue(Double.isNaN(SurveyFingerprint.getChannelBandwidth(DataCandidate.APRS)));

        for(AFSKMode mode: AFSKMode.values())
        {
            assertTrue(Double.isNaN(SurveyFingerprint.getChannelBandwidth(mode.getLabel())), mode.getLabel());
            assertTrue(SurveyFingerprint.isFmData(mode.getLabel()), mode.getLabel());
        }

        assertTrue(SurveyFingerprint.isFmData(DataCandidate.APRS));
        assertFalse(SurveyFingerprint.isFmData(DataCandidate.Mode.AIS.getLabel()));
        assertFalse(SurveyFingerprint.isFmData(DataCandidate.Mode.ACARS.getLabel()));
        assertFalse(SurveyFingerprint.isFmData(null));

        //An identified AIS signal measured narrower than its channel
        SurveyEntry ais = new SurveyEntry();
        SurveyFingerprint.apply(ais, snapshot(14_000, 20,
            new CandidateResult(DataCandidate.Mode.AIS.getLabel(), CandidateGroup.PROTOCOL, 1.0, 12, 0, null, null)),
            1000);
        assertEquals(SurveyEntry.Status.IDENTIFIED, ais.getStatus());
        assertEquals(25_000.0, ais.getBandwidth());
    }

    /**
     * Test: with the inventory on, each analysis adds its opcode counts to the signal's; off, nothing is kept; a
     * re-evaluation replaces them
     */
    @Test
    void opcodeInventoryAddsUpAnalyses()
    {
        OpcodeCount tsbk = new OpcodeCount("TSBK OSP", "MOTOROLA", 0x90, 0x05, OpcodeCount.UNKNOWN, 4);
        CandidateResult p25 = new CandidateResult("P25 Phase 1 C4FM", CandidateGroup.PROTOCOL, 1.0, 200, 0, null,
            null, Map.of("Channel Type", "Control"), List.of(tsbk));

        SurveyEntry off = new SurveyEntry();
        SurveyFingerprint.apply(off, snapshot(12000, 20, p25), 1);
        assertTrue(off.getOpcodes().isEmpty());
        assertFalse(off.isOpcodeInventory());

        //An inventory that saw no opcodes is still marked as taken
        SurveyEntry none = new SurveyEntry();
        SurveyFingerprint.apply(none, snapshot(12000, 20, new CandidateResult("DMR", CandidateGroup.PROTOCOL, 1.0, 200,
            0, null, null, Map.of())), 1, true);
        assertTrue(none.isOpcodeInventory());
        assertTrue(none.getOpcodes().isEmpty());

        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(12000, 20, p25), 1, true);
        SurveyFingerprint.apply(entry, snapshot(12000, 20, p25), 2, true);
        assertEquals(1, entry.getOpcodes().size());
        assertEquals(8, entry.getOpcodes().get(0).count());

        SurveyFingerprint.reapply(entry, snapshot(12000, 20, p25), 3, true);
        assertEquals(4, entry.getOpcodes().get(0).count());

        //Without an identified protocol: nothing added
        SurveyFingerprint.apply(entry, snapshot(12000, 20), 4, true);
        assertEquals(4, entry.getOpcodes().get(0).count());
    }
}
