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
package io.github.dsheirer.gui.table;

import io.github.dsheirer.settings.Setting;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import java.util.stream.IntStream;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.event.Event;
import javafx.event.EventType;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Control;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableColumnBase;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableView;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests storing and restoring table column widths, by dragging the column dividers of tables that are showing.
 */
public class TableColumnWidthMonitorTest
{
    private static final String KEY = "test.table";
    private static final double HEIGHT = 200;
    private Preferences mPreferences;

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
        Platform.setImplicitExit(false);
    }

    @BeforeEach
    public void createPreferences()
    {
        mPreferences = Preferences.userRoot().node("sdrtrunk-test/" + UUID.randomUUID());
    }

    @AfterEach
    public void removePreferences() throws BackingStoreException
    {
        mPreferences.removeNode();
    }

    /**
     * Runs the test on the JavaFX application thread.
     */
    private static void onFx(Runnable runnable) throws Exception
    {
        CompletableFuture<Void> result = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                runnable.run();
                result.complete(null);
            }
            catch(Throwable t)
            {
                result.completeExceptionally(t);
            }
        });
        result.get(10, TimeUnit.SECONDS);
    }

    /**
     * Shows a table with 200 pixel columns a, b, and c
     */
    private TableView<String> show(boolean constrained, double width)
    {
        TableView<String> table = new TableView<>();
        table.getItems().addAll("1", "2");

        for(String title: List.of("A", "B", "C"))
        {
            TableColumn<String,String> column = new TableColumn<>(title);
            column.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue()));
            column.setPrefWidth(200);
            table.getColumns().add(column);
        }

        table.setColumnResizePolicy(constrained ? TableView.CONSTRAINED_RESIZE_POLICY_SUBSEQUENT_COLUMNS :
            TableView.UNCONSTRAINED_RESIZE_POLICY);
        TableColumnWidthMonitor.monitor(table, KEY, mPreferences);
        show(table, width);
        return table;
    }

    private static void show(Control table, double width)
    {
        Stage stage = new Stage();
        stage.setScene(new Scene(new Pane(table)));
        stage.show();
        resize(table, width);
    }

    /**
     * Changes the size of the table, as when the user resizes the window
     */
    private static void resize(Control table, double width)
    {
        table.setPrefSize(width, HEIGHT);
        table.getParent().applyCss();
        table.getParent().layout();
        table.getParent().requestLayout();
        table.getParent().layout();
    }

    /**
     * Drags the divider at the right edge of the column with the mouse
     */
    private static void drag(Control table, TableColumnBase<?,?> column, double distance)
    {
        Node divider = table.lookupAll("*").stream()
            .filter(node -> node instanceof Rectangle && node.getProperties().containsValue(column))
            .findFirst().orElseThrow();
        fire(divider, MouseEvent.MOUSE_PRESSED, 0, true);
        fire(divider, MouseEvent.MOUSE_DRAGGED, distance / 2, true);
        fire(divider, MouseEvent.MOUSE_DRAGGED, distance, true);
        fire(divider, MouseEvent.MOUSE_RELEASED, distance, false);
        resize(table, table.getPrefWidth());
    }

    private static void fire(Node node, EventType<MouseEvent> type, double x, boolean down)
    {
        Event.fireEvent(node, new MouseEvent(type, x, 0, x, 0, MouseButton.PRIMARY, 1, false, false, false, false,
            down, false, false, false, false, false, null));
    }

    private static double[] widths(TableView<?> table)
    {
        return table.getColumns().stream().mapToDouble(TableColumn::getWidth).toArray();
    }

    private String[] keys()
    {
        try
        {
            return mPreferences.keys();
        }
        catch(BackingStoreException e)
        {
            throw new IllegalStateException(e);
        }
    }

    @Test
    public void constrainedWidthsAreRestored() throws Exception
    {
        onFx(() -> {
            TableView<String> table = show(true, 700);
            drag(table, table.getColumns().get(0), 90);
            double[] widths = widths(table);
            assertNotEquals(widths[0], widths[1], 50);
            assertEquals(3, keys().length);

            assertArrayEquals(widths, widths(show(true, 700)), 1);
        });
    }

    @Test
    public void constrainedWidthsReturnAfterTheWindowIsResized() throws Exception
    {
        onFx(() -> {
            TableView<String> table = show(true, 700);
            drag(table, table.getColumns().get(0), 90);
            double[] widths = widths(table);

            for(double width: new double[]{400, 1100, 300, 700})
            {
                resize(table, width);
            }

            assertArrayEquals(widths, widths(table), 2);
            assertArrayEquals(widths, widths(show(true, 700)), 1);
        });
    }

    @Test
    public void layoutChangesAreNotStored() throws Exception
    {
        onFx(() -> {
            TableView<String> table = show(true, 700);
            resize(table, 400);
            resize(table, 1000);
            table.getColumns().get(1).setVisible(false);
            resize(table, 900);
            assertEquals(0, keys().length);
        });
    }

    @Test
    public void unconstrainedStoresOnlyTheResizedColumn() throws Exception
    {
        onFx(() -> {
            TableView<String> table = show(false, 700);
            drag(table, table.getColumns().get(1), 60);
            assertArrayEquals(new double[]{200, 260, 200}, widths(table));
            assertArrayEquals(new String[]{KEY + ".column.width.b"}, keys());
            assertArrayEquals(new double[]{200, 260, 200}, widths(show(false, 700)));
        });
    }

    @Test
    public void widthThatJavaFxAutoSizesIsRestored() throws Exception
    {
        onFx(() -> {
            TableView<String> table = show(false, 700);
            drag(table, table.getColumns().get(1), -120);
            assertEquals(80, table.getColumns().get(1).getWidth(), 0.1);
            assertEquals(80, show(false, 700).getColumns().get(1).getWidth(), 0.1);
        });
    }

    @Test
    public void treeTableWidthsAreRestored() throws Exception
    {
        onFx(() -> {
            String key = "test.tree." + UUID.randomUUID();
            TreeTableView<String> table = showTree(key);
            drag(table, table.getColumns().get(0), 45);
            assertEquals(195, table.getColumns().get(0).getWidth());
            assertEquals(195, Setting.TABLE_COLUMN_WIDTH.getNode().getDouble(key + ".column.width.system.channel", 0));
            assertEquals(195, showTree(key).getColumns().get(0).getWidth());
        });
    }

    private static TreeTableView<String> showTree(String key)
    {
        TreeTableView<String> table = new TreeTableView<>(new TreeItem<>("root"));
        TreeTableColumn<String,String> column = new TreeTableColumn<>("System / Channel");
        column.setPrefWidth(150);
        table.getColumns().add(column);
        TableColumnWidthMonitor.monitor(table, key);
        show(table, 500);
        return table;
    }

    @Test
    public void columnsNeedUniqueNames() throws Exception
    {
        onFx(() -> {
            TableView<String> table = new TableView<>();
            IntStream.range(0, 2).forEach(x -> table.getColumns().add(new TableColumn<>("Alias")));
            assertThrows(IllegalArgumentException.class,
                () -> TableColumnWidthMonitor.monitor(table, KEY, mPreferences));
        });
    }
}
