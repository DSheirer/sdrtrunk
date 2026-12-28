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

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Organizing survey signals into systems
 */
class SurveySummaryTest
{
    private static int sId;

    private static SurveyEntry entry(long frequency, String protocol, String channelType, Map<String,String> details)
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(++sId);
        entry.setFrequency(frequency);
        entry.setStatus(protocol != null ? SurveyEntry.Status.IDENTIFIED : SurveyEntry.Status.DETECTED);
        entry.setProtocol(protocol);
        entry.setChannelType(channelType);
        entry.setDetails(new java.util.LinkedHashMap<>(details));
        return entry;
    }

    /**
     * Outline of the tree, one line per node, indented by depth, channels as their frequency in kHz
     */
    private static String outline(SurveySummary.Node node, int depth)
    {
        StringBuilder sb = new StringBuilder();

        if(depth > 0)
        {
            sb.append("  ".repeat(depth - 1)).append(node.entry() != null ? node.entry().getFrequency() / 1000 :
                node.label()).append("\n");
        }

        for(SurveySummary.Node child: node.children())
        {
            sb.append(outline(child, depth + 1));
        }

        return sb.toString();
    }

    @Test
    void organizesChannelsIntoSystems()
    {
        List<SurveyEntry> entries = List.of(
            //Two sites of one P25 system; voice channels carry the system and site but not the WACN
            entry(851_000_000, "P25 Phase 1 C4FM", "Control", Map.of("WACN", "BEE00", "System", "3CE",
                "Site", "1", "NAC", "293")),
            entry(852_000_000, "P25 Phase 1 C4FM", "Voice", Map.of("System", "3CE", "Site", "1", "NAC", "293")),
            entry(853_000_000, "P25 Phase 1 LSM", "Control", Map.of("WACN", "BEE00", "System", "3CE",
                "Site", "2", "NAC", "294")),
            entry(850_500_000, "P25 Phase 1 LSM", "Voice", Map.of("System", "3CE", "Site", "2", "NAC", "294")),
            //Phase 2 traffic channel: only the NAC
            entry(854_000_000, "P25 Phase 2", "Traffic", Map.of("NAC", "294")),
            //Phase 2 channel that matches no control channel
            entry(855_000_000, "P25 Phase 2", "Traffic", Map.of()),
            //Conventional P25 repeater: NAC only, no system
            entry(856_000_000, "P25 Phase 1 C4FM", "Voice", Map.of("NAC", "293")),
            //DMR repeater, color code only
            entry(460_000_000, "DMR", "Voice", Map.of("DCC", "DCC:1")),
            entry(155_000_000, "Analog FM", "Voice", Map.of()),
            entry(157_000_000, null, null, Map.of()),
            entry(158_000_000, "Carrier", null, Map.of()));

        SurveySummary.Node root = SurveySummary.build(entries);

        String expected = """
            Analog FM
              Conventional
                155000
            DMR
              Conventional
                460000
            P25
              Trunked
                WACN BEE00
                  System 3CE
                    Site 1
                      851000
                      852000
                    Site 2
                      853000
                      850500
                      854000
                WACN unknown
                  855000
              Conventional
                856000
            Unidentified
              157000
              158000
            """;

        assertEquals(expected, outline(root, 0));

        SurveySummary.Node p25 = root.children().get(2);
        assertEquals(7, p25.getChannelCount());
        SurveySummary.Node site2 = p25.children().get(0).children().get(0).children().get(0).children().get(1);
        assertEquals("NAC 294", site2.getCodes());
        assertEquals("P25 Phase 1 LSM, P25 Phase 2", site2.getDistinct(SurveyEntry::getProtocol));
        assertEquals(List.of(853_000_000L, 850_500_000L, 854_000_000L),
            site2.getEntries().stream().map(SurveyEntry::getFrequency).collect(Collectors.toList()));
    }

    @Test
    void placesTrunkedChannelsThatLackAControlChannel()
    {
        List<SurveyEntry> entries = List.of(
            entry(851_000_000, "P25 Phase 1 C4FM", "Control", Map.of("WACN", "BEE00", "System", "3CE",
                "Site", "1", "NAC", "293")),
            //Voice channels of other sites of the system, whose control channels the survey didn't find; sites
            //sort by number
            entry(852_000_000, "P25 Phase 1 C4FM", "Voice", Map.of("System", "3CE", "Site", "7", "NAC", "297")),
            entry(852_500_000, "P25 Phase 1 C4FM", "Voice", Map.of("System", "3CE", "Site", "12", "NAC", "29C")),
            //Voice channel of another system with the same site number: it doesn't take this system's WACN
            entry(853_000_000, "P25 Phase 1 C4FM", "Voice", Map.of("System", "111", "Site", "1", "NAC", "293")),
            //Phase 2 channel whose NAC differs: not linked by its access code
            entry(854_000_000, "P25 Phase 2", "Traffic", Map.of("NAC", "999")),
            //DMR control channel: Capacity Plus or Tier III, trunked; the voice repeater's color code alone
            //doesn't make it part of the system
            entry(460_000_000, "DMR", "Control", Map.of("DCC", "DCC:1")),
            entry(461_000_000, "DMR", "Voice", Map.of("DCC", "DCC:1")),
            //EDACS is trunked without a channel type
            entry(866_000_000, "EDACS", null, Map.of("Area", "2", "Site", "5")));

        assertEquals("""
            DMR
              Trunked
                460000
              Conventional
                461000
            EDACS
              Trunked
                Area 2
                  Site 5
                    866000
            P25
              Trunked
                WACN BEE00
                  System 3CE
                    Site 1
                      851000
                    Site 7
                      852000
                    Site 12
                      852500
                WACN unknown
                  System 111
                    Site 1
                      853000
                  System unknown
                    854000
            """, outline(SurveySummary.build(entries), 0));
    }

    /**
     * Test: TETRA carriers group by MCC, MNC and location area; a traffic carrier without the system information takes
     * its area from the carrier with the same colour code and main carrier; a direct mode channel that carries the
     * MCC and MNC isn't trunked.
     */
    @Test
    void groupsTetraByNetworkAndArea()
    {
        List<SurveyEntry> entries = List.of(
            entry(423_487_500, "TETRA", "Control", Map.of("MCC", "302", "MNC", "2013", "Area", "30",
                "Colour Code", "30", "Main Carrier", "423.4875 MHz")),
            entry(423_587_500, "TETRA", "Traffic", Map.of("MCC", "302", "MNC", "2013", "Colour Code", "30",
                "Main Carrier", "423.4875 MHz")),
            entry(423_362_500, "TETRA", "Traffic", Map.of("MCC", "302", "MNC", "2013", "Area", "33",
                "Colour Code", "33", "Main Carrier", "413.1875 MHz")),
            entry(425_000_000, "TETRA DMO", "Direct Mode", Map.of("MCC", "302", "MNC", "2013")));

        assertEquals("""
            TETRA
              Trunked
                MCC 302
                  MNC 2013
                    Area 30
                      423487
                      423587
                    Area 33
                      423362
              Conventional
                425000
            """, outline(SurveySummary.build(entries), 0));
    }

    /**
     * Test: a TETRA carrier on its cell's main carrier frequency is the control channel, and any other is a traffic
     * channel
     */
    @Test
    void tetraControlCarrierIsTheMainCarrier()
    {
        SurveyEntry main = entry(423_488_660, "TETRA", null, Map.of("Main Carrier", "423.4875 MHz"));
        SurveyEntry other = entry(423_587_500, "TETRA", null, Map.of("Main Carrier", "423.4875 MHz"));
        SurveyEntry unknown = entry(423_362_500, "TETRA", null, Map.of());

        assertEquals("Control", SurveyFingerprint.getTrunkedChannelType(main, "Trunked"));
        assertEquals("Traffic", SurveyFingerprint.getTrunkedChannelType(other, "Trunked"));
        assertEquals("Trunked", SurveyFingerprint.getTrunkedChannelType(unknown, "Trunked"));
    }
}
