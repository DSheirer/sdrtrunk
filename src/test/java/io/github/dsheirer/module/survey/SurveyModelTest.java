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

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.analyze.OpcodeCount;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Survey model, results file, window plan and fingerprint tests
 */
public class SurveyModelTest
{
    @TempDir
    Path mFolder;

    private static BandActivityDetector.DetectedSignal signal(long frequency, double duty)
    {
        return new BandActivityDetector.DetectedSignal(frequency, 11000, 30, 20, duty);
    }

    @Test
    void indexesFollowCorrectionsMergesAndReload() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder, new SurveyConfiguration());
        int first = model.track(signal(450_000_000, 1), 1).id();
        int second = model.track(signal(451_000_000, 1), 2).id();
        model.updateEntry(first, entry -> {
            entry.setFrequency(451_000_000);
            entry.setBandwidth(200_000);
            entry.setStatus(SurveyEntry.Status.ANALYZING);
        });
        assertNull(model.findEntry(450_000_000));
        assertEquals(first, model.findEntry(451_090_000));
        assertEquals(first, model.findEntry(451_000_000));
        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        assertEquals(2, model.getEntries(451_000_000, 451_000_000).size());
        model.updateEntry(first, entry -> entry.setStatus(SurveyEntry.Status.DETECTED));
        model.updateEntry(second, entry -> {
            entry.setFrequency(451_020_000);
            entry.setBandwidth(25000);
        });
        model.consolidate(451_000_000, 451_000_000);
        assertNull(model.getEntry(second));
        assertTrue(model.getEntries(451_020_000, 451_020_000).isEmpty());
        model.save();
        SurveyModel reopened = SurveyModel.open(mFolder);
        assertEquals(first, reopened.findEntry(451_000_000));
        assertEquals(451_000_000, reopened.getEntry(first).getFrequency());
    }

    @Test
    void changedRowsRecheckOlderNeighborsAfterGlobalConsolidation() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder, new SurveyConfiguration());
        int earlier = model.track(signal(450_000_000, 1), 1).id();
        int moved = model.track(signal(451_000_000, 1), 2).id();

        for(int index = 0; index < 10; index++)
        {
            model.track(signal(452_000_000 + index * 100_000L, 1), 3);
        }

        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        model.updateEntry(moved, entry -> {
            entry.setFrequency(450_000_000);
            entry.setStatus(SurveyEntry.Status.ANALYZING);
        });
        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        assertEquals(2, model.getEntries(450_000_000, 450_000_000).size());
        model.updateEntry(moved, entry -> entry.setStatus(SurveyEntry.Status.DETECTED));
        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        assertNull(model.getEntry(moved));
        assertEquals(earlier, model.findEntry(450_000_000));
        assertNull(model.findEntry(451_000_000));
    }

    @Test
    void indexedMergesMatchOriginalPairOrder() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder, new SurveyConfiguration());
        Random random = new Random(3098);

        for(int index = 0; index < 400; index++)
        {
            int id = model.track(signal(100_000_000 + index * 50000L, 1), 1).id();
            model.updateEntry(id, entry -> {
                entry.setFrequency(450_000_000 + random.nextInt(500) * 5000L);
                entry.setBandwidth(5000 + random.nextInt(30000));
            });
        }

        //These unclassified entries tie on quality, so the original first row wins each merge.
        List<SurveyEntry> expected = new ArrayList<>(model.getEntries(Long.MIN_VALUE, Long.MAX_VALUE));
        int index = 0;

        while(index < expected.size())
        {
            SurveyEntry a = expected.get(index++);
            for(SurveyEntry b: expected)
            {
                if(SurveyModel.isSameSignal(a, b))
                {
                    SurveyModel.merge(a, b);
                    expected.remove(b);
                    index = 0;
                    break;
                }
            }
        }

        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        List<SurveyEntry> actual = model.getEntries(Long.MIN_VALUE, Long.MAX_VALUE);
        assertEquals(expected.stream().map(SurveyEntry::getId).toList(), actual.stream().map(SurveyEntry::getId).toList());
        assertEquals(expected.stream().map(SurveyEntry::getBandwidth).toList(),
            actual.stream().map(SurveyEntry::getBandwidth).toList());
    }

    @Test
    void mergesDetectionsAndTracksDutyCycle() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder.resolve("survey"), new SurveyConfiguration());

        List<Integer> first = model.addDetections(List.of(signal(851_012_500, 1.0), signal(852_000_000, 0.5)),
            850_000_000, 855_000_000, 30_000, 1000);
        //Second dwell: the first signal again, 1.2 kHz off, the second signal not seen
        List<Integer> second = model.addDetections(List.of(signal(851_013_700, 1.0)), 850_000_000, 855_000_000,
            30_000, 2000);

        assertEquals(2, first.size());
        assertEquals(first.get(0), second.get(0));

        SurveyEntry continuous = model.getEntry(first.get(0));
        assertEquals(2, continuous.getObservations());
        assertEquals(1.0, continuous.getDutyCycle(), 1E-9);
        assertEquals(1000, continuous.getFirstSeen());
        assertEquals(2000, continuous.getLastSeen());

        //Active 15 s of the 60 s listened to
        SurveyEntry intermittent = model.getEntry(first.get(1));
        assertEquals(0.25, intermittent.getDutyCycle(), 1E-9);

        //Adjacent 12.5 kHz channel is a different signal
        List<Integer> third = model.addDetections(List.of(signal(851_025_000, 1.0)), 850_000_000, 855_000_000,
            30_000, 3000);
        assertFalse(first.contains(third.get(0)));
    }

    @Test
    void resultsFileRoundTrip() throws Exception
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setName("Test");
        configuration.setRanges(List.of(new SurveyConfiguration.FrequencyRange(851_000_000, 869_000_000)));
        SurveyModel model = SurveyModel.create(mFolder.resolve("survey"), configuration);
        int id = model.addDetections(List.of(signal(851_012_500, 1.0)), 851_000_000, 869_000_000, 30_000, 1000)
            .get(0);
        model.updateEntry(id, entry -> {
            entry.setStatus(SurveyEntry.Status.IDENTIFIED);
            entry.setProtocol("P25 Phase 1 C4FM");
            entry.setChannelType("Control");
            entry.setVendors("MOTOROLA");
            entry.setDetails(new LinkedHashMap<>(Map.of("NAC", "293")));
            entry.getRecordings().add(new SurveyRecording(SurveyRecording.Type.BASEBAND, "baseband/a.wav", 5, 30000,
                1234));
        });
        model.setState(SurveyResults.State.RUNNING, "Running");
        model.save();

        SurveyModel reloaded = SurveyModel.open(model.getFolder());
        assertTrue(reloaded.isReadOnly());
        SurveyResults results = reloaded.getResults();
        //A survey that was running when saved reloads as stopped
        assertEquals(SurveyResults.State.STOPPED, results.getState());
        assertEquals("Test", results.getConfiguration().getName());
        assertEquals(851_000_000, results.getConfiguration().getRanges().get(0).minimum());

        SurveyEntry entry = results.getEntries().get(0);
        assertEquals(851_012_500, entry.getFrequency());
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals("Control", entry.getChannelType());
        assertEquals("MOTOROLA", entry.getVendors());
        assertEquals("293", entry.getDetails().get("NAC"));
        assertEquals("baseband/a.wav", entry.getRecordings().get(0).path());
        assertEquals(1.0, entry.getDutyCycle(), 1E-9);
    }

    @Test
    void plansOverlappingWindows()
    {
        List<SurveyEngine.Window> one = SurveyEngine.plan(
            List.of(new SurveyConfiguration.FrequencyRange(851_000_000, 855_000_000)), 9_000_000, 24_000_000,
            1_766_000_000);
        assertEquals(1, one.size());
        assertEquals(853_000_000, one.get(0).center());

        List<SurveyEngine.Window> many = SurveyEngine.plan(
            List.of(new SurveyConfiguration.FrequencyRange(851_000_000, 869_000_000)), 9_000_000, 24_000_000,
            1_766_000_000);
        assertEquals(3, many.size());
        assertEquals(851_000_000, many.get(0).low());
        assertEquals(869_000_000, many.get(2).high());

        for(int x = 1; x < many.size(); x++)
        {
            assertTrue(many.get(x).low() < many.get(x - 1).high(), "windows overlap");
        }

        //Outside the tuner's range
        assertEquals(0, SurveyEngine.plan(List.of(new SurveyConfiguration.FrequencyRange(5_000_000, 10_000_000)),
            9_000_000, 24_000_000, 1_766_000_000).size());
    }

    private static AnalysisSnapshot snapshot(List<CandidateResult> candidates, List<HeuristicResult> heuristics)
    {
        return new AnalysisSnapshot(AnalysisState.COMPLETE, 10000, 0, 9000, 25, candidates, heuristics, null,
            851_012_500);
    }

    @Test
    void fingerprintsIdentifiedProtocol()
    {
        Map<String,String> details = new LinkedHashMap<>();
        details.put("WACN", "BEE00");
        details.put("Site", "1-3");
        details.put("Channel Type", "Control");
        details.put("Vendor", "MOTOROLA, HARRIS");

        SurveyEntry entry = new SurveyEntry();
        entry.setFrequency(851_013_000);
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        SurveyFingerprint.apply(entry, snapshot(List.of(new CandidateResult("P25 Phase 1 C4FM",
            CandidateGroup.PROTOCOL, 0.99, 40, 0, "WACN BEE00", null, details)), List.of()), 5);

        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals(851_012_500, entry.getFrequency());
        assertEquals("Control", entry.getChannelType());
        assertEquals("MOTOROLA, HARRIS", entry.getVendors());
        assertEquals(List.of("WACN", "Site"), List.copyOf(entry.getDetails().keySet()));

        //A later quiet analysis doesn't replace the identification
        entry.setStatus(SurveyEntry.Status.ANALYZING);
        SurveyFingerprint.apply(entry, snapshot(List.of(), List.of()), 10);
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals("P25 Phase 1 C4FM", entry.getProtocol());
        assertEquals(2, entry.getAnalyses());
    }

    @Test
    void callsTrunkedVoiceAndDataChannelsTraffic()
    {
        //P25 voice channel of a trunked system: it carries the system and site
        Map<String,String> p25 = new LinkedHashMap<>();
        p25.put("System", "2370/x942");
        p25.put("Site", "52/x34");
        p25.put("NAC", "2375/x947");
        p25.put("Channel Type", "Voice");
        SurveyEntry voice = new SurveyEntry();
        SurveyFingerprint.apply(voice, snapshot(List.of(new CandidateResult("P25 Phase 1 C4FM",
            CandidateGroup.PROTOCOL, 0.99, 40, 0, null, null, p25)), List.of()), 5);
        assertEquals("Traffic", voice.getChannelType());

        //P25 data on a trunked channel
        Map<String,String> data = new LinkedHashMap<>(p25);
        data.put("Channel Type", "Data");
        SurveyEntry dataEntry = new SurveyEntry();
        SurveyFingerprint.apply(dataEntry, snapshot(List.of(new CandidateResult("P25 Phase 1 C4FM",
            CandidateGroup.PROTOCOL, 0.99, 40, 0, null, null, data)), List.of()), 5);
        assertEquals("Traffic", dataEntry.getChannelType());

        //A control channel stays a control channel
        Map<String,String> control = new LinkedHashMap<>(p25);
        control.put("Channel Type", "Control");
        SurveyEntry controlEntry = new SurveyEntry();
        SurveyFingerprint.apply(controlEntry, snapshot(List.of(new CandidateResult("P25 Phase 1 C4FM",
            CandidateGroup.PROTOCOL, 0.99, 40, 0, null, null, control)), List.of()), 5);
        assertEquals("Control", controlEntry.getChannelType());

        //A conventional repeater, e.g. DMR with only its color code, stays a voice channel
        Map<String,String> dmr = new LinkedHashMap<>();
        dmr.put("DCC", "DCC:1");
        dmr.put("Channel Type", "Voice");
        SurveyEntry repeater = new SurveyEntry();
        SurveyFingerprint.apply(repeater, snapshot(List.of(new CandidateResult("DMR", CandidateGroup.PROTOCOL, 0.99,
            40, 0, null, null, dmr)), List.of()), 5);
        assertEquals("Voice", repeater.getChannelType());
        assertEquals("DCC:1", repeater.getDetailsText());
        assertEquals("DCC:1", SurveySummary.getLabel("DCC", "DCC:1"));

        //A conventional P25 repeater: only its NAC
        Map<String,String> conventional = new LinkedHashMap<>();
        conventional.put("NAC", "293/x125");
        conventional.put("Channel Type", "Voice");
        SurveyEntry p25Repeater = new SurveyEntry();
        SurveyFingerprint.apply(p25Repeater, snapshot(List.of(new CandidateResult("P25 Phase 1 C4FM",
            CandidateGroup.PROTOCOL, 0.99, 40, 0, null, null, conventional)), List.of()), 5);
        assertEquals("Voice", p25Repeater.getChannelType());
    }

    @Test
    void reportsConfirmedPagersAsPager()
    {
        Map<String,String> details = new LinkedHashMap<>();
        details.put("Format", "POCSAG");
        details.put("Bit Rate", "1200");
        CandidateResult pager = new CandidateResult(io.github.dsheirer.module.analyze.CandidateFactory.PAGER,
            CandidateGroup.SIGNALING, 0.95, 12, 0, "Format POCSAG", null, details);

        //Confirmed paging on FM audio: the pager is the protocol, not analog voice
        SurveyEntry entry = new SurveyEntry();
        SurveyFingerprint.apply(entry, snapshot(List.of(pager, new CandidateResult("CTCSS", CandidateGroup.SIGNALING,
            0.95, 10, 0, "127.3", null)), List.of(new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, null))), 5);
        assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
        assertEquals("POCSAG/FLEX", entry.getProtocol());
        assertEquals("Paging", entry.getChannelType());
        assertEquals(SurveyFingerprint.PAGING, entry.getChannelType());
        assertEquals("Format POCSAG \u00B7 Bit Rate 1200 \u00B7 CTCSS 127.3", entry.getDetailsText());
        assertFalse(SurveyVoice.isVoiceCandidate(entry));
        assertTrue(SurveyPlaylist.isPlaylistCandidate(entry));
        assertTrue(SurveyPlaylist.createChannel(entry, "Survey").getAuxDecodeConfiguration().getAuxDecoders()
            .contains(io.github.dsheirer.module.decode.DecoderType.PAGER));

        //Not confirmed: analog voice with the pager as signaling
        SurveyEntry weak = new SurveyEntry();
        SurveyFingerprint.apply(weak, snapshot(List.of(new CandidateResult(
            io.github.dsheirer.module.analyze.CandidateFactory.PAGER, CandidateGroup.SIGNALING, 0.5, 2, 3, null, null)),
            List.of(new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, null))), 5);
        assertEquals(SurveyFingerprint.ANALOG_FM, weak.getProtocol());

        //A protocol decoder's identification wins
        SurveyEntry dmr = new SurveyEntry();
        SurveyFingerprint.apply(dmr, snapshot(List.of(pager, new CandidateResult("DMR", CandidateGroup.PROTOCOL, 0.99,
            40, 0, null, null)), List.of()), 5);
        assertEquals("DMR", dmr.getProtocol());
    }

    @Test
    void fingerprintsAnalogAndUnknownSignals()
    {
        SurveyEntry analog = new SurveyEntry();
        SurveyFingerprint.apply(analog, snapshot(List.of(new CandidateResult("CTCSS", CandidateGroup.SIGNALING,
            0.95, 10, 0, "127.3", null)), List.of(new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, null))),
            5);
        assertEquals(SurveyFingerprint.ANALOG_FM, analog.getProtocol());
        assertEquals("Voice", analog.getChannelType());
        assertEquals(List.of("CTCSS 127.3"), analog.getSignaling());

        SurveyEntry unknown = new SurveyEntry();
        SurveyFingerprint.apply(unknown, snapshot(List.of(), List.of(
            new HeuristicResult(HeuristicResult.Heuristic.FSK, 0.9, "4 level"),
            new HeuristicResult(HeuristicResult.Heuristic.FINGERPRINT, Double.NaN, "Resembles ProVoice"))), 5);
        assertEquals(SurveyEntry.Status.UNIDENTIFIED, unknown.getStatus());
        assertEquals(SurveyFingerprint.UNKNOWN, unknown.getProtocol());
        assertNull(unknown.getChannelType());
        assertEquals(List.of("FSK: 90% 4 level", "Fingerprint: Resembles ProVoice"), unknown.getHeuristics());
        assertEquals("Signal: FSK 4 level \u00B7 Fingerprint Resembles ProVoice", unknown.getDetailsText());
        assertTrue(SurveyEngine.needsAnalysis(unknown));
    }

    @Test
    void capturesAndKeepsBasebandAsConfigured()
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setBasebandSeconds(30);
        assertTrue(configuration.isKeepUnknownBaseband());
        assertFalse(configuration.isKeepIdentifiedBaseband());

        //A signal not analyzed yet is captured, to be analyzed
        SurveyEntry detected = new SurveyEntry();
        detected.setStatus(SurveyEntry.Status.DETECTED);
        assertTrue(SurveyEngine.wantsCapture(detected, configuration));

        //An unknown signal analyzed as often as the survey allows is captured until 30 s are kept
        SurveyEntry unknown = new SurveyEntry();
        unknown.setAnalyses(3);
        unknown.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        unknown.setProtocol(SurveyFingerprint.UNKNOWN);
        assertFalse(SurveyEngine.needsAnalysis(unknown));
        assertTrue(SurveyEngine.isKept(unknown, configuration));
        unknown.getRecordings().add(new SurveyRecording(SurveyRecording.Type.BASEBAND, "a.wav", 0, 20000, 1));
        assertTrue(SurveyEngine.wantsCapture(unknown, configuration));
        unknown.getRecordings().add(new SurveyRecording(SurveyRecording.Type.BASEBAND, "b.wav", 0, 10000, 1));
        assertEquals(30000, SurveyEngine.getBasebandMillis(unknown));
        assertFalse(SurveyEngine.wantsCapture(unknown, configuration));

        //A wideband signal isn't kept: a 50 kHz channel doesn't capture it usefully
        SurveyEntry wideband = new SurveyEntry();
        wideband.setAnalyses(3);
        wideband.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        wideband.setProtocol(SurveyFingerprint.WIDEBAND);
        assertFalse(SurveyEngine.isKept(wideband, configuration));

        //An identified signal is kept only when the configuration says so
        SurveyEntry identified = new SurveyEntry();
        identified.setAnalyses(1);
        identified.setStatus(SurveyEntry.Status.IDENTIFIED);
        identified.setProtocol("DMR");
        assertFalse(SurveyEngine.isKept(identified, configuration));
        assertFalse(SurveyEngine.wantsCapture(identified, configuration));
        configuration.setKeepIdentifiedBaseband(true);
        assertTrue(SurveyEngine.wantsCapture(identified, configuration));

        //A possible identification counts as unknown
        SurveyEntry possible = new SurveyEntry();
        possible.setAnalyses(3);
        possible.setStatus(SurveyEntry.Status.POSSIBLE);
        assertTrue(SurveyEngine.isKept(possible, configuration));
        configuration.setKeepUnknownBaseband(false);
        assertFalse(SurveyEngine.isKept(possible, configuration));
        assertFalse(SurveyEngine.wantsCapture(possible, configuration));

        //Earlier configurations' baseband recording choice keeps the unknown signals' baseband
        SurveyConfiguration legacy = SurveyConfiguration.fromJson("{\"basebandRecording\":false}");
        assertFalse(legacy.isKeepUnknownBaseband());
        assertFalse(legacy.toJson().contains("basebandRecording"));
    }

    @Test
    void diskBudgetCountsTheFolder() throws Exception
    {
        Path folder = mFolder.resolve("budget");
        java.nio.file.Files.createDirectories(folder.resolve("baseband"));
        java.nio.file.Files.write(folder.resolve("baseband/a.wav"), new byte[600_000]);

        SurveyDiskBudget budget = new SurveyDiskBudget(folder, 1);
        assertEquals(600_000, budget.measure());
        assertEquals(1, budget.getRoomFor(400_000));
        assertEquals(0, budget.getRoomFor(500_000));
        assertFalse(budget.isFull(400_000));
        assertTrue(budget.isFull(500_000));
        assertEquals(Integer.MAX_VALUE, new SurveyDiskBudget(folder, 0).getRoomFor(1_000_000));
    }

    @Test
    void choosesVoiceChannels()
    {
        SurveyEntry control = new SurveyEntry();
        control.setStatus(SurveyEntry.Status.IDENTIFIED);
        control.setProtocol("P25 Phase 1 C4FM");
        control.setChannelType("Control");
        //Control channels don't follow traffic channels during a survey, so they record nothing
        assertFalse(SurveyVoice.isVoiceCandidate(control));
        assertTrue(SurveyPlaylist.isPlaylistCandidate(control));

        //The survey decodes the traffic channels it finds itself
        SurveyEntry traffic = new SurveyEntry();
        traffic.setStatus(SurveyEntry.Status.IDENTIFIED);
        traffic.setProtocol("P25 Phase 2");
        traffic.setChannelType("Traffic");
        assertTrue(SurveyVoice.isVoiceCandidate(traffic));
        assertFalse(SurveyPlaylist.isPlaylistCandidate(traffic));

        SurveyEntry analog = new SurveyEntry();
        analog.setStatus(SurveyEntry.Status.IDENTIFIED);
        analog.setProtocol(SurveyFingerprint.ANALOG_FM);
        analog.setBandwidth(16000);
        assertTrue(SurveyVoice.isVoiceCandidate(analog));
        assertEquals(io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth.BW_25_0,
            ((io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM)SurveyVoice.getDecodeConfiguration(analog))
                .getBandwidth());

        SurveyEntry possible = new SurveyEntry();
        possible.setStatus(SurveyEntry.Status.POSSIBLE);
        possible.setProtocol("DMR");
        assertFalse(SurveyVoice.isVoiceCandidate(possible));

        SurveyEntry unknown = new SurveyEntry();
        unknown.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        unknown.setProtocol(SurveyFingerprint.UNKNOWN);
        assertFalse(SurveyVoice.isVoiceCandidate(unknown));
    }

    @Test
    void findsEntryByFrequency() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder.resolve("find"), new SurveyConfiguration());
        int id = model.addDetections(List.of(signal(852_662_500, 1.0)), 850_000_000, 855_000_000, 30_000, 1)
            .get(0);
        assertEquals(id, model.findEntry(852_662_500));
        assertEquals(id, model.findEntry(852_664_000));
        assertNull(model.findEntry(852_700_000));
        assertEquals(1, model.getEntries(852_000_000, 853_000_000).size());
        assertEquals(0, model.getEntries(853_000_000, 854_000_000).size());
    }

    @Test
    void createsPlaylistChannels()
    {
        SurveyResults results = new SurveyResults();
        results.getConfiguration().setName("Harrisburg");

        SurveyEntry control = new SurveyEntry();
        control.setStatus(SurveyEntry.Status.IDENTIFIED);
        control.setProtocol("P25 Phase 1 C4FM");
        control.setChannelType("Control");
        control.setFrequency(851_075_000);
        control.setDetails(new LinkedHashMap<>(Map.of("Site", "54/x36")));

        SurveyEntry traffic = new SurveyEntry();
        traffic.setStatus(SurveyEntry.Status.IDENTIFIED);
        traffic.setProtocol("P25 Phase 2");
        traffic.setChannelType("Traffic");

        List<io.github.dsheirer.controller.channel.Channel> channels =
            SurveyPlaylist.createChannels(results, List.of(control, traffic));
        assertEquals(1, channels.size());
        io.github.dsheirer.controller.channel.Channel channel = channels.get(0);
        assertEquals("Survey Harrisburg", channel.getSystem());
        assertEquals("54/x36", channel.getSite());
        assertEquals("P25 Phase 1 C4FM 851.07500 Control", channel.getName());
        assertEquals(851_075_000, ((io.github.dsheirer.source.config.SourceConfigTuner)channel
            .getSourceConfiguration()).getFrequency());
        assertEquals(io.github.dsheirer.module.decode.DecoderType.P25_PHASE1,
            channel.getDecodeConfiguration().getDecoderType());
    }

    @Test
    void findsPhase2ScrambleParameters()
    {
        SurveyEntry control = new SurveyEntry();
        control.setDetails(new LinkedHashMap<>(Map.of("WACN", "781824/xBEE00", "System", "488/x1E8", "NAC",
            "481/x1E1")));
        SurveyEntry noWacn = new SurveyEntry();
        noWacn.setDetails(new LinkedHashMap<>(Map.of("System", "488/x1E8", "NAC", "481/x1E1")));
        SurveyEntry traffic = new SurveyEntry();
        traffic.setDetails(new LinkedHashMap<>(Map.of("NAC", "481/x1E1")));

        io.github.dsheirer.module.decode.p25.phase2.enumeration.ScrambleParameters parameters =
            SurveyVoice.getScrambleParameters(traffic, List.of(noWacn, control, traffic));
        assertEquals(0xBEE00, parameters.getWACN());
        assertEquals(0x1E8, parameters.getSystem());
        assertEquals(0x1E1, parameters.getNAC());

        //No control channel with the NAC yet
        assertNull(SurveyVoice.getScrambleParameters(traffic, List.of(noWacn, traffic)));
    }

    @Test
    void findsTunerRecordings() throws Exception
    {
        Path root = mFolder.resolve("recordings");
        Path sub = root.resolve("sub");
        java.nio.file.Files.createDirectories(sub);
        Path top = java.nio.file.Files.createFile(root.resolve("AIRSPY_855000000_baseband_20260323_144556.wav"));
        Path nested = java.nio.file.Files.createFile(sub.resolve("RTL_460000000_baseband_20260101_120000.wav"));
        //A channel recording
        Path channel = java.nio.file.Files.createFile(root.resolve(
            "20260101_120000_851075000_System_Site_Control_47_baseband.wav"));
        //Not a recording
        java.nio.file.Files.createFile(root.resolve("20260101_120000_TO_1.wav"));
        //A survey's own recordings, next to a surveyed recording
        Path surveyFolder = SurveyRecordings.getSurveyFolder(top);
        java.nio.file.Files.createDirectories(surveyFolder.resolve("baseband"));
        java.nio.file.Files.createFile(surveyFolder.resolve("baseband").resolve("X_851000000_baseband_20260101_120000.wav"));

        assertEquals(root.resolve("AIRSPY_855000000_baseband_20260323_144556_survey"), surveyFolder);
        assertEquals(855_000_000, SurveyRecordings.getCenterFrequency(top));
        assertEquals(java.time.LocalDateTime.of(2026, 3, 23, 14, 45, 56).atZone(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli(), SurveyRecordings.getStartTime(top));
        assertEquals(851_075_000, SurveyRecordings.getCenterFrequency(channel));
        assertEquals(java.time.LocalDateTime.of(2026, 1, 1, 12, 0, 0).atZone(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli(), SurveyRecordings.getStartTime(channel));
        assertEquals(java.util.Set.of(top, channel), java.util.Set.copyOf(SurveyRecordings.find(root, false)));
        assertEquals(java.util.Set.of(top, channel, nested), java.util.Set.copyOf(SurveyRecordings.find(root, true)));

        //A completed survey next to a recording marks it surveyed
        assertFalse(SurveyRecordings.isSurveyed(top));
        SurveyModel model = SurveyModel.create(surveyFolder, new SurveyConfiguration());
        model.setState(SurveyResults.State.COMPLETE, "Complete");
        model.save();
        assertTrue(SurveyRecordings.isSurveyed(top));
        assertFalse(SurveyRecordings.isSurveyed(nested));
    }

    private static SurveyEntry entry(int id, long frequency, double bandwidth, SurveyEntry.Status status, String protocol,
                                     Map<String,String> details)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(id);
        entry.setFrequency(frequency);
        entry.setBandwidth(bandwidth);
        entry.setStatus(status);
        entry.setProtocol(protocol);
        entry.setAnalyses(status == SurveyEntry.Status.DETECTED ? 0 : 1);
        entry.setDetails(new LinkedHashMap<>(details));
        return entry;
    }

    @Test
    void mergesTheSidebandsOfAnFmDataChannel()
    {
        //MPT-1327 control channel found at its center and at the FM sidebands of its data, 6.25 kHz each side
        SurveyEntry center = entry(1, 454_075_000, 5000, SurveyEntry.Status.IDENTIFIED, "MPT-1327",
            Map.of("System", "28689"));
        SurveyEntry low = entry(2, 454_068_750, 5000, SurveyEntry.Status.IDENTIFIED, "MPT-1327",
            Map.of("System", "28689"));
        SurveyEntry otherSystem = entry(3, 454_081_250, 5000, SurveyEntry.Status.IDENTIFIED, "MPT-1327",
            Map.of("System", "11111"));
        SurveyEntry nextChannel = entry(4, 454_087_500, 5000, SurveyEntry.Status.IDENTIFIED, "MPT-1327",
            Map.of("System", "28689"));
        //Without the system, the FM sidebands rule doesn't apply
        SurveyEntry noSystem = entry(5, 454_081_250, 5000, SurveyEntry.Status.IDENTIFIED, "MPT-1327", Map.of());
        //Other protocols keep their 6.25 kHz neighbors
        SurveyEntry nxdn = entry(6, 451_000_000, 5000, SurveyEntry.Status.IDENTIFIED, "NXDN48",
            Map.of("RAN", "1"));
        SurveyEntry nxdnNeighbor = entry(7, 451_006_250, 5000, SurveyEntry.Status.IDENTIFIED, "NXDN48",
            Map.of("RAN", "1"));

        assertTrue(SurveyModel.isSameSignal(center, low));
        assertFalse(SurveyModel.isSameSignal(center, otherSystem));
        assertFalse(SurveyModel.isSameSignal(center, nextChannel));
        assertFalse(SurveyModel.isSameSignal(low, noSystem));
        assertFalse(SurveyModel.isSameSignal(nxdn, nxdnNeighbor));

        //Rows without a protocol, e.g. not analyzed yet, are compared without failing
        SurveyEntry unknown = entry(8, 454_093_750, 5000, SurveyEntry.Status.UNIDENTIFIED, null,
            Map.of("Signal", "x"));
        assertFalse(SurveyModel.isSameSignal(unknown, center));
        assertFalse(SurveyModel.isSameSignal(center, unknown));
        assertFalse(SurveySummary.isTrunked(unknown));
    }

    @Test
    void decidesWhenRowsAreTheSameSignal()
    {
        SurveyEntry p25 = entry(1, 854_662_500, 11500, SurveyEntry.Status.IDENTIFIED, "P25 Phase 2",
            Map.of("NAC", "2375/x947"));

        //Same protocol at about the same frequency
        assertTrue(SurveyModel.isSameSignal(p25, entry(2, 854_665_000, 10000, SurveyEntry.Status.IDENTIFIED,
            "P25 Phase 2", Map.of())));
        //A sighting not analyzed yet, overlapping the signal
        assertTrue(SurveyModel.isSameSignal(p25, entry(3, 854_654_000, 10800, SurveyEntry.Status.DETECTED, null,
            Map.of())));
        //Same channel frequency, not identified
        assertTrue(SurveyModel.isSameSignal(p25, entry(4, 854_662_500, 11000, SurveyEntry.Status.UNIDENTIFIED,
            SurveyFingerprint.UNKNOWN, Map.of())));
        //Another system on the channel
        assertFalse(SurveyModel.isSameSignal(p25, entry(5, 854_662_500, 11500, SurveyEntry.Status.IDENTIFIED,
            "P25 Phase 2", Map.of("NAC", "481/x1E1"))));
        //The adjacent channel
        assertFalse(SurveyModel.isSameSignal(p25, entry(6, 854_675_000, 11000, SurveyEntry.Status.IDENTIFIED,
            "P25 Phase 2", Map.of())));
        //A different protocol nearby isn't the same result
        assertFalse(SurveyModel.isSameSignal(p25, entry(7, 854_656_250, 10000, SurveyEntry.Status.IDENTIFIED,
            SurveyFingerprint.ANALOG_FM, Map.of())));
        //Being analyzed
        assertFalse(SurveyModel.isSameSignal(p25, entry(8, 854_662_500, 11500, SurveyEntry.Status.ANALYZING,
            null, Map.of())));
    }

    @Test
    void mergesTheSameSignalIntoOneRow() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder.resolve("merge"), new SurveyConfiguration());
        List<Integer> removed = new java.util.ArrayList<>();
        model.addListener(new SurveyModel.Listener()
        {
            @Override public void entryChanged(SurveyEntry entry) { }
            @Override public void surveyChanged(SurveyResults header) { }
            @Override public void entryRemoved(int id) { removed.add(id); }
        });

        //Two dwells that saw the signal off center, as two rows
        int a = model.addDetections(List.of(signal(854_662_500, 0.5)), 850_000_000, 860_000_000, 30_000, 1000).get(0);
        int b = model.addDetections(List.of(new BandActivityDetector.DetectedSignal(854_675_500, 1250, 20, 15, 0.2)),
            850_000_000, 860_000_000, 30_000, 2000).get(0);
        assertFalse(a == b);
        model.updateEntry(a, e -> {
            e.setStatus(SurveyEntry.Status.IDENTIFIED);
            e.setProtocol("P25 Phase 2");
            e.setConfidence(1.0);
            e.setAnalyses(1);
            e.setDetails(new LinkedHashMap<>(Map.of("NAC", "2375/x947")));
            e.getRecordings().add(new SurveyRecording(SurveyRecording.Type.AUDIO, "audio/a.mp3", 5, 1000, 10));
        });
        model.updateEntry(b, e -> {
            e.setStatus(SurveyEntry.Status.IDENTIFIED);
            e.setProtocol("P25 Phase 2");
            e.setConfidence(0.9);
            e.setAnalyses(1);
            e.setFrequency(854_662_500);
            e.setVendors("MOTOROLA");
            e.getRecordings().add(new SurveyRecording(SurveyRecording.Type.AUDIO, "audio/b.mp3", 1, 1000, 10));
        });

        model.consolidate(Long.MIN_VALUE, Long.MAX_VALUE);
        assertEquals(List.of(b), removed);
        List<SurveyEntry> entries = model.getResults().getEntries();
        assertEquals(1, entries.size());
        SurveyEntry merged = entries.get(0);
        assertEquals(a, merged.getId());
        assertEquals(1.0, merged.getConfidence());
        assertEquals(2, merged.getObservations());
        assertEquals(2, merged.getAnalyses());
        assertEquals("MOTOROLA", merged.getVendors());
        assertEquals("2375/x947", merged.getDetails().get("NAC"));
        assertEquals(1000, merged.getFirstSeen());
        assertEquals(2000, merged.getLastSeen());
        assertEquals(List.of("audio/b.mp3", "audio/a.mp3"), merged.getRecordings().stream().map(SurveyRecording::path)
            .toList());
        assertTrue(merged.getActiveMillis() <= merged.getObservedMillis());
    }

    /**
     * Test: a signal the survey missed is added from an analysis, a signal the survey has is updated instead, and in a
     * reloaded survey the addition is saved
     */
    @Test
    void analyzedSignalIsAddedOrUpdatesTheSurveysSignal() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder.resolve("add"), new SurveyConfiguration());
        int existing = model.addDetections(List.of(signal(851_012_500, 1.0)), 851_000_000, 869_000_000, 30_000, 5000)
            .get(0);
        model.save();

        SurveyModel reloaded = SurveyModel.open(model.getFolder());
        SurveyModel.Tracked added = reloaded.addSignal(852_500_000, 22_000, 3000,
            entry -> entry.setProtocol("TETRA"));
        assertTrue(added.created());
        assertNotEquals(existing, added.id());

        //Within the existing signal's width: updated, and first seen earlier
        SurveyModel.Tracked updated = reloaded.addSignal(851_013_000, 22_000, 4000,
            entry -> entry.setProtocol("DMR"));
        assertFalse(updated.created());
        assertEquals(existing, updated.id());

        SurveyModel saved = SurveyModel.open(model.getFolder());
        SurveyEntry entry = saved.getEntry(added.id());
        assertEquals(852_500_000, entry.getFrequency());
        assertEquals(22_000, entry.getBandwidth());
        assertEquals("TETRA", entry.getProtocol());
        assertEquals(3000, entry.getFirstSeen());
        assertEquals(3000, entry.getLastSeen());
        SurveyEntry update = saved.getEntry(existing);
        assertEquals(851_012_500, update.getFrequency(), "Keeps its frequency");
        assertEquals("DMR", update.getProtocol());
        assertEquals(4000, update.getFirstSeen());
        assertEquals(5000, update.getLastSeen());
    }

    /**
     * Test: a reloaded survey isn't saved, except for the user's revision of an entry, e.g. a re-evaluation, which is
     * there when the survey is reloaded again
     */
    @Test
    void revisionOfAReloadedSurveyIsSaved() throws Exception
    {
        SurveyModel model = SurveyModel.create(mFolder.resolve("revise"), new SurveyConfiguration());
        int id = model.addDetections(List.of(signal(851_012_500, 1.0)), 851_000_000, 869_000_000, 30_000, 1000)
            .get(0);
        model.updateEntry(id, entry -> entry.setProtocol(SurveyFingerprint.UNKNOWN));
        model.save();

        SurveyModel reloaded = SurveyModel.open(model.getFolder());
        reloaded.updateEntry(id, entry -> entry.setVendors("Not saved"));
        reloaded.save();
        assertTrue(reloaded.reviseEntry(id, entry -> entry.setProtocol("TETRA")));
        assertFalse(reloaded.reviseEntry(9999, entry -> entry.setProtocol("TETRA")));

        SurveyEntry entry = SurveyModel.open(model.getFolder()).getEntry(id);
        assertEquals("TETRA", entry.getProtocol());
        //The unsaved change went along with the revision: the model is saved whole
        assertEquals("Not saved", entry.getVendors());
    }

    /**
     * Test: the opcode inventory and its option are saved with the survey and read back; merged rows add their counts
     */
    @Test
    void opcodeInventoryIsSavedAndMerged() throws Exception
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setSource(SurveyConfiguration.Source.RECORDING);
        configuration.setOpcodeInventory(true);
        assertTrue(configuration.isTakingOpcodeInventory());
        SurveyModel model = SurveyModel.create(mFolder.resolve("inventory"), configuration);
        OpcodeCount count = new OpcodeCount("CSBK", "MOTOROLA CAP+", 16, 0x3E, OpcodeCount.UNKNOWN, 12);
        SurveyModel.Tracked tracked = model.addSignal(452_100_000, 12_000, 1000,
            entry -> entry.setOpcodes(List.of(count)));
        model.save();

        SurveyModel saved = SurveyModel.open(model.getFolder());
        assertTrue(saved.getResults().getConfiguration().isOpcodeInventory());
        assertEquals(List.of(count), saved.getEntry(tracked.id()).getOpcodes());

        SurveyEntry kept = new SurveyEntry();
        kept.setOpcodes(List.of(count));
        SurveyEntry other = new SurveyEntry();
        other.setOpcodes(List.of(count.withCount(3)));
        SurveyModel.merge(kept, other);
        assertEquals(15, kept.getOpcodes().get(0).count());

        //A live survey doesn't take an inventory
        configuration.setSource(SurveyConfiguration.Source.LIVE);
        assertFalse(configuration.isTakingOpcodeInventory());
    }

    private static AnalysisSnapshot measured(long channelFrequency)
    {
        return new AnalysisSnapshot(AnalysisState.COMPLETE, 10_000, 0.0, 9700.0, 27.0, List.of(), List.of(), null,
            channelFrequency);
    }

    @Test
    void neighboringSignalDoesNotReplaceAnEntry() throws Exception
    {
        //The signals of a survey whose weaker signal was analyzed as the stronger one, and merged into it, 26 times
        SurveyModel model = SurveyModel.create(mFolder.resolve("neighbors"), new SurveyConfiguration());
        List<Integer> ids = model.addDetections(List.of(
            new BandActivityDetector.DetectedSignal(852_962_732, 10547, 26, 20, 1.0),
            new BandActivityDetector.DetectedSignal(852_975_000, 9692, 34, 30, 1.0),
            new BandActivityDetector.DetectedSignal(852_825_000, 9448, 35, 30, 1.0)),
            851_000_000, 853_000_000, 30_000, 1000);

        SurveyEntry weaker = model.getEntry(ids.get(0));
        assertEquals(6134.0, model.getSearchLimit(weaker), 1.0, "halfway to the neighbor");
        assertEquals(0.0, model.getSearchLimit(model.getEntry(ids.get(2))), "no neighbor");
        assertTrue(SurveyModel.isNeighbor(weaker, measured(852_975_000)));
        assertFalse(SurveyModel.isNeighbor(weaker, measured(852_962_500)));
    }
}
