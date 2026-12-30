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

import io.github.dsheirer.gui.table.TableColumnWidthMonitor;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveySummary;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeTableCell;
import javafx.scene.control.TreeTableColumn;
import javafx.scene.control.TreeTableRow;
import javafx.scene.control.TreeTableView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.util.Duration;

/**
 * Survey signals organized into systems: by protocol, trunked or conventional, and the trunked channels by WACN,
 * system and site.  Groups start expanded, and keep their expanded state and the selection when the survey changes.
 */
public class SurveySummaryView extends TreeTableView<SurveySummary.Node>
{
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final DecimalFormat DB = new DecimalFormat("0.0");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault());

    private final Set<String> mCollapsed = new HashSet<>();
    private final PauseTransition mRebuildDelay = new PauseTransition(Duration.millis(400));
    private final Function<SurveyEntry,String> mDescription;
    private final Function<SurveyEntry,ContextMenu> mChannelMenu;
    private final Runnable mAddToPlaylist;
    private final SurveyReferenceSupport mReference;
    private Collection<SurveyEntry> mEntries = List.of();
    private boolean mStale;
    private boolean mRebuilding;
    private Runnable mOnRebuilt;

    /**
     * Constructs an instance
     * @param description of a channel, for its tooltip
     * @param channelMenu context menu of a channel
     * @param addToPlaylist adds the selected channels to the playlist, or null
     * @param reference compares the channels with their radio reference listings, or null
     */
    public SurveySummaryView(Function<SurveyEntry,String> description, Function<SurveyEntry,ContextMenu> channelMenu,
                             Runnable addToPlaylist, SurveyReferenceSupport reference)
    {
        mDescription = description;
        mChannelMenu = channelMenu;
        mAddToPlaylist = addToPlaylist;
        mReference = reference;
        setShowRoot(false);
        setPlaceholder(new Label("Start a survey, or open an earlier survey, to see the systems found"));
        getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        setRowFactory(view -> createRow());
        setColumnResizePolicy(TreeTableView.UNCONSTRAINED_RESIZE_POLICY);
        createColumns();
        mRebuildDelay.setOnFinished(event -> rebuild());

        //Rebuild what changed while hidden
        visibleProperty().addListener((observable, wasVisible, isVisible) -> {
            if(isVisible && mStale)
            {
                rebuild();
            }
        });
    }

    /**
     * Shows the survey's entries.  Changes that come quickly are shown together.
     */
    public void setEntries(Collection<SurveyEntry> entries)
    {
        mEntries = entries;
        mStale = true;

        //A survey changes often: rebuild at most every delay, not after the changes stop
        if(isVisible() && mRebuildDelay.getStatus() != javafx.animation.Animation.Status.RUNNING)
        {
            mRebuildDelay.playFromStart();
        }
    }

    /**
     * Channels of the selected rows: a selected group selects every channel under it
     */
    public List<SurveyEntry> getSelectedEntries()
    {
        Set<SurveyEntry> entries = new LinkedHashSet<>();

        for(TreeItem<SurveySummary.Node> item: getSelectionModel().getSelectedItems())
        {
            if(item != null && item.getValue() != null)
            {
                entries.addAll(item.getValue().getEntries());
            }
        }

        return new ArrayList<>(entries);
    }

    /**
     * Channel of the most recently selected row
     * @return channel, or null when no row or a group row is selected
     */
    public SurveyEntry getSelectedEntry()
    {
        TreeItem<SurveySummary.Node> item = getSelectionModel().getSelectedItem();
        return item != null && item.getValue() != null ? item.getValue().entry() : null;
    }

    /**
     * Indicates the tree is being rebuilt: its selection is cleared and then selected again.  Selection changes
     * during a rebuild can be ignored: the rebuilt callback follows them.
     */
    public boolean isRebuilding()
    {
        return mRebuilding;
    }

    /**
     * Sets the callback that runs after each rebuild, once the rows are selected again
     */
    public void setOnRebuilt(Runnable onRebuilt)
    {
        mOnRebuilt = onRebuilt;
    }

    /**
     * Channels of the selected channel rows, without the channels of selected group rows
     */
    public List<SurveyEntry> getSelectedChannels()
    {
        List<SurveyEntry> entries = new ArrayList<>();

        for(TreeItem<SurveySummary.Node> item: getSelectionModel().getSelectedItems())
        {
            if(item != null && item.getValue() != null && item.getValue().entry() != null)
            {
                entries.add(item.getValue().entry());
            }
        }

        return entries;
    }

    /**
     * Rebuilds the tree from the entries
     */
    private void rebuild()
    {
        mRebuildDelay.stop();
        mStale = false;

        Set<String> selected = new HashSet<>();

        for(TreeItem<SurveySummary.Node> item: getSelectionModel().getSelectedItems())
        {
            if(item != null && item.getValue() != null)
            {
                selected.add(item.getValue().key());
            }
        }

        //Keep the rows in view
        int top = -1;

        if(lookup(".virtual-flow") instanceof VirtualFlow<?> flow && flow.getFirstVisibleCell() != null)
        {
            top = flow.getFirstVisibleCell().getIndex();
        }

        TreeItem<SurveySummary.Node> root = createItem(SurveySummary.build(new ArrayList<>(mEntries)));
        root.setExpanded(true);
        mRebuilding = true;

        try
        {
            setRoot(root);

            if(!selected.isEmpty())
            {
                getSelectionModel().clearSelection();
                select(root, selected);
            }
        }
        finally
        {
            mRebuilding = false;
        }

        if(mOnRebuilt != null)
        {
            mOnRebuilt.run();
        }

        if(top > 0)
        {
            scrollTo(top);
        }
    }

    private void select(TreeItem<SurveySummary.Node> item, Set<String> keys)
    {
        for(TreeItem<SurveySummary.Node> child: item.getChildren())
        {
            if(keys.contains(child.getValue().key()))
            {
                getSelectionModel().select(child);
            }

            select(child, keys);
        }
    }

    private TreeItem<SurveySummary.Node> createItem(SurveySummary.Node node)
    {
        TreeItem<SurveySummary.Node> item = new TreeItem<>(node);

        for(SurveySummary.Node child: node.children())
        {
            item.getChildren().add(createItem(child));
        }

        if(!node.children().isEmpty())
        {
            item.setExpanded(!mCollapsed.contains(node.key()));
            item.expandedProperty().addListener((observable, wasExpanded, expanded) -> {
                if(expanded)
                {
                    mCollapsed.remove(node.key());
                }
                else
                {
                    mCollapsed.add(node.key());
                }
            });
        }

        return item;
    }

    /**
     * Expands or collapses the item and every group under it
     */
    private static void setExpanded(TreeItem<SurveySummary.Node> item, boolean expanded)
    {
        if(!item.isLeaf())
        {
            item.setExpanded(expanded);

            for(TreeItem<SurveySummary.Node> child: item.getChildren())
            {
                setExpanded(child, expanded);
            }
        }
    }

    private void createColumns()
    {
        TreeTableColumn<SurveySummary.Node,String> name = column("System / Channel", 260, node -> node.entry() != null ?
            MHZ.format(node.entry().getFrequency() / 1E6) + " MHz" : node.label());
        getColumns().add(name);
        setTreeColumn(name);
        getColumns().add(column("Channels", 70, node -> node.entry() != null ? "" :
            String.valueOf(node.getChannelCount())));
        getColumns().add(column("Protocol", 160, node -> node.entry() != null ? node.entry().getProtocol() :
            node.kind() == SurveySummary.Kind.PROTOCOL ? "" : node.getDistinct(SurveyEntry::getProtocol)));
        getColumns().add(column("Vendors", 120, node -> node.entry() != null ? node.entry().getVendors() :
            node.getDistinct(SurveyEntry::getVendors)));
        getColumns().add(column("Channel Type", 95, node -> node.entry() != null ? node.entry().getChannelType() :
            ""));
        TreeTableColumn<SurveySummary.Node,String> details = column("Details", 340, node -> node.entry() != null ?
            node.entry().getDetailsText() : node.kind() == SurveySummary.Kind.LEVEL ? node.getCodes() : "");
        details.setCellFactory(column -> new TreeTableCell<>()
        {
            @Override
            protected void updateItem(String item, boolean empty)
            {
                super.updateItem(item, empty);
                SurveySummary.Node node = empty || getTableRow() == null ? null : getTableRow().getItem();
                setText(empty ? null : item);
                setTooltip(node != null && node.entry() != null ? new Tooltip(mDescription.apply(node.entry())) :
                    null);
            }
        });
        getColumns().add(details);

        if(mReference != null)
        {
            TreeTableColumn<SurveySummary.Node,SurveySummary.Node> reference = new TreeTableColumn<>("Radio Reference");
            reference.setPrefWidth(130);
            reference.setCellValueFactory(cdf -> new ReadOnlyObjectWrapper<>(cdf.getValue() != null ?
                cdf.getValue().getValue() : null));
            reference.setCellFactory(column -> new TreeTableCell<>()
            {
                @Override
                protected void updateItem(SurveySummary.Node node, boolean empty)
                {
                    super.updateItem(node, empty);
                    setText(null);
                    setGraphic(empty || node == null ? null : node.entry() != null ?
                        mReference.createGraphic(node.entry()) : mReference.createGroupGraphic(node.getEntries()));
                }
            });
            getColumns().add(reference);
        }

        getColumns().add(column("Status", 85, node -> node.entry() != null ? node.entry().getStatus().toString() :
            ""));
        getColumns().add(column("Peak SNR (dB)", 105, node -> {
            double snr = Double.NaN;

            for(SurveyEntry entry: node.getEntries())
            {
                if(!Double.isNaN(entry.getPeakSnrDb()) && (Double.isNaN(snr) || entry.getPeakSnrDb() > snr))
                {
                    snr = entry.getPeakSnrDb();
                }
            }

            return Double.isNaN(snr) ? "" : DB.format(snr);
        }));
        getColumns().add(column("Last Seen", 140, node -> {
            long last = 0;

            for(SurveyEntry entry: node.getEntries())
            {
                last = Math.max(last, entry.getLastSeen());
            }

            return last > 0 ? TIME.format(Instant.ofEpochMilli(last)) : "";
        }));

        for(TreeTableColumn<SurveySummary.Node,?> column: getColumns())
        {
            column.setSortable(false);
        }

        TableColumnWidthMonitor.monitor(this, "survey.summary");
    }

    private static TreeTableColumn<SurveySummary.Node,String> column(String title, double width,
                                                                     Function<SurveySummary.Node,String> value)
    {
        TreeTableColumn<SurveySummary.Node,String> column = new TreeTableColumn<>(title);
        column.setPrefWidth(width);
        column.setCellValueFactory(cdf -> new ReadOnlyObjectWrapper<>(cdf.getValue() != null &&
            cdf.getValue().getValue() != null ? value.apply(cdf.getValue().getValue()) : null));
        return column;
    }

    private TreeTableRow<SurveySummary.Node> createRow()
    {
        TreeTableRow<SurveySummary.Node> row = new TreeTableRow<>()
        {
            @Override
            protected void updateItem(SurveySummary.Node node, boolean empty)
            {
                super.updateItem(node, empty);
                //Groups stand out from their channels
                setStyle(!empty && node != null && node.entry() == null ? "-fx-font-weight: bold;" : "");
            }
        };

        row.setOnContextMenuRequested(event -> {
            if(row.isEmpty() || row.getItem() == null)
            {
                return;
            }

            if(!getSelectionModel().isSelected(row.getIndex()))
            {
                getSelectionModel().clearAndSelect(row.getIndex());
            }

            ContextMenu menu;

            if(row.getItem().entry() != null)
            {
                menu = mChannelMenu.apply(row.getItem().entry());
            }
            else
            {
                TreeItem<SurveySummary.Node> item = row.getTreeItem();
                MenuItem expand = new MenuItem("Expand All");
                expand.setOnAction(e -> setExpanded(item, true));
                MenuItem collapse = new MenuItem("Collapse All");
                collapse.setOnAction(e -> setExpanded(item, false));
                MenuItem playlist = new MenuItem("Add Selected to Playlist");
                playlist.setDisable(mAddToPlaylist == null);
                playlist.setOnAction(e -> mAddToPlaylist.run());
                menu = new ContextMenu(expand, collapse, new SeparatorMenuItem(), playlist);
            }

            menu.show(row, event.getScreenX(), event.getScreenY());
            event.consume();
        });

        return row;
    }
}
