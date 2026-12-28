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

import io.github.dsheirer.gui.spectrum.ChannelCardEntry;
import io.github.dsheirer.gui.spectrum.ChannelMenus;
import io.github.dsheirer.gui.spectrum.ConfigurationRow;
import io.github.dsheirer.gui.spectrum.DisplayCursor;
import io.github.dsheirer.gui.spectrum.DisplaySection;
import io.github.dsheirer.gui.spectrum.RenderArea;
import io.github.dsheirer.gui.spectrum.SpectralDisplayLayer;
import io.github.dsheirer.gui.spectrum.SpectralDisplayModel;
import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyModel;
import io.github.dsheirer.module.survey.SurveyResults;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.VPos;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

/**
 * Survey results layer.  Draws each signal of the survey as a translucent band at its frequency and bandwidth, colored
 * by its status, labeled with its protocol and channel type when the labels fit, with a legend of the colors.  The
 * waterfall shows each signal's edges as thin bars of the same color, so the signal itself stays visible.  Signals
 * selected in the survey table are drawn brighter, with an outline.
 *
 * Resting the mouse over a signal lists it in the Channels hover card, and right-clicking it offers to select it in
 * the survey table, copy its frequency or add it to the playlist.
 *
 * Survey changes arrive on the survey's threads: the layer keeps a copy of each signal and asks for a redraw.
 */
public class SurveyLayer extends SpectralDisplayLayer
{
    private static final Font FONT = Font.font(11);
    private static final Font LEGEND_FONT = Font.font(10);
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final DecimalFormat KHZ = new DecimalFormat("0.0");
    private static final double MIN_BAND_WIDTH = 3;
    private static final double MIN_HIT_WIDTH = 10;
    private static final double MIN_LABEL_BAND_WIDTH = 16;
    private static final int MIN_SHORTENED_LETTERS = 2;
    private static final double FILL_OPACITY = 0.16;
    private static final double SELECTED_FILL_OPACITY = 0.32;
    private static final double EDGE_OPACITY = 0.75;
    private static final double WATERFALL_EDGE_OPACITY = 0.6;
    private static final double LEGEND_SWATCH = 8;
    private static final double LEGEND_GAP = 10;
    private static final double LEGEND_MARGIN = 6;
    //Marker of a signal whose channel is extracted: brighter than the unidentified status color
    private static final Color EXTRACTING_COLOR = Color.web("#FF3B30");
    //Outline of the signal listened to: brighter than the identified status color
    static final Color LISTENING_COLOR = Color.web("#39FF14");
    private static final double LISTENING_LINE_WIDTH = 2.5;
    private static final double LISTENING_OUTSET = 2;
    private static final double EXTRACTING_DOT = 7;
    private static final double EXTRACTING_PADDING = 4;

    /**
     * Status colors, chosen to read on the dark and light display themes
     */
    private static final Map<SurveyEntry.Status,Color> STATUS_COLORS = new EnumMap<>(SurveyEntry.Status.class);

    static
    {
        STATUS_COLORS.put(SurveyEntry.Status.DETECTED, Color.web("#9AA4B2"));
        STATUS_COLORS.put(SurveyEntry.Status.ANALYZING, Color.web("#F2B134"));
        STATUS_COLORS.put(SurveyEntry.Status.IDENTIFIED, Color.web("#3FC27A"));
        STATUS_COLORS.put(SurveyEntry.Status.POSSIBLE, Color.web("#3FA7E0"));
        STATUS_COLORS.put(SurveyEntry.Status.UNIDENTIFIED, Color.web("#E0566B"));
    }

    private final Map<Integer,SurveyEntry> mEntries = new ConcurrentHashMap<>();
    private final BooleanProperty mShowLabels = new SimpleBooleanProperty(true);
    private final BooleanProperty mShowLegend = new SimpleBooleanProperty(true);
    private final BooleanProperty mHoverDetails = new SimpleBooleanProperty(true);
    private final Text mMeasure = new Text();
    private final double mTextHeight;
    private final Actions mActions;
    //Menu items for a signal from the display: listening and extracting.  JavaFX thread.
    private Function<SurveyEntry,List<MenuItem>> mSignalMenuItems;
    //What the display is doing with a signal, e.g. extracting its channel, for its hover card, or null
    private volatile Function<SurveyEntry,String> mSignalActivity;
    //Marker of a signal the display is working on, e.g. extracting its channel, or null
    private volatile Function<SurveyEntry,SignalMarker> mSignalMarker;
    //Id of the signal listened to, or -1
    private volatile IntSupplier mListeningId;
    private volatile Set<Integer> mSelectedIds = Collections.emptySet();
    private SurveyModel mModel;

    private final SurveyModel.Listener mModelListener = new SurveyModel.Listener()
    {
        @Override
        public void entryChanged(SurveyEntry entry)
        {
            mEntries.put(entry.getId(), entry);
            requestRender();
        }

        @Override
        public void entryRemoved(int id)
        {
            mEntries.remove(id);
            requestRender();
        }

        @Override
        public void surveyChanged(SurveyResults header)
        {
        }
    };

    /**
     * Constructs an instance
     * @param actions for the context menu, or null for no actions
     */
    public SurveyLayer(Actions actions)
    {
        mActions = actions;
        mMeasure.setFont(FONT);
        mTextHeight = Math.ceil(mMeasure.getLayoutBounds().getHeight());
        mShowLabels.addListener((ob, ov, nv) -> requestRender());
        mShowLegend.addListener((ob, ov, nv) -> requestRender());
    }

    /**
     * Color of a signal status
     */
    public static Color getColor(SurveyEntry.Status status)
    {
        return STATUS_COLORS.getOrDefault(status, STATUS_COLORS.get(SurveyEntry.Status.DETECTED));
    }

    /**
     * Shows the survey's signals, or none.  Any thread.
     * @param model of the survey, or null
     */
    public synchronized void setModel(SurveyModel model)
    {
        if(mModel == model)
        {
            return;
        }

        if(mModel != null)
        {
            mModel.removeListener(mModelListener);
        }

        mModel = model;
        mEntries.clear();

        if(model != null)
        {
            //Listen first, so that no change is missed: a change applied twice just replaces the copy
            model.addListener(mModelListener);

            for(SurveyEntry entry: model.getResults().getEntries())
            {
                mEntries.put(entry.getId(), entry);
            }
        }

        requestRender();
    }

    /**
     * Copy of the survey's signal, or null
     * @param id of the signal
     */
    public SurveyEntry getEntry(int id)
    {
        return mEntries.get(id);
    }

    /**
     * Signals selected in the survey table, drawn brighter.  Any thread.
     * @param ids of the selected entries
     */
    public void setSelectedIds(Set<Integer> ids)
    {
        mSelectedIds = ids != null ? Set.copyOf(ids) : Collections.emptySet();
        requestRender();
    }

    /**
     * Labels each signal with its protocol and channel type when they fit
     */
    public BooleanProperty showLabelsProperty()
    {
        return mShowLabels;
    }

    /**
     * Shows the legend of the status colors
     */
    public BooleanProperty showLegendProperty()
    {
        return mShowLegend;
    }

    /**
     * Shows signal details under the mouse when the labels don't fit
     */
    public BooleanProperty hoverDetailsProperty()
    {
        return mHoverDetails;
    }

    @Override
    public void dispose()
    {
        setModel(null);
    }

    @Override
    public String getConfigurationTitle()
    {
        return "Survey";
    }

    @Override
    public List<ConfigurationRow> getConfigurationRows()
    {
        return List.of(ConfigurationRow.toggle("Labels", mShowLabels),
            ConfigurationRow.toggle("Legend", mShowLegend),
            ConfigurationRow.toggle("Hover Details", mHoverDetails));
    }

    /**
     * Signals that overlap the displayed frequency range, lowest status first so that identified signals draw on top
     */
    private List<SurveyEntry> getVisibleEntries(SpectralDisplayModel model)
    {
        double minimum = model.getDisplayMinFrequency();
        double maximum = model.getDisplayMaxFrequency();
        List<SurveyEntry> entries = new ArrayList<>();

        for(SurveyEntry entry: mEntries.values())
        {
            double half = entry.getBandwidth() / 2.0;

            if(entry.getFrequency() + half >= minimum && entry.getFrequency() - half <= maximum)
            {
                entries.add(entry);
            }
        }

        entries.sort(Comparator.comparingInt((SurveyEntry entry) -> drawOrder(entry.getStatus()))
            .thenComparingLong(SurveyEntry::getFrequency));
        return entries;
    }

    private static int drawOrder(SurveyEntry.Status status)
    {
        return switch(status)
        {
            case DETECTED -> 0;
            case ANALYZING -> 1;
            case UNIDENTIFIED -> 2;
            case POSSIBLE -> 3;
            case IDENTIFIED -> 4;
        };
    }

    @Override
    public void renderSpectrumBackground(GraphicsContext gc, RenderArea area)
    {
        SpectralDisplayModel model = getModel();

        if(model == null || !model.hasSource() || mEntries.isEmpty())
        {
            return;
        }

        Set<Integer> selected = mSelectedIds;

        for(SurveyEntry entry: getVisibleEntries(model))
        {
            Band band = getBand(model, entry, area);
            Color color = getColor(entry.getStatus());
            boolean isSelected = selected.contains(entry.getId());
            gc.setFill(withOpacity(color, isSelected ? SELECTED_FILL_OPACITY : FILL_OPACITY));
            gc.fillRect(band.x(), 0, band.width(), area.plotHeight());
        }
    }

    @Override
    public void renderSpectrumForeground(GraphicsContext gc, RenderArea area)
    {
        SpectralDisplayModel model = getModel();

        if(model == null || !model.hasSource())
        {
            return;
        }

        Set<Integer> selected = mSelectedIds;
        int listeningId = getListeningId();
        Band listeningBand = null;
        SpectralDisplayTheme theme = getSpectralDisplay().getTheme();
        gc.setFont(FONT);
        gc.setTextBaseline(VPos.TOP);
        List<Band> markedBands = new ArrayList<>();
        List<SignalMarker> markers = new ArrayList<>();

        for(SurveyEntry entry: getVisibleEntries(model))
        {
            Band band = getBand(model, entry, area);
            Color color = getColor(entry.getStatus());
            boolean isSelected = selected.contains(entry.getId());
            SignalMarker marker = getMarker(entry);
            boolean extracting = marker != null;

            if(entry.getId() == listeningId)
            {
                listeningBand = band;
            }

            if(extracting)
            {
                markedBands.add(band);
                markers.add(marker);
            }

            //Edges, so that adjacent signals stay apart.  A signal the display is working on has red edges.
            gc.setStroke(extracting ? EXTRACTING_COLOR : withOpacity(color, EDGE_OPACITY));
            gc.setLineWidth(isSelected || extracting ? 2.0 : 1.0);
            double left = Math.floor(band.x()) + 0.5;
            double right = Math.floor(band.x() + band.width()) - 0.5;
            gc.strokeLine(left, 0, left, area.plotHeight());
            gc.strokeLine(right, 0, right, area.plotHeight());

            if(isSelected)
            {
                gc.strokeLine(left, 1, right, 1);
            }

            if(mShowLabels.get() && band.width() >= MIN_LABEL_BAND_WIDTH)
            {
                gc.save();
                gc.beginPath();
                gc.rect(band.x() + 1, 0, Math.max(0, band.width() - 2), area.plotHeight());
                gc.clip();
                gc.setFill(theme.getText());
                double y = 2;

                //Top down, each label cut to the letters that fit the band, e.g. "NXD", and stopping at the
                //first label that can't show a couple of letters, so a line never shows without the ones above it.
                //The hover card lists the signal in full when a label is shortened.
                for(String label: getLabels(entry))
                {
                    String shown = shorten(label, band.width() - 4);

                    if(shown == null)
                    {
                        break;
                    }

                    gc.fillText(shown, band.center() - (measure(shown) / 2.0), y);
                    y += mTextHeight;
                }

                gc.restore();
            }
        }

        if(listeningBand != null)
        {
            //Around the band, so that the selection and extraction edges stay visible
            gc.setStroke(LISTENING_COLOR);
            gc.setLineWidth(LISTENING_LINE_WIDTH);
            gc.strokeRect(listeningBand.x() - LISTENING_OUTSET, LISTENING_LINE_WIDTH / 2.0,
                listeningBand.width() + (LISTENING_OUTSET * 2), area.plotHeight() - LISTENING_LINE_WIDTH);
        }

        //Over every band, so a neighbor doesn't hide them
        for(int index = 0; index < markedBands.size(); index++)
        {
            drawMarkerBadge(gc, area, theme, markedBands.get(index), markers.get(index));
        }

        if(mShowLegend.get())
        {
            drawLegend(gc, area, theme);
        }
    }

    @Override
    public void renderWaterfall(GraphicsContext gc, RenderArea area)
    {
        SpectralDisplayModel model = getModel();

        if(model == null || !model.hasSource() || mEntries.isEmpty())
        {
            return;
        }

        Set<Integer> selected = mSelectedIds;

        for(SurveyEntry entry: getVisibleEntries(model))
        {
            Band band = getBand(model, entry, area);
            boolean isSelected = selected.contains(entry.getId());
            boolean extracting = getMarker(entry) != null;
            gc.setStroke(extracting ? EXTRACTING_COLOR :
                withOpacity(getColor(entry.getStatus()), WATERFALL_EDGE_OPACITY));
            gc.setLineWidth(isSelected || extracting ? 2.0 : 1.0);
            double left = Math.floor(band.x()) + 0.5;
            double right = Math.floor(band.x() + band.width()) - 0.5;
            gc.strokeLine(left, 0, left, area.height());
            gc.strokeLine(right, 0, right, area.height());
        }
    }

    /**
     * Label lines of a signal drawn in its band: its protocol, channel type and status
     */
    private static List<String> getLabels(SurveyEntry entry)
    {
        List<String> labels = new ArrayList<>();
        labels.add(getTitle(entry));

        if(entry.getChannelType() != null && !entry.getChannelType().isBlank())
        {
            labels.add(entry.getChannelType());
        }

        labels.add(entry.getStatus().toString());
        return labels;
    }

    /**
     * Indicates if every label of the signal is drawn in its band
     */
    private boolean labelsFit(SurveyEntry entry, Band band)
    {
        if(!mShowLabels.get() || band.width() < MIN_LABEL_BAND_WIDTH)
        {
            return false;
        }

        for(String label: getLabels(entry))
        {
            if(!fits(label, band))
            {
                return false;
            }
        }

        return true;
    }

    private boolean fits(String label, Band band)
    {
        return measure(label) <= band.width() - 4;
    }

    /**
     * The label, or as much of its start as fits the width, or null when not even MIN_SHORTENED_LETTERS
     * letters fit
     */
    private String shorten(String label, double width)
    {
        if(measure(label) <= width)
        {
            return label;
        }

        for(int length = label.length() - 1; length >= MIN_SHORTENED_LETTERS; length--)
        {
            String shortened = label.substring(0, length).stripTrailing();

            if(measure(shortened) <= width)
            {
                return shortened;
            }
        }

        return null;
    }

    private double measure(String text)
    {
        mMeasure.setText(text);
        return mMeasure.getLayoutBounds().getWidth();
    }

    /**
     * Legend of the status colors along the bottom right of the spectrum, above the frequency axis
     */
    private void drawLegend(GraphicsContext gc, RenderArea area, SpectralDisplayTheme theme)
    {
        gc.setFont(LEGEND_FONT);
        gc.setTextBaseline(VPos.CENTER);
        mMeasure.setFont(LEGEND_FONT);
        double total = 0;
        SurveyEntry.Status[] statuses = SurveyEntry.Status.values();
        double[] widths = new double[statuses.length];

        for(int x = 0; x < statuses.length; x++)
        {
            mMeasure.setText(statuses[x].toString());
            widths[x] = LEGEND_SWATCH + 4 + mMeasure.getLayoutBounds().getWidth();
            total += widths[x] + (x > 0 ? LEGEND_GAP : 0);
        }

        double height = LEGEND_SWATCH + 8;
        double x = area.width() - total - (LEGEND_MARGIN * 3);
        double y = area.plotHeight() - height - LEGEND_MARGIN;

        if(x < LEGEND_MARGIN || y < LEGEND_MARGIN)
        {
            mMeasure.setFont(FONT);
            return;
        }

        gc.setFill(theme.getBackground(0.7));
        gc.fillRoundRect(x - LEGEND_MARGIN, y, total + (LEGEND_MARGIN * 2), height, 6, 6);
        double center = y + (height / 2.0);

        for(int index = 0; index < statuses.length; index++)
        {
            gc.setFill(getColor(statuses[index]));
            gc.fillRect(x, center - (LEGEND_SWATCH / 2.0), LEGEND_SWATCH, LEGEND_SWATCH);
            gc.setFill(theme.getText());
            gc.fillText(statuses[index].toString(), x + LEGEND_SWATCH + 4, center);
            x += widths[index] + LEGEND_GAP;
        }

        mMeasure.setFont(FONT);
    }

    @Override
    public List<ChannelCardEntry> getCardEntries(DisplayCursor cursor, RenderArea area)
    {
        SpectralDisplayModel model = getModel();

        if(!mHoverDetails.get() || model == null || !model.hasSource() || area.width() <= 0)
        {
            return Collections.emptyList();
        }

        List<ChannelCardEntry> entries = new ArrayList<>();

        for(SurveyEntry entry: getEntriesAt(model, area, cursor.x()))
        {
            Band band = getBand(model, entry, area);
            boolean labelsFit = labelsFit(entry, band);
            List<String> details = getDetails(entry);
            Function<SurveyEntry,String> signalActivity = mSignalActivity;
            String activity = signalActivity != null ? signalActivity.apply(entry) : null;

            //A signal being worked on, e.g. extracted, always shows its card, with the activity first
            if(activity != null && !activity.isBlank())
            {
                details.add(0, activity);
            }

            entries.add(new ChannelCardEntry(getTitle(entry), details, ChannelMenus.State.CANDIDATE, null,
                !labelsFit || activity != null));
        }

        return entries;
    }

    @Override
    public List<MenuItem> getContextMenuItems(DisplaySection section, long frequency)
    {
        SpectralDisplayModel model = getModel();
        List<MenuItem> items = new ArrayList<>();

        if(model == null || !model.hasSource())
        {
            return items;
        }

        //The menu gives a frequency: widen narrow signals to the hit width at the current zoom
        double hertzPerPixel = model.getDisplayBandwidth() / Math.max(1, getSpectralDisplay().getWidth());
        double minimumHalf = (MIN_HIT_WIDTH * hertzPerPixel) / 2.0;
        Set<Integer> listed = new HashSet<>();

        for(SurveyEntry entry: getVisibleEntries(model))
        {
            double half = Math.max(entry.getBandwidth() / 2.0, minimumHalf);

            if(Math.abs(frequency - entry.getFrequency()) <= half && listed.add(entry.getId()))
            {
                items.add(createMenuEntry(entry));
            }
        }

        return items;
    }

    @Override
    public String getContextMenuSection()
    {
        return "Survey";
    }

    private Menu createMenuEntry(SurveyEntry entry)
    {
        Menu menu = ChannelMenus.createEntry(getTitle(entry), String.join(" \u00B7 ", getDetails(entry)),
            ChannelMenus.State.CANDIDATE, null);

        if(mSignalMenuItems != null)
        {
            List<MenuItem> signalItems = mSignalMenuItems.apply(entry);

            if(!signalItems.isEmpty())
            {
                menu.getItems().addAll(signalItems);
                menu.getItems().add(new SeparatorMenuItem());
            }
        }

        if(mActions != null)
        {
            menu.getItems().add(ChannelMenus.createItem("Select in Survey Table", ChannelMenus.State.CANDIDATE,
                () -> mActions.selectEntry(entry.getId())));
        }

        menu.getItems().add(ChannelMenus.createItem("Copy Frequency", ChannelMenus.State.CANDIDATE, () -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(MHZ.format(entry.getFrequency() / 1E6));
            Clipboard.getSystemClipboard().setContent(content);
        }));

        if(mActions != null && mActions.canAddToPlaylist())
        {
            menu.getItems().add(ChannelMenus.createItem("Add to Playlist", ChannelMenus.State.CANDIDATE,
                () -> mActions.addToPlaylist(entry)));
        }

        return menu;
    }

    /**
     * Sets the source of the menu items for a signal that act on the display's tuner, e.g. listening, listed first in
     * the signal's menu.  JavaFX thread.
     * @param signalMenuItems for a signal, or null
     */
    public void setSignalMenuItems(Function<SurveyEntry,List<MenuItem>> signalMenuItems)
    {
        mSignalMenuItems = signalMenuItems;
    }

    /**
     * Sets the source of a line that says what the display is doing with a signal, e.g. extracting its channel,
     * shown first in the signal's hover card.  The card is shown for the signal while it has a line.
     * @param signalActivity line for a signal, or null when there's nothing to say.  Called on the render thread.
     */
    public void setSignalActivity(Function<SurveyEntry,String> signalActivity)
    {
        mSignalActivity = signalActivity;
        requestRender();
    }

    /**
     * Marker of a signal the display is working on, drawn on its band: red edges and a blinking badge
     * @param label of the badge, e.g. REC
     * @param start of the work, in milliseconds since the epoch, for the time shown after the label, or 0 for no time
     */
    public record SignalMarker(String label, long start)
    {
    }

    /**
     * Sets the source of the marker of a signal the display is working on, e.g. extracting its channel: red edges and
     * a blinking badge with a label and the time it has run
     * @param signalMarker of a signal, or null when it has none.  Null for no markers.  Called on the render thread.
     */
    public void setSignalMarker(Function<SurveyEntry,SignalMarker> signalMarker)
    {
        mSignalMarker = signalMarker;
        requestRender();
    }

    /**
     * Sets the source of the id of the signal listened to, which is outlined in green
     * @param listeningId that gives the id, or -1 when not listening.  Called on the render thread.
     */
    public void setListeningId(IntSupplier listeningId)
    {
        mListeningId = listeningId;
        requestRender();
    }

    private int getListeningId()
    {
        IntSupplier listeningId = mListeningId;
        return listeningId != null ? listeningId.getAsInt() : -1;
    }

    /**
     * Marker of the signal, or null
     */
    private SignalMarker getMarker(SurveyEntry entry)
    {
        Function<SurveyEntry,SignalMarker> signalMarker = mSignalMarker;
        return signalMarker != null ? signalMarker.apply(entry) : null;
    }

    /**
     * Badge of a signal the display is working on, centered on its band at the bottom of the spectrum, above the
     * legend: a red dot that blinks each second, the marker's label and the time the work has run
     */
    private void drawMarkerBadge(GraphicsContext gc, RenderArea area, SpectralDisplayTheme theme, Band band,
                                 SignalMarker marker)
    {
        long now = System.currentTimeMillis();
        long start = marker.start();
        String text = marker.label();

        if(start > 0)
        {
            long seconds = Math.max(0, (now - start) / 1000);
            text += String.format(" %d:%02d", seconds / 60, seconds % 60);
        }

        double textWidth = measure(text);
        double width = EXTRACTING_PADDING + EXTRACTING_DOT + EXTRACTING_PADDING + textWidth + EXTRACTING_PADDING;
        double height = Math.max(mTextHeight, EXTRACTING_DOT) + 4;
        double legendHeight = mShowLegend.get() ? LEGEND_SWATCH + 8 + LEGEND_MARGIN : 0;
        double y = area.plotHeight() - legendHeight - LEGEND_MARGIN - height;
        double x = Math.max(1, Math.min(area.width() - width - 1, band.center() - (width / 2.0)));

        if(y < 0)
        {
            return;
        }

        gc.setFill(theme.getBackground(0.85));
        gc.fillRoundRect(x, y, width, height, 6, 6);
        gc.setStroke(EXTRACTING_COLOR);
        gc.setLineWidth(1.0);
        gc.strokeRoundRect(Math.floor(x) + 0.5, Math.floor(y) + 0.5, width, height, 6, 6);

        double center = y + (height / 2.0);
        //Blinks each second, so it's clear the extraction is running
        boolean dotOn = (now / 1000) % 2 == 0;
        gc.setFill(dotOn ? EXTRACTING_COLOR : withOpacity(EXTRACTING_COLOR, 0.3));
        gc.fillOval(x + EXTRACTING_PADDING, center - (EXTRACTING_DOT / 2.0), EXTRACTING_DOT, EXTRACTING_DOT);
        gc.setFill(theme.getText());
        gc.setTextBaseline(VPos.CENTER);
        gc.fillText(text, x + EXTRACTING_PADDING + EXTRACTING_DOT + EXTRACTING_PADDING, center);
        gc.setTextBaseline(VPos.TOP);
    }

    /**
     * Signals under the mouse position, the hit area of narrow signals widened so they can be found
     */
    private List<SurveyEntry> getEntriesAt(SpectralDisplayModel model, RenderArea area, double x)
    {
        List<SurveyEntry> entries = new ArrayList<>();

        for(SurveyEntry entry: getVisibleEntries(model))
        {
            Band band = getBand(model, entry, area);
            double hitWidth = Math.max(MIN_HIT_WIDTH, band.width());
            double hitStart = band.center() - (hitWidth / 2.0);

            if(x >= hitStart && x <= hitStart + hitWidth)
            {
                entries.add(entry);
            }
        }

        //Identified signals first
        Collections.reverse(entries);
        return entries;
    }

    /**
     * Title of a signal: its protocol, or that it isn't identified
     */
    static String getTitle(SurveyEntry entry)
    {
        String protocol = entry.getProtocol();

        if(protocol != null && !protocol.isBlank())
        {
            return protocol;
        }

        return entry.getStatus() == SurveyEntry.Status.UNIDENTIFIED ? "Unknown Signal" : "Signal";
    }

    private static List<String> getDetails(SurveyEntry entry)
    {
        List<String> details = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        line.append(MHZ.format(entry.getFrequency() / 1E6)).append(" MHz");

        if(entry.getBandwidth() > 0)
        {
            line.append(" \u00B7 ").append(KHZ.format(entry.getBandwidth() / 1E3)).append(" kHz");
        }

        line.append(" \u00B7 ").append(entry.getStatus());
        details.add(line.toString());

        if(entry.getChannelType() != null && !entry.getChannelType().isBlank())
        {
            details.add(entry.getChannelType());
        }

        String text = entry.getDetailsText();

        if(text != null && !text.isBlank())
        {
            details.add(text);
        }

        return details;
    }

    /**
     * Band screen position, at least a few pixels wide so that narrow signals show at low zoom
     */
    private static Band getBand(SpectralDisplayModel model, SurveyEntry entry, RenderArea area)
    {
        double center = model.getX(entry.getFrequency(), area.width());
        double width = Math.max(MIN_BAND_WIDTH, entry.getBandwidth() / model.getDisplayBandwidth() * area.width());
        return new Band(center - (width / 2.0), width, center);
    }

    private static Color withOpacity(Color color, double opacity)
    {
        return Color.color(color.getRed(), color.getGreen(), color.getBlue(), opacity);
    }

    /**
     * Signal band screen position
     */
    private record Band(double x, double width, double center)
    {
    }

    /**
     * Actions of the survey layer's context menu
     */
    public interface Actions
    {
        /**
         * Selects the signal in the survey table and scrolls to it.  JavaFX thread.
         */
        void selectEntry(int id);

        /**
         * Indicates if signals can be added to the playlist
         */
        boolean canAddToPlaylist();

        /**
         * Adds a channel for the signal to the playlist.  JavaFX thread.
         */
        void addToPlaylist(SurveyEntry entry);
    }
}
