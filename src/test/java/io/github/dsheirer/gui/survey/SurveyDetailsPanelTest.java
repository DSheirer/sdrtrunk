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

package io.github.dsheirer.gui.survey;

import io.github.dsheirer.module.analyze.OpcodeCount;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyRecording;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Survey details panel
 */
public class SurveyDetailsPanelTest
{
    @BeforeAll
    public static void startToolkit() throws Exception
    {
        //Run without a display
        System.setProperty("glass.platform", "Headless");
        System.setProperty("prism.order", "sw");
        CompletableFuture<Void> started = new CompletableFuture<>();

        try
        {
            Platform.startup(() -> started.complete(null));
        }
        catch(IllegalStateException e)
        {
            started.complete(null); //Already started
        }

        started.get(10, TimeUnit.SECONDS);
    }

    @Test
    public void copiesEverythingShown() throws Exception
    {
        SurveyEntry entry = new SurveyEntry();
        entry.setId(7);
        entry.setFrequency(851_012_500);
        entry.setProtocol("APCO-25 Phase 1");
        entry.setStatus(SurveyEntry.Status.IDENTIFIED);
        entry.setConfidence(0.9);
        entry.setChannelType("Control");
        entry.setVendors("Motorola");
        entry.setPeakSnrDb(23.4);
        entry.setBandwidth(12_500);
        entry.setFirstSeen(1_700_000_000_000L);
        entry.setLastSeen(1_700_000_600_000L);
        entry.setObservations(5);
        entry.setAnalyses(2);
        Map<String,String> details = new LinkedHashMap<>();
        details.put("WACN", "BEE00");
        entry.setDetails(details);
        entry.setSignaling(List.of("NAC 293"));
        entry.setHeuristics(List.of("Symbol rate 4800"));
        entry.setRecordings(List.of(new SurveyRecording(SurveyRecording.Type.values()[0], "signals/851.wav",
            1_700_000_100_000L, 10_000, 1000)));
        entry.setOpcodes(List.of(new OpcodeCount("LC", "MOTOROLA", 0x90, 0x05, OpcodeCount.UNKNOWN, 8),
            new OpcodeCount("LC", "MOTOROLA", 0x90, 0x17, "MOTOROLA_TALKER_ALIAS_DATA_BLOCK", 14)));

        CompletableFuture<String> copied = new CompletableFuture<>();

        Platform.runLater(() -> {
            try
            {
                SurveyDetailsPanel panel = new SurveyDetailsPanel(new SurveyReferenceSupport(null, () -> {}), "");
                panel.show(entry);
                copied.complete(panel.getCopyText());
            }
            catch(Throwable t)
            {
                copied.completeExceptionally(t);
            }
        });

        String text = copied.get(10, TimeUnit.SECONDS);

        for(String expected: List.of("851.01250 MHz - APCO-25 Phase 1", "Signal", "  Status: Identified",
            "  Confidence: 90%", "  Channel Type: Control", "  Vendors: Motorola", "  Peak SNR: 23.4 dB",
            "  Bandwidth: 12.5 kHz", "  First Seen: ", "  Last Seen: ", "  Dwells: 5", "Details", "  WACN: BEE00",
            "Signaling", "  \u2022 NAC 293", "Heuristics", "  \u2022 Symbol rate 4800", "Recordings",
            "  signals/851.wav", "Opcode Inventory", "  Vendor\tOpcode\tName\tCount",
            "  MOTOROLA (90)\tLC 05\tUnknown\t8", "  MOTOROLA (90)\tLC 17\tMOTOROLA TALKER ALIAS DATA BLOCK\t14"))
        {
            assertTrue(text.contains(expected), "Missing [" + expected + "] in:\n" + text);
        }
    }

    /**
     * Test: a signal whose inventory saw no opcodes shows the empty table; a signal without an inventory doesn't
     */
    @Test
    public void emptyInventoryShowsAnEmptyTable() throws Exception
    {
        SurveyEntry inventoried = new SurveyEntry();
        inventoried.setFrequency(851_012_500);
        inventoried.setOpcodeInventory(true);
        SurveyEntry plain = new SurveyEntry();
        plain.setFrequency(851_012_500);
        CompletableFuture<List<String>> copied = new CompletableFuture<>();

        Platform.runLater(() -> {
            try
            {
                SurveyDetailsPanel panel = new SurveyDetailsPanel(new SurveyReferenceSupport(null, () -> {}), "");
                panel.show(inventoried);
                String first = panel.getCopyText();
                panel.show(plain);
                copied.complete(List.of(first, panel.getCopyText()));
            }
            catch(Throwable t)
            {
                copied.completeExceptionally(t);
            }
        });

        List<String> texts = copied.get(10, TimeUnit.SECONDS);
        assertTrue(texts.get(0).contains("Opcode Inventory\n  Vendor\tOpcode\tName\tCount"), texts.get(0));
        assertTrue(!texts.get(1).contains("Opcode Inventory"), texts.get(1));
    }
}
