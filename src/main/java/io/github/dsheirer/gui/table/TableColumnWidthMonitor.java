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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.prefs.Preferences;
import javafx.scene.Node;
import javafx.scene.control.Control;
import javafx.scene.control.TableColumnBase;
import javafx.scene.control.TableView;
import javafx.scene.control.TreeTableView;
import javafx.scene.control.skin.TableHeaderRow;
import javafx.scene.input.MouseEvent;

/**
 * Stores and restores the column widths of a JavaFX table or tree table across application sessions.
 *
 * Widths are stored only when the user resizes a column with the mouse.  The table also changes the column widths
 * itself, when the table is resized, a scroll bar appears or a column is sized to fit its content, and storing those
 * widths would replace the widths that the user chose.
 *
 * The preferred width of each resized column is also updated, since a table with a constrained resize policy moves the
 * columns back toward their preferred widths each time that the size of the table changes.
 *
 * Each column is identified by its ID, or by its header text when it doesn't have an ID.
 *
 * Use this class only on the JavaFX application thread.
 */
public class TableColumnWidthMonitor
{
    /**
     * JavaFX sizes a column with exactly this preferred width to fit its content when the column is first shown.
     */
    private static final double AUTO_SIZE_WIDTH = 80.0;
    private static final double AUTO_SIZE_WIDTH_SUBSTITUTE = 79.99;
    private static final double MINIMUM_CHANGE = 0.5;

    private final String mKey;
    private final Preferences mPreferences;
    private final BooleanSupplier mConstrained;
    private final Map<TableColumnBase<?,?>,String> mColumnIds = new HashMap<>();
    private final Map<TableColumnBase<?,?>,Double> mPressedWidths = new HashMap<>();

    /**
     * Constructs an instance and applies the stored column widths
     * @param table to monitor
     * @param columns of the table
     * @param constrained indicates if the table fits the columns to the width of the table
     * @param key that uniquely identifies the table
     * @param preferences node for storing the widths
     */
    private TableColumnWidthMonitor(Control table, List<? extends TableColumnBase<?,?>> columns,
                                    BooleanSupplier constrained, String key, Preferences preferences)
    {
        mKey = key;
        mPreferences = preferences;
        mConstrained = constrained;
        Set<String> ids = new HashSet<>();

        for(TableColumnBase<?,?> column: columns)
        {
            String id = getColumnId(column);

            if(id.isEmpty() || !ids.add(id))
            {
                throw new IllegalArgumentException("Each table column needs a unique ID or header text - table [" +
                    key + "] column [" + column.getText() + "] has ID [" + id + "]");
            }

            mColumnIds.put(column, id);
            double width = mPreferences.getDouble(getWidthKey(id), Double.NaN);

            if(!Double.isNaN(width) && width > 0)
            {
                setPreferredWidth(column, width);
            }
        }

        table.addEventFilter(MouseEvent.MOUSE_PRESSED, this::mousePressed);
        table.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> mouseReleased());
    }

    /**
     * Restores the column widths of the table and stores them when the user changes them.  Use this once, after the
     * columns are added to the table.
     * @param table to monitor
     * @param key that uniquely identifies the table, used as the prefix for its stored settings
     */
    public static void monitor(TableView<?> table, String key)
    {
        monitor(table, key, Setting.TABLE_COLUMN_WIDTH.getNode());
    }

    /**
     * Restores the column widths of the tree table and stores them when the user changes them.  Use this once, after
     * the columns are added to the table.
     * @param table to monitor
     * @param key that uniquely identifies the table, used as the prefix for its stored settings
     */
    public static void monitor(TreeTableView<?> table, String key)
    {
        new TableColumnWidthMonitor(table, table.getColumns(),
            () -> table.getColumnResizePolicy() != TreeTableView.UNCONSTRAINED_RESIZE_POLICY, key,
            Setting.TABLE_COLUMN_WIDTH.getNode());
    }

    /**
     * Restores and stores the column widths of the table, using the preferences node.
     */
    static void monitor(TableView<?> table, String key, Preferences preferences)
    {
        new TableColumnWidthMonitor(table, table.getColumns(),
            () -> table.getColumnResizePolicy() != TableView.UNCONSTRAINED_RESIZE_POLICY, key, preferences);
    }

    /**
     * Remembers the column widths when the user presses the mouse on the table header, which is the start of a column
     * resize, or a double click on a column divider to fit the column to its content.
     */
    private void mousePressed(MouseEvent event)
    {
        mPressedWidths.clear();

        if(isHeader(event))
        {
            for(TableColumnBase<?,?> column: mColumnIds.keySet())
            {
                if(column.isVisible())
                {
                    mPressedWidths.put(column, column.getWidth());
                }
            }
        }
    }

    /**
     * Stores the column widths when the user resized a column since pressing the mouse on the table header.
     */
    private void mouseReleased()
    {
        Map<TableColumnBase<?,?>,Double> pressedWidths = Map.copyOf(mPressedWidths);
        mPressedWidths.clear();

        if(pressedWidths.entrySet().stream().noneMatch(entry -> isChanged(entry.getKey(), entry.getValue())))
        {
            return;
        }

        //The widths of a constrained table depend on each other, so keep all of them.  Otherwise, keep only the changed
        //columns so that the others still use the default width.
        boolean constrained = mConstrained.getAsBoolean();

        //Get the widths first, since setting a preferred width can change the layout
        Map<TableColumnBase<?,?>,Double> widths = new HashMap<>();
        pressedWidths.forEach((column, pressedWidth) -> {
            if(column.isVisible() && column.getWidth() > 0 && (constrained || isChanged(column, pressedWidth)))
            {
                widths.put(column, column.getWidth());
            }
        });

        widths.forEach((column, width) -> {
            setPreferredWidth(column, width);
            mPreferences.putDouble(getWidthKey(mColumnIds.get(column)), width);
        });
    }

    private static boolean isChanged(TableColumnBase<?,?> column, double width)
    {
        return Math.abs(column.getWidth() - width) >= MINIMUM_CHANGE;
    }

    /**
     * Sets the preferred width, avoiding the width that JavaFX replaces with a width that fits the content.
     */
    private static void setPreferredWidth(TableColumnBase<?,?> column, double width)
    {
        column.setPrefWidth(width == AUTO_SIZE_WIDTH ? AUTO_SIZE_WIDTH_SUBSTITUTE : width);
    }

    /**
     * Indicates if the target of the mouse event is in the table header
     */
    private static boolean isHeader(MouseEvent event)
    {
        Node node = event.getTarget() instanceof Node target ? target : null;

        while(node != null)
        {
            if(node instanceof TableHeaderRow)
            {
                return true;
            }

            node = node.getParent();
        }

        return false;
    }

    /**
     * ID of the column, or the header text in lower case with each group of other characters replaced by a period.
     */
    private static String getColumnId(TableColumnBase<?,?> column)
    {
        if(column.getId() != null && !column.getId().isEmpty())
        {
            return column.getId();
        }

        String text = column.getText() != null ? column.getText() : "";
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", ".").replaceAll("^\\.|\\.$", "");
    }

    private String getWidthKey(String columnId)
    {
        return Setting.TABLE_COLUMN_WIDTH.getKey(mKey, columnId);
    }
}
