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

import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.module.survey.SurveyConfiguration;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyManager;
import io.github.dsheirer.module.survey.SurveyModel;
import io.github.dsheirer.module.survey.SurveySignalTools;
import io.github.dsheirer.module.survey.SurveyVoice;
import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.settings.Settings;
import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javafx.application.Platform;
import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javax.imageio.ImageIO;
import javax.sound.sampled.AudioFormat;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Listening to signals of a survey from its spectral display, with the recording of the survey replayed
 */
public class SurveyListeningTest
{
    private static final long CENTER = 460_000_000L;
    private static final float SAMPLE_RATE = 250_000;
    private static final long FIRST = CENTER + 50_000;
    private static final long SECOND = CENTER - 50_000;

    @TempDir
    Path mFolder;

    @BeforeAll
    static void startToolkit() throws Exception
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
        Platform.setImplicitExit(false);
    }

    /**
     * Test: listening continues while other signals are selected, listening to another signal switches to it, any
     * signal's menu, the bar's button and Escape stop it, and closing the display stops it.
     */
    @Test
    void listeningIsIndependentOfTheSelection() throws Exception
    {
        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setSource(SurveyConfiguration.Source.RECORDING);
        configuration.setRecordingPath(writeRecording().toString());
        SurveyModel created = SurveyModel.create(mFolder.resolve("survey"), configuration);
        int first = created.addSignal(FIRST, 12_500, 1_700_000_000_000L, entry -> {}).id();
        int second = created.addSignal(SECOND, 12_500, 1_700_000_000_000L, entry -> {}).id();
        created.save();

        Settings settings = new Settings();
        SurveyManager manager = new SurveyManager(null, settings,
            new SurveyVoice.Context(new AliasModel(), new ChannelMapModel(), settings));
        SurveySignalTools tools = manager.getSignalTools();
        tools.setAudioListener(segment -> segment.decrementConsumerCount());
        manager.open(mFolder.resolve("survey"));

        SurveyView view = onFx(() -> new SurveyView(manager, null));
        SurveySpectralDisplay display = onFx(() -> new SurveySpectralDisplay(manager, view));
        Stage stage = onFx(() -> {
            Stage s = new Stage();
            display.setPrefHeight(300);
            display.setMinHeight(300);
            s.setScene(new Scene(new VBox(display, view), 1200, 760));
            s.show();
            return s;
        });

        try
        {
            waitFor("the recording plays", () -> display.getTuner() != null);
            SurveyListeningBar bar = (SurveyListeningBar)onFx(() -> display.getChildren().stream()
                .filter(SurveyListeningBar.class::isInstance).findFirst().orElseThrow());
            assertFalse(bar.isVisible());
            assertFalse(menuTexts(display, FIRST).contains("Stop Listening"));

            //Listen to the first signal
            fire(display, FIRST, "Listen");
            waitFor("the bar shows", bar::isVisible);
            assertEquals("Listening: 460.050000 MHz", bar.getText());
            assertEquals(first, tools.getListeningId(manager.getModel()));
            waitFor("the row is marked", () -> List.of("460.05000").equals(markedRows(view)));

            //Selecting the other signal keeps listening, and its menu can stop it
            onFx(() -> {
                view.selectEntry(second);
                return null;
            });
            Thread.sleep(500);
            assertEquals(first, tools.getListeningId(manager.getModel()));
            assertTrue(bar.isVisible());
            assertEquals(List.of("460.05000"), onFx(() -> markedRows(view)));
            assertTrue(menuTexts(display, SECOND).containsAll(List.of("Listen", "Stop Listening")));
            assertFalse(menuTexts(display, FIRST).contains("Listen"));
            onFx(() -> {
                display.getSpectralDisplay().getModel().resetZoom();
                return null;
            });
            screenshot(stage);

            //The expanded configuration panel doesn't cover the bar
            onFx(() -> {
                display.getConfigPanel().expandedProperty().set(true);
                return null;
            });
            waitFor("the bar moves aside", () -> display.getConfigPanel().getWidth() > 300 &&
                bar.getBoundsInParent().getMaxX() <= display.getConfigPanel().getLayoutX());

            //Listening to the other signal switches
            fire(display, SECOND, "Listen");
            waitFor("listening switches", () -> tools.getListeningId(manager.getModel()) == second &&
                "Listening: 459.950000 MHz".equals(bar.getText()) && List.of("459.95000").equals(markedRows(view)));

            //The other signal's menu stops it
            fire(display, FIRST, "Stop Listening");
            waitFor("the menu stops", () -> !bar.isVisible() && markedRows(view).isEmpty());
            assertEquals(-1, tools.getListeningId(manager.getModel()));

            //The button stops it
            fire(display, FIRST, "Listen");
            waitFor("the bar shows again", bar::isVisible);
            onFx(() -> {
                bar.getStopButton().fire();
                return null;
            });
            waitFor("the button stops", () -> !bar.isVisible());

            //Escape stops it
            fire(display, FIRST, "Listen");
            waitFor("the bar shows again", bar::isVisible);
            onFx(() -> {
                display.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ESCAPE, false, false, false,
                    false));
                return null;
            });
            waitFor("Escape stops", () -> !bar.isVisible());

            //A signal merged into another while listening is found as the one it was merged into
            SurveyEntry merged = new SurveyEntry();
            merged.setId(99);
            merged.setFrequency(FIRST + 100);
            merged.setBandwidth(12_500);
            assertNull(tools.listen(display.getTuner(), merged));
            assertEquals(first, tools.getListeningId(manager.getModel()));
            waitFor("the merged signal's row is marked", () -> List.of("460.05000").equals(markedRows(view)));
            tools.stopListening();
            waitFor("the row is unmarked", () -> markedRows(view).isEmpty());

            //Closing the display stops it, and unmarks the row
            fire(display, FIRST, "Listen");
            waitFor("the row is marked", () -> !markedRows(view).isEmpty());
            display.dispose();
            assertEquals(-1, tools.getListeningId(manager.getModel()));
            waitFor("the row is unmarked", () -> markedRows(view).isEmpty());
        }
        finally
        {
            display.dispose();
            onFx(() -> {
                stage.close();
                view.dispose();
                return null;
            });
            manager.dispose();
        }
    }

    /**
     * Test: a signal that can't be listened to isn't shown as listened to
     */
    @Test
    void failedListenLeavesNothingListenedTo()
    {
        SurveySignalTools tools = new SurveySignalTools(null, path -> null);
        SurveyEntry entry = new SurveyEntry();
        entry.setFrequency(FIRST);
        assertEquals("Listening isn't available", tools.listen(null, entry));
        assertEquals(-1, tools.getListeningId(null));
    }

    private static List<MenuItem> menu(SurveySpectralDisplay display, long frequency) throws Exception
    {
        return onFx(() -> display.getSurveyLayer().getContextMenuItems(null, frequency).stream()
            .map(Menu.class::cast).flatMap(menu -> menu.getItems().stream()).toList());
    }

    private static List<String> menuTexts(SurveySpectralDisplay display, long frequency) throws Exception
    {
        return menu(display, frequency).stream().map(MenuItem::getText).filter(text -> text != null).toList();
    }

    private static void fire(SurveySpectralDisplay display, long frequency, String text) throws Exception
    {
        //The display is zoomed to the selected signal: show every signal
        onFx(() -> {
            display.getSpectralDisplay().getModel().resetZoom();
            return null;
        });
        MenuItem item = menu(display, frequency).stream().filter(i -> text.equals(i.getText())).findFirst()
            .orElseThrow();
        onFx(() -> {
            assertFalse(item.isDisable());
            item.fire();
            return null;
        });
    }

    /**
     * Frequencies of the table rows with the speaker icon.  JavaFX thread.
     */
    private static List<String> markedRows(SurveyView view)
    {
        return view.lookupAll(".table-cell").stream().filter(TableCell.class::isInstance).map(TableCell.class::cast)
            .filter(cell -> cell.getTableColumn() != null && "frequency".equals(cell.getTableColumn().getId()) &&
                cell.getGraphic() != null).map(cell -> cell.getText()).toList();
    }

    private static void screenshot(Stage stage) throws Exception
    {
        String file = System.getenv("SURVEY_PNG");

        if(file != null)
        {
            //Let the display redraw
            Thread.sleep(500);
            onFx(() -> ImageIO.write(SwingFXUtils.fromFXImage(stage.getScene().snapshot(null), null), "png",
                new File(file)));
        }
    }

    private static <T> T onFx(Callable<T> task) throws Exception
    {
        CompletableFuture<T> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                result.complete(task.call());
            }
            catch(Throwable t)
            {
                result.completeExceptionally(t);
            }
        });
        return result.get(20, TimeUnit.SECONDS);
    }

    private static void waitFor(String what, BooleanSupplier condition) throws Exception
    {
        long limit = System.currentTimeMillis() + 15_000;

        while(!onFx(condition::getAsBoolean))
        {
            assertTrue(System.currentTimeMillis() < limit, "Timed out waiting until " + what);
            Thread.sleep(50);
        }
    }

    /**
     * Recording with a tone on both channels
     */
    private Path writeRecording() throws Exception
    {
        Path file = mFolder.resolve("TUNER_" + CENTER + "_baseband_20231114_221320.wav");
        int frames = 1_000_000;
        float[] samples = new float[frames * 2];

        for(long frequency: new long[]{FIRST, SECOND})
        {
            double step = 2 * Math.PI * (frequency - CENTER + 1_000) / SAMPLE_RATE;

            for(int x = 0; x < frames; x++)
            {
                samples[2 * x] += (float)(0.3 * Math.cos(step * x));
                samples[2 * x + 1] += (float)(0.3 * Math.sin(step * x));
            }
        }

        WaveWriter writer = new WaveWriter(new AudioFormat(SAMPLE_RATE, 16, 2, true, false), file);
        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();
        return file;
    }
}
