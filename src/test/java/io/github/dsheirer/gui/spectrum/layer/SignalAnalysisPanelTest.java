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

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Signal analysis panel
 */
public class SignalAnalysisPanelTest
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

    private static AnalysisSnapshot snapshot(AnalysisState state)
    {
        return new AnalysisSnapshot(state, 10_000, 250, 22_000, 18, List.of(new CandidateResult("TETRA",
            CandidateGroup.PROTOCOL, 1.0, 400, 0, null, null)), List.of(), null, 460_050_000);
    }

    private static <T> T onFx(Callable<T> task) throws Exception
    {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                result.complete(task.call());
            }
            catch(Exception e)
            {
                result.completeExceptionally(e);
            }
        });
        return result.get(10, TimeUnit.SECONDS);
    }

    /**
     * Indicates if the button and its row are shown
     */
    private static boolean shown(Button button)
    {
        return button.isVisible() && button.getParent().isVisible() && button.getParent().isManaged();
    }

    private static Button find(Parent parent, String text)
    {
        for(Node node: parent.getChildrenUnmodifiable())
        {
            if(node instanceof Button button && text.equals(button.getText()))
            {
                return button;
            }

            if(node instanceof Parent child)
            {
                Button found = find(child, text);

                if(found != null)
                {
                    return found;
                }
            }
        }

        return null;
    }

    /**
     * Test: the result action's button shows once the analysis completes with a result that the action applies to, runs
     * the action with the result, and once it succeeds, stays disabled until the next analysis
     */
    @Test
    public void resultActionRunsOnTheCompletedResult() throws Exception
    {
        List<AnalysisSnapshot> received = new ArrayList<>();
        SignalAnalysisPanel panel = onFx(() -> {
            SignalAnalysisPanel created = new SignalAnalysisPanel();
            created.setResultAction("Add to Survey", "Added to Survey",
                snapshot -> snapshot.snr() > 10 ? "Adds it" : null, snapshot -> received.add(snapshot));
            created.start(460_050_000, 30_000);
            return created;
        });

        Button button = onFx(() -> find(panel, "Add to Survey"));
        assertNotNull(button);
        assertFalse(onFx(() -> shown(button)), "Not before a result");

        onFx(() -> {
            panel.update(snapshot(AnalysisState.ANALYZING));
            return null;
        });
        assertFalse(onFx(() -> shown(button)), "Not while running");

        AnalysisSnapshot complete = snapshot(AnalysisState.COMPLETE);
        onFx(() -> {
            panel.update(complete);
            return null;
        });
        assertTrue(onFx(() -> shown(button)));
        assertEquals("Adds it", onFx(() -> button.getTooltip().getText()));

        onFx(() -> {
            button.fire();
            return null;
        });
        assertEquals(List.of(complete), received);
        assertEquals("Added to Survey", onFx(button::getText));
        assertTrue(onFx(button::isDisabled));

        //A new analysis
        onFx(() -> {
            panel.start(460_050_000, 30_000);
            panel.update(complete);
            return null;
        });
        assertEquals("Add to Survey", onFx(button::getText));
        assertFalse(onFx(button::isDisabled));
    }

    /**
     * Test: the signal's frequency is the channel's frequency plus the offset that the analysis centered it by, or the
     * analyzed frequency's for a snapshot without its channel frequency
     */
    @Test
    public void signalFrequencyIsCentered()
    {
        assertEquals(460_050_250, SignalAnalysisLayer.getSignalFrequency(snapshot(AnalysisState.COMPLETE), 1));
        AnalysisSnapshot noChannel = new AnalysisSnapshot(AnalysisState.COMPLETE, 0, -500, 0, 0, List.of(), List.of(),
            null, 0);
        assertEquals(460_049_500, SignalAnalysisLayer.getSignalFrequency(noChannel, 460_050_000));
    }
}
