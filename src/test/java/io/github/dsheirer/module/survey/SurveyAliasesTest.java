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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The tuner's aliases, with the signals and windows of surveys that listed them
 */
public class SurveyAliasesTest
{
    private static final double RATE = 2_400_000;
    private static final long LOW_WINDOW = 852_163_500;
    private static final long HIGH_WINDOW = 853_836_500;
    private static final Map<String,String> SITE = Map.of("WACN", "781824/xBEE00", "System", "3265/xCC1", "Site",
        "10/x0A", "NAC", "3274/xCCA");
    private int mNextId = 1;

    private SurveyEntry entry(long frequency, String protocol, String type, double snr, Map<String,String> details)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(mNextId++);
        entry.setFrequency(frequency);
        entry.setProtocol(protocol);
        entry.setChannelType(type);
        entry.setPeakSnrDb(snr);
        entry.setStatus(SurveyEntry.Status.IDENTIFIED);
        entry.getDetails().putAll(details);
        return entry;
    }

    @Test
    void foldsOneSampleRateAcrossFromTheEdgesOnly()
    {
        assertEquals(852_562_500, SurveyAliases.getSource(854_962_500, HIGH_WINDOW, RATE));
        assertEquals(853_500_000, SurveyAliases.getSource(851_100_000, LOW_WINDOW, RATE));
        assertEquals(852_975_000, SurveyAliases.getSource(855_375_000, 854_392_000, RATE), "217 kHz outside the window");
        assertEquals(0, SurveyAliases.getSource(853_687_500, HIGH_WINDOW, RATE));
    }

    @Test
    void controlChannelAliasIsFoundAndNotHeardAgain()
    {
        SurveyEntry source = entry(852_562_500, "P25 Phase 1 C4FM", "Control", 41, SITE);
        SurveyEntry alias = entry(854_962_500, "P25 Phase 1 LSM", "Control", 29, SITE);
        SurveyAliases aliases = new SurveyAliases();
        aliases.heard(852_562_300, LOW_WINDOW, RATE);
        aliases.heard(854_962_700, HIGH_WINDOW, RATE);
        assertFalse(aliases.isAlias(854_962_500, HIGH_WINDOW, RATE), "not before it's identified");

        List<SurveyAliases.Alias> found = aliases.find(List.of(source, alias));
        assertEquals(1, found.size());
        assertEquals(alias.getId(), found.getFirst().entry().getId());
        assertEquals(source.getId(), found.getFirst().source().getId());
        assertTrue(aliases.isAlias(854_961_900, HIGH_WINDOW, RATE));
        assertFalse(aliases.isAlias(854_962_500, 855_500_000, RATE), "a window where nothing folds there");
        assertFalse(aliases.isAlias(852_562_500, LOW_WINDOW, RATE), "the source");
    }

    @Test
    void voiceChannelAliasMustBeMuchWeaker()
    {
        Map<String,String> nac = Map.of("NAC", "442/x1BA");
        SurveyEntry source = entry(853_500_000, "P25 Phase 1 LSM", "Voice", 31, nac);
        assertTrue(SurveyAliases.isCopy(entry(851_100_000, "P25 Phase 1 LSM", "Traffic", 13, nac), source));
        assertFalse(SurveyAliases.isCopy(entry(851_100_000, "P25 Phase 1 LSM", "Voice", 27, nac), source),
            "another channel of the site");
    }

    @Test
    void signalHeardAwayFromTheEdgeIsReal()
    {
        SurveyAliases aliases = new SurveyAliases();
        aliases.heard(854_962_500, HIGH_WINDOW, RATE);
        aliases.heard(854_962_500, 855_500_000, RATE);
        assertTrue(aliases.find(List.of(entry(852_562_500, "P25 Phase 1 C4FM", "Control", 41, SITE),
            entry(854_962_500, "P25 Phase 1 C4FM", "Control", 29, SITE))).isEmpty());
    }

    @Test
    void differentOrUnknownIdentityIsKept()
    {
        SurveyEntry source = entry(852_562_500, "P25 Phase 1 C4FM", "Control", 41, SITE);
        assertFalse(SurveyAliases.isCopy(entry(854_962_500, "P25 Phase 1 C4FM", "Control", 20,
            Map.of("System", "508/x1FC", "Site", "10/x0A", "NAC", "496/x1F0")), source), "another system");
        assertFalse(SurveyAliases.isCopy(entry(854_962_500, "P25 Phase 1 C4FM", "Control", 20, Map.of()), source));
        assertFalse(SurveyAliases.isCopy(entry(854_962_500, "P25 Phase 1 C4FM", "Voice", 20, SITE), source),
            "a voice channel isn't a copy of the control channel");
        SurveyEntry unknown = entry(854_962_500, "Unknown", null, 20, Map.of());
        unknown.setStatus(SurveyEntry.Status.UNIDENTIFIED);
        assertFalse(SurveyAliases.isCopy(unknown, source));
        assertFalse(SurveyAliases.isCopy(source, entry(854_962_500, "P25 Phase 1 C4FM", "Control", 29, SITE)),
            "the stronger one is the signal");
    }

    @Test
    void modelRemovesTheEntry(@TempDir Path folder) throws Exception
    {
        SurveyModel model = SurveyModel.create(folder.resolve("survey"), new SurveyConfiguration());
        List<Integer> ids = model.addDetections(List.of(
            new BandActivityDetector.DetectedSignal(852_562_500, 10000, 41, 30, 1.0),
            new BandActivityDetector.DetectedSignal(854_962_500, 10000, 29, 20, 1.0)), 851_000_000, 855_000_000,
            30_000, 1000);
        int[] notified = {-1};
        model.addListener(new SurveyModel.Listener()
        {
            @Override
            public void surveyChanged(SurveyResults results)
            {
            }

            @Override
            public void entryChanged(SurveyEntry entry)
            {
            }

            @Override
            public void entryRemoved(int id)
            {
                notified[0] = id;
            }
        });

        assertNotNull(model.removeEntry(ids.get(1)));
        assertEquals(ids.get(1), notified[0]);
        assertNull(model.getEntry(ids.get(1)));
        assertNull(model.findEntry(854_962_500));
        assertNotNull(model.findEntry(852_562_500));
        assertNull(model.removeEntry(ids.get(1)), "already removed");
    }
}
