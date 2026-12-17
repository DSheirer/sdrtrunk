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
package io.github.dsheirer.gui.spectrum.layer;

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferenceTone;
import io.github.dsheirer.gui.spectrum.layer.HoverListenTracker.Action;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.module.decode.p25.phase1.Modulation;
import io.github.dsheirer.service.radioreference.FrequencyCandidate;
import io.github.dsheirer.service.radioreference.RadioReferenceFrequencyIndex.RankedCandidate;
import io.github.dsheirer.source.config.SourceConfigTuner;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Hover listening - when it starts and stops, and what it plays
 */
public class HoverListenTest
{
    private static final double HZ_PER_PIXEL = 100.0;

    private static FrequencyCandidate conventional(long frequency, String name, String mode, String tone)
    {
        return new FrequencyCandidate(frequency, name, name, mode, tone, "Fire Dispatch", false, "County › Fire",
            44.0, -70.7, null, null);
    }

    private static FrequencyCandidate site(long frequency, String name)
    {
        return new FrequencyCandidate(frequency, name, name, null, null, null, false, "System", 44.0, -70.7, 100, 5);
    }

    @Test
    public void startsAfterTheMouseRestsAndNotWhileItSweeps()
    {
        HoverListenTracker tracker = new HoverListenTracker();
        long now = 10_000;

        //Sweeping: each position is more than 3 pixels from the last
        for(int step = 0; step < 20; step++)
        {
            assertEquals(Action.NONE, tracker.update(154_000_000L + step * 1_000, HZ_PER_PIXEL, now));
            now += 150;
        }

        assertFalse(tracker.isListening());

        //Resting, with a pixel or two of jitter
        assertEquals(Action.NONE, tracker.update(154_235_000L, HZ_PER_PIXEL, now));
        assertEquals(Action.NONE, tracker.update(154_235_100L, HZ_PER_PIXEL, now + 300));
        assertEquals(Action.START, tracker.update(154_234_900L, HZ_PER_PIXEL, now + 600));
        assertTrue(tracker.isListening());
        assertEquals(154_235_000L, tracker.getListenFrequency());
        assertEquals(Action.NONE, tracker.update(154_235_000L, HZ_PER_PIXEL, now + 750), "starts once");
    }

    @Test
    public void holdsWhileTheMouseStaysOnTheSignalAndStopsWhenItMovesOffOrLeaves()
    {
        HoverListenTracker tracker = new HoverListenTracker();
        tracker.update(154_235_000L, HZ_PER_PIXEL, 0);
        assertEquals(Action.START, tracker.update(154_235_000L, HZ_PER_PIXEL, 600));

        //Within half a channel: still listening
        assertEquals(Action.NONE, tracker.update(154_239_000L, HZ_PER_PIXEL, 800));
        assertEquals(Action.NONE, tracker.update(154_229_000L, HZ_PER_PIXEL, 900));
        assertTrue(tracker.isListening());

        //Off the signal
        assertEquals(Action.STOP, tracker.update(154_245_000L, HZ_PER_PIXEL, 1_000));
        assertFalse(tracker.isListening());

        //Resting on the new place starts again
        assertEquals(Action.NONE, tracker.update(154_245_000L, HZ_PER_PIXEL, 1_300));
        assertEquals(Action.START, tracker.update(154_245_000L, HZ_PER_PIXEL, 1_600));

        //The mouse leaves the display
        assertEquals(Action.STOP, tracker.update(null, HZ_PER_PIXEL, 1_700));
        assertEquals(Action.NONE, tracker.update(null, HZ_PER_PIXEL, 1_850));
    }

    @Test
    public void holdDistanceGrowsWhenZoomedOut()
    {
        //At 5 kHz a pixel, 6 pixels is 30 kHz
        HoverListenTracker tracker = new HoverListenTracker();
        tracker.update(154_235_000L, 5_000, 0);
        assertEquals(Action.START, tracker.update(154_235_000L, 5_000, 600));
        assertEquals(Action.NONE, tracker.update(154_260_000L, 5_000, 700));
        assertEquals(Action.STOP, tracker.update(154_270_000L, 5_000, 800));
    }

    @Test
    public void aStartThatFoundNothingWaitsForTheMouseToMove()
    {
        HoverListenTracker tracker = new HoverListenTracker();
        tracker.update(154_235_000L, HZ_PER_PIXEL, 0);
        assertEquals(Action.START, tracker.update(154_235_000L, HZ_PER_PIXEL, 600));
        tracker.startFailed();
        assertFalse(tracker.isListening());

        //Still resting in the same place: no retry
        assertEquals(Action.NONE, tracker.update(154_235_000L, HZ_PER_PIXEL, 2_000));
        assertEquals(Action.NONE, tracker.update(154_235_100L, HZ_PER_PIXEL, 5_000));

        //Moved and rested: tries again
        assertEquals(Action.NONE, tracker.update(154_300_000L, HZ_PER_PIXEL, 5_200));
        assertEquals(Action.START, tracker.update(154_300_000L, HZ_PER_PIXEL, 5_800));
    }

    @Test
    public void listedConventionalFrequencyIsPlayedAsListed()
    {
        HoverListenPlan plan = HoverListenPlan.create(154_236_000L, HZ_PER_PIXEL,
            List.of(conventional(154_235_000L, "Bridgton Fire", "FMN", "123.0 PL")), null);
        assertTrue(plan.canListen());
        assertEquals("Bridgton Fire", plan.title());
        Channel channel = plan.channel();
        assertEquals(HoverListenPlan.SYSTEM, channel.getSystem());
        assertEquals(154_235_000L, ((SourceConfigTuner)channel.getSourceConfiguration()).getFrequency());
        assertEquals(DecoderType.NBFM, channel.getDecodeConfiguration().getDecoderType());
        //No tone squelch, so whoever transmits is heard; the listing is kept for naming the transmission
        assertTrue(((DecodeConfigNBFM)channel.getDecodeConfiguration()).getSquelchDecoders().isEmpty());
        assertEquals(1, plan.listings().size());
        assertEquals("Bridgton Fire", HoverListenPlan.name(plan.match(RadioReferenceTone.parse("123.0 PL"))));
        assertNull(plan.match(RadioReferenceTone.parse("131.8 PL")), "another user of the frequency");

        //Nothing that would save, stream or record it
        assertNull(channel.getAliasListName());
        assertTrue(channel.getRecordConfiguration().getRecorders().isEmpty());
        assertFalse(channel.isAutoStart());
    }

    @Test
    public void digitalConventionalListingUsesItsDecoder()
    {
        HoverListenPlan plan = HoverListenPlan.create(155_000_000L, HZ_PER_PIXEL,
            List.of(conventional(155_000_000L, "County PD", "P25", null)), null);
        assertEquals(DecoderType.P25_PHASE1, plan.channel().getDecodeConfiguration().getDecoderType());

        plan = HoverListenPlan.create(155_000_000L, HZ_PER_PIXEL,
            List.of(conventional(155_000_000L, "Works", "DMR", null)), null);
        assertEquals(DecoderType.DMR, plan.channel().getDecodeConfiguration().getDecoderType());
    }

    @Test
    public void unsupportedListingIsSkippedForTheNextOne()
    {
        HoverListenPlan plan = HoverListenPlan.create(145_000_000L, HZ_PER_PIXEL,
            List.of(conventional(145_000_000L, "Repeater", "D-STAR", null),
                conventional(145_001_000L, "Simplex", "FM", null)), null);
        assertTrue(plan.canListen());
        assertEquals("Simplex", plan.title());

        //Only an unsupported listing: nothing is played, and it isn't guessed as FM
        plan = HoverListenPlan.create(145_000_000L, HZ_PER_PIXEL,
            List.of(conventional(145_000_000L, "Repeater", "D-STAR", null)), null);
        assertFalse(plan.canListen());
        assertTrue(plan.detail().contains("D-STAR"), plan.detail());
    }

    @Test
    public void trunkedSystemFrequencyUsesTheSystemsVoiceDecoder()
    {
        HoverListenPlan plan = HoverListenPlan.create(160_350_000L, HZ_PER_PIXEL, List.of(site(160_350_000L, "Denmark")),
            candidate -> Set.of(DecoderType.P25_PHASE1));
        assertTrue(plan.canListen());
        assertEquals(DecoderType.P25_PHASE1, plan.channel().getDecodeConfiguration().getDecoderType());
        assertEquals(160_350_000L, ((SourceConfigTuner)plan.channel().getSourceConfiguration()).getFrequency());

        //A system sdrtrunk can't play from one frequency
        plan = HoverListenPlan.create(160_350_000L, HZ_PER_PIXEL, List.of(site(160_350_000L, "Other")),
            candidate -> Set.of(DecoderType.LTR));
        assertFalse(plan.canListen());

        //A site that isn't in the index
        plan = HoverListenPlan.create(160_350_000L, HZ_PER_PIXEL, List.of(site(160_350_000L, "Unknown")), null);
        assertFalse(plan.canListen());
    }

    @Test
    public void unlistedSignalIsPlayedAsNarrowbandFmWhenZoomedIn()
    {
        HoverListenPlan plan = HoverListenPlan.create(154_236_100L, HZ_PER_PIXEL, List.of(), null);
        assertTrue(plan.canListen());
        assertEquals(154_236_250L, ((SourceConfigTuner)plan.channel().getSourceConfiguration()).getFrequency());
        DecodeConfigNBFM nbfm = (DecodeConfigNBFM)plan.channel().getDecodeConfiguration();
        assertEquals(DecodeConfigNBFM.Bandwidth.BW_12_5, nbfm.getBandwidth());
        assertNotNull(plan.detail());

        assertTrue(plan.unlisted(), "watched for a digital signal");

        //Zoomed out: a pixel is wider than a channel, so the mouse can't point at the signal
        plan = HoverListenPlan.create(154_236_100L, 10_000, List.of(), null);
        assertFalse(plan.canListen());
        assertTrue(plan.title().contains("Zoom in"));
    }

    @Test
    public void anIdentifiedDigitalSignalReplacesTheFmChannelOnTheSameFrequency()
    {
        HoverListenPlan unlisted = HoverListenPlan.create(461_712_600L, HZ_PER_PIXEL, List.of(), null);
        assertTrue(unlisted.unlisted());
        assertEquals(461_712_500L, unlisted.frequency());

        HoverListenPlan dmr = HoverListenPlan.forAnalyzed(unlisted, "DMR");
        assertTrue(dmr.canListen());
        assertFalse(dmr.unlisted(), "not analyzed again");
        assertEquals(DecoderType.DMR, dmr.channel().getDecodeConfiguration().getDecoderType());
        assertEquals(461_712_500L, ((SourceConfigTuner)dmr.channel().getSourceConfiguration()).getFrequency());
        assertEquals(HoverListenPlan.SYSTEM, dmr.channel().getSystem());
        assertTrue(dmr.detail().contains("Signal Analyzer"), dmr.detail());
        assertTrue(dmr.detail().contains("no Radio Reference listing"), dmr.detail());

        assertEquals(Modulation.C4FM, ((DecodeConfigP25Phase1)HoverListenPlan.forAnalyzed(unlisted, "P25 Phase 1 C4FM")
            .channel().getDecodeConfiguration()).getModulation());
        assertEquals(Modulation.CQPSK, ((DecodeConfigP25Phase1)HoverListenPlan.forAnalyzed(unlisted, "P25 Phase 1 LSM")
            .channel().getDecodeConfiguration()).getModulation());
        assertEquals(DecoderType.NXDN, HoverListenPlan.forAnalyzed(unlisted, "NXDN96").channel()
            .getDecodeConfiguration().getDecoderType());
        assertNull(HoverListenPlan.forAnalyzed(unlisted, "Not a protocol"));
        assertNull(HoverListenPlan.forAnalyzed(null, "DMR"));

        //A listed frequency is played as listed
        HoverListenPlan listed = HoverListenPlan.create(154_235_000L, HZ_PER_PIXEL,
            List.of(conventional(154_235_000L, "Bridgton Fire", "FMN", null)), null);
        assertFalse(listed.unlisted());
    }

    @Test
    public void p25ListingStartsAsC4fmAndTheAnalyzerSaysWhenItIsSimulcast()
    {
        HoverListenPlan listed = HoverListenPlan.create(470_587_500L, HZ_PER_PIXEL,
            List.of(conventional(470_587_500L, "Medford Police", "P25", null)), null);
        DecodeConfigP25Phase1 c4fm = (DecodeConfigP25Phase1)listed.channel().getDecodeConfiguration();
        assertEquals(Modulation.C4FM, c4fm.getModulation(), "Radio Reference doesn't say C4FM or LSM");

        //The same decoder isn't restarted; LSM is a different one
        assertTrue(HoverListenAnalysis.isSameDecoder(c4fm, "P25 Phase 1 C4FM"));
        assertFalse(HoverListenAnalysis.isSameDecoder(c4fm, "P25 Phase 1 LSM"));
        assertFalse(HoverListenAnalysis.isSameDecoder(c4fm, "DMR"));
        assertFalse(HoverListenAnalysis.isSameDecoder(null, "DMR"));

        HoverListenPlan simulcast = HoverListenPlan.forAnalyzed(listed, "P25 Phase 1 LSM");
        assertTrue(simulcast.canListen());
        assertEquals(Modulation.CQPSK,
            ((DecodeConfigP25Phase1)simulcast.channel().getDecodeConfiguration()).getModulation());
        assertEquals(470_587_500L, simulcast.frequency());
        assertEquals("Medford Police", simulcast.title(), "named from the P25 listing");
        assertTrue(simulcast.detail().contains("LSM"), simulcast.detail());
        assertFalse(simulcast.detail().contains("not what the listings"), simulcast.detail());

        HoverListenPlan nxdn = HoverListenPlan.forAnalyzed(HoverListenPlan.create(461_000_000L, HZ_PER_PIXEL,
            List.of(), null), "NXDN48");
        assertTrue(HoverListenAnalysis.isSameDecoder(nxdn.channel().getDecodeConfiguration(), "NXDN48"));
        assertFalse(HoverListenAnalysis.isSameDecoder(nxdn.channel().getDecodeConfiguration(), "NXDN96"));
    }

    @Test
    public void severalListingsOnOneFrequencyAreToldApartByWhatTheTransmissionCarries()
    {
        //Two FM departments with different tones, nearest first
        HoverListenPlan fm = HoverListenPlan.create(154_235_000L, HZ_PER_PIXEL,
            List.of(conventional(154_235_000L, "Bridgton Fire", "FMN", "123.0 PL"),
                conventional(154_235_000L, "Fryeburg Fire", "FMN", "131.8 PL"),
                conventional(154_235_000L, "Lovell Fire", "FMN", "D023 N")), null);
        assertEquals("Bridgton Fire", fm.title(), "the nearest names the channel until a transmission says otherwise");
        assertEquals(3, fm.listings().size());
        assertTrue(fm.detail().contains("3 listings"), fm.detail());
        assertEquals("Fryeburg Fire", HoverListenPlan.name(fm.match(RadioReferenceTone.parse("131.8 PL"))));
        assertEquals("Lovell Fire", HoverListenPlan.name(fm.match(RadioReferenceTone.parse("D023 N"))));
        assertNull(fm.match(null));

        //Two P25 departments with different NACs
        HoverListenPlan p25 = HoverListenPlan.create(470_587_500L, HZ_PER_PIXEL,
            List.of(conventional(470_587_500L, "Medford Police", "P25", "293 NAC"),
                conventional(470_587_500L, "Other Police", "P25", "4A2 NAC")), null);
        assertEquals(DecoderType.P25_PHASE1, p25.channel().getDecodeConfiguration().getDecoderType());
        assertEquals("Other Police", HoverListenPlan.name(p25.match(
            new RadioReferenceTone(RadioReferenceTone.Type.NAC, null, null, 0x4A2))));
        assertEquals("Medford Police", HoverListenPlan.name(p25.match(
            new RadioReferenceTone(RadioReferenceTone.Type.NAC, null, null, 0x293))));
        assertNull(p25.match(new RadioReferenceTone(RadioReferenceTone.Type.NAC, null, null, 0x123)));
        assertEquals(2, HoverListenPlan.forAnalyzed(p25, "P25 Phase 1 LSM").listings().size(),
            "kept through the change to LSM");
    }

    @Test
    public void aDigitalSignalOnAnFmListingTakesTheNameOfTheDigitalListing()
    {
        //FM nearest, a DMR user further away on the same frequency
        HoverListenPlan fm = HoverListenPlan.create(472_337_500L, HZ_PER_PIXEL,
            List.of(conventional(472_337_500L, "Swampscott Police", "FMN", "131.8 PL"),
                conventional(472_337_500L, "Delivery Co", "DMR", "CC 3")), null);
        assertEquals("Swampscott Police", fm.title());
        assertTrue(fm.watchesSignalType(), "an FM channel is searched for a tone or code");

        HoverListenPlan dmr = HoverListenPlan.forAnalyzed(fm, "DMR");
        assertEquals("Delivery Co", dmr.title());
        assertEquals(DecoderType.DMR, dmr.channel().getDecodeConfiguration().getDecoderType());
        assertFalse(dmr.watchesSignalType());

        //P25 with no P25 listing keeps the name it had and says so
        HoverListenPlan p25 = HoverListenPlan.forAnalyzed(fm, "P25 Phase 1 C4FM");
        assertEquals("Swampscott Police", p25.title());
        assertTrue(p25.detail().contains("not what the listings here say"), p25.detail());
    }

    private static AnalysisSnapshot snapshot(AnalysisState state, double centerOffset, double bandwidth, String protocol,
                                             double score, HeuristicResult... heuristics)
    {
        List<CandidateResult> candidates = protocol == null ? List.of() :
            List.of(new CandidateResult(protocol, CandidateGroup.PROTOCOL, score, 10, 0, null, null));
        return new AnalysisSnapshot(state, 1500, centerOffset, bandwidth, 20.0, candidates, List.of(heuristics), null,
            461_000_000L);
    }

    @Test
    public void theAnalyzerResultIsUsedOnlyWhenIdentifiedPlayableAndOnTheFrequency()
    {
        assertNull(HoverListenAnalysis.evaluate(null));

        //Identified and playable
        HoverListenAnalysis.Result dmr = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.ANALYZING, 300, 7_600, "DMR", 0.9));
        assertEquals("DMR", dmr.protocol());
        assertTrue(dmr.identified());
        assertTrue(dmr.playable());
        assertFalse(dmr.offFrequency());
        assertTrue(dmr.summary().contains("DMR"), dmr.summary());

        //Possible but not identified: shown, not acted on
        HoverListenAnalysis.Result possible = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.ANALYZING, 0, 7_600, "DMR", 0.6));
        assertEquals("DMR", possible.protocol());
        assertFalse(possible.identified());
        assertFalse(possible.playable());
        assertTrue(possible.summary().contains("possibly"), possible.summary());

        //A low score is not named
        HoverListenAnalysis.Result low = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.ANALYZING, 0, 7_600, "DMR", 0.1));
        assertNull(low.protocol());
        assertTrue(low.summary().contains("analyzing"), low.summary());

        //A trunked control channel is named but there is nothing to play on it
        HoverListenAnalysis.Result control = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.ANALYZING, 0, 9_000, "Motorola Type II", 0.99));
        assertTrue(control.identified());
        assertFalse(control.playable());

        //The strongest signal is a neighbour, 11 kHz below: not used
        HoverListenAnalysis.Result neighbour = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.ANALYZING, -11_000, 8_000, "P25 Phase 1 C4FM", 0.99));
        assertTrue(neighbour.offFrequency());
        assertFalse(neighbour.identified());
        assertFalse(neighbour.playable());
        assertNull(neighbour.protocol());
        assertTrue(neighbour.summary().contains("11.0 kHz below"), neighbour.summary());

        //Complete with nothing decoded: says what the signal looks like
        HoverListenAnalysis.Result voice = HoverListenAnalysis.evaluate(snapshot(AnalysisState.COMPLETE, 0, 9_000, null,
            0, new HeuristicResult(HeuristicResult.Heuristic.VOICE, 0.9, "FM")));
        assertNull(voice.protocol());
        assertTrue(voice.summary().contains("analog voice (FM)"), voice.summary());

        HoverListenAnalysis.Result nothing = HoverListenAnalysis.evaluate(
            snapshot(AnalysisState.COMPLETE, 0, 0, null, 0));
        assertTrue(nothing.summary().contains("no signal found"), nothing.summary());
    }

    /**
     * The mouse reaches half a channel to each side, which can take in two neighbouring channels (482.6500 and
     * 482.6625 MHz from 482.6550).  Only the nearer channel's listings count.
     */
    @Test
    public void theListingsOfTheNearestFrequencyAreKept()
    {
        FrequencyCandidate franklin = conventional(482_650_000L, "Franklin PD", "P25", "339 NAC");
        FrequencyCandidate mutualAid = conventional(482_650_000L, "Mutual Aid", "FMN", "131.8 PL");
        FrequencyCandidate tewksbury = conventional(482_662_500L, "Tewksbury PD", "P25", "851 NAC");
        long hovered = 482_655_000L;
        //Ranked nearest to the user first, which is not nearest in frequency
        List<RankedCandidate> ranked = List.of(
            new RankedCandidate(tewksbury, 5.0, tewksbury.frequencyHz() - hovered),
            new RankedCandidate(franklin, 40.0, franklin.frequencyHz() - hovered),
            new RankedCandidate(mutualAid, 60.0, mutualAid.frequencyHz() - hovered));

        assertEquals(List.of(franklin, mutualAid), HoverListenPlan.nearestFrequency(ranked));
        assertTrue(HoverListenPlan.nearestFrequency(List.of()).isEmpty());

        HoverListenPlan plan = HoverListenPlan.create(hovered, HZ_PER_PIXEL, HoverListenPlan.nearestFrequency(ranked),
            null);
        assertEquals("Franklin PD", plan.title());
        assertEquals(482_650_000L, ((SourceConfigTuner)plan.channel().getSourceConfiguration()).getFrequency(),
            "tuned to the listing, not to the mouse");
        assertEquals(2, plan.listings().size());
    }
}
