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
import io.github.dsheirer.gui.playlist.radioreference.RadioReferencePlaylistActions;
import io.github.dsheirer.gui.spectrum.DisplaySection;
import io.github.dsheirer.gui.spectrum.RenderArea;
import io.github.dsheirer.gui.spectrum.SpectralDisplayLayer;
import io.github.dsheirer.gui.spectrum.SpectralDisplayModel;
import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.module.analyze.AnalysisChannel;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.util.ThreadPool;
import java.text.DecimalFormat;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.value.ChangeListener;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;

/**
 * Signal analysis (omni-decoder) on the tuner's spectral display.  A right-click on the spectrum or waterfall offers
 * to analyze the signal at that frequency: the layer starts a live analysis of a channel from the displayed tuner, marks
 * the analyzed signal on the display, and shows the analysis panel beside it, on the side with room for it.  One
 * analysis runs at a time: analyzing another frequency ends the current one.
 */
public class SignalAnalysisLayer extends SpectralDisplayLayer
{
    private static final DecimalFormat FREQUENCY_FORMAT = new DecimalFormat("0.00000");
    /**
     * Width marked before the analysis measures the signal's bandwidth
     */
    private static final double DEFAULT_BANDWIDTH = 12500.0;
    private static final double PANEL_GAP = 12;
    private static final double PANEL_MARGIN = 6;

    private final SignalAnalysisPanel mPanel = new SignalAnalysisPanel();
    private final Pane mOverlay = new Pane(mPanel);
    private final AtomicReference<AnalysisSnapshot> mPendingSnapshot = new AtomicReference<>();
    private final ChangeListener<SpectralDisplayTheme> mThemeListener = (ob, ov, nv) -> mPanel.setTheme(nv);
    private Supplier<Tuner> mTunerSupplier;
    private RadioReferencePlaylistActions mPlaylistActions;
    private boolean mAllowReservedTuner;
    private BiConsumer<Tuner,Long> mStartListener;
    //Read on other threads by stopOn()
    private volatile LiveSignalAnalysis mAnalysis;
    private volatile Tuner mAnalysisTuner;
    private AnalysisSnapshot mSnapshot;
    private long mFrequency;
    private long mGeneration;
    private boolean mOpen;

    /**
     * Constructs an instance
     */
    public SignalAnalysisLayer()
    {
        mOverlay.setPickOnBounds(false);
        mPanel.maxHeightProperty().bind(mOverlay.heightProperty().subtract(2 * PANEL_MARGIN));
        mPanel.setActions(this::stop, this::restart, this::close, null);
    }

    /**
     * Sets the playlist actions that the panel's Play Now button adds the identified protocol's channel with, or null
     * for a display that has no playlist
     */
    public void setPlaylistActions(RadioReferencePlaylistActions playlistActions)
    {
        mPlaylistActions = playlistActions;
        mPanel.setActions(this::stop, this::restart, this::close, playlistActions != null ? this::play : null);
    }

    /**
     * Sets the supplier of the tuner to analyze signals on, the tuner shown in the display
     */
    public void setTunerSupplier(Supplier<Tuner> tunerSupplier)
    {
        mTunerSupplier = tunerSupplier;
    }

    /**
     * Allows analyzing a reserved tuner, for a display of the reservation holder, e.g. the survey's own display.  The
     * holder must call stopOn() before it retunes the tuner, since a tuner can't move with a channel in use.
     */
    public void setAllowReservedTuner(boolean allow)
    {
        mAllowReservedTuner = allow;
    }

    /**
     * Ends the analysis when it's on the tuner, keeping its results showing, e.g. before the tuner's holder retunes it.
     * The analysis has released its channel when this returns.  Safe to call from any thread.
     */
    public void stopOn(Tuner tuner)
    {
        LiveSignalAnalysis analysis = mAnalysis;

        if(analysis != null && tuner != null && mAnalysisTuner == tuner)
        {
            analysis.stop();
        }
    }

    /**
     * Sets an action on a completed analysis's result, a button in the panel, e.g. adding the signal to a survey: see
     * SignalAnalysisPanel.setResultAction()
     */
    public void setResultAction(String text, String doneText, Function<AnalysisSnapshot,String> description,
                                Predicate<AnalysisSnapshot> action)
    {
        mPanel.setResultAction(text, doneText, description, action);
    }

    /**
     * Center frequency of the analyzed signal: the frequency analyzed plus the offset that the analysis centered the
     * signal by
     */
    public static long getSignalFrequency(AnalysisSnapshot snapshot, long analyzedFrequency)
    {
        long channel = snapshot != null && snapshot.channelFrequency() > 0 ? snapshot.channelFrequency() :
            analyzedFrequency;
        return Math.round(channel + (snapshot != null ? snapshot.centerOffset() : 0.0));
    }

    /**
     * Sets the listener told the tuner and frequency of each analysis as it starts, on the JavaFX application thread
     */
    public void setStartListener(BiConsumer<Tuner,Long> listener)
    {
        mStartListener = listener;
    }

    /**
     * Frequency analyzed by the current or latest analysis
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * Tuner of the current analysis, or null
     */
    public Tuner getAnalysisTuner()
    {
        return mAnalysisTuner;
    }

    /**
     * Analysis duration in seconds
     */
    public IntegerProperty durationSecondsProperty()
    {
        return mPanel.durationSecondsProperty();
    }

    /**
     * Whether the panel lists the candidates without evidence
     */
    public BooleanProperty showAllProperty()
    {
        return mPanel.showAllProperty();
    }

    @Override
    protected void attached()
    {
        getSpectralDisplay().themeProperty().addListener(mThemeListener);
        mPanel.setTheme(getSpectralDisplay().getTheme());
    }

    @Override
    protected void detached()
    {
        close();
        getSpectralDisplay().themeProperty().removeListener(mThemeListener);
    }

    @Override
    public String getConfigurationTitle()
    {
        return null;
    }

    @Override
    public List<MenuItem> getContextMenuItems(DisplaySection section, long frequency)
    {
        Tuner tuner = mTunerSupplier != null ? mTunerSupplier.get() : null;

        if(tuner == null || frequency <= 0)
        {
            return List.of();
        }

        MenuItem analyze = new MenuItem("Analyze Signal at " + FREQUENCY_FORMAT.format(frequency / 1E6) + " MHz");
        analyze.setOnAction(e -> analyze(frequency));

        //A reserved tuner's holder (e.g. a survey) controls its channels and retunes it
        if(tuner.isReserved() && !mAllowReservedTuner)
        {
            analyze.setText(analyze.getText() + " (tuner reserved by " + tuner.getReservation() + ")");
            analyze.setDisable(true);
        }
        //The holder's display analyzes only a channel that fits the tuner's usable band, since a channel that
        //doesn't would retune the tuner away from where its holder tuned it
        else if(tuner.isReserved() && !fitsUsableBand(tuner, frequency))
        {
            analyze.setText(analyze.getText() + " (outside the tuner's usable band)");
            analyze.setDisable(true);
        }

        return List.of(analyze);
    }

    /**
     * Indicates if an analysis channel at the frequency fits within the tuner's usable bandwidth at its current center
     * frequency, so that obtaining it doesn't retune the tuner
     */
    public static boolean fitsUsableBand(Tuner tuner, long frequency)
    {
        long center = tuner.getTunerController().getFrequency();
        long half = tuner.getTunerController().getUsableBandwidth() / 2;
        long channelHalf = LiveSignalAnalysis.CHANNEL_BANDWIDTH / 2;
        return frequency - channelHalf >= center - half && frequency + channelHalf <= center + half;
    }

    /**
     * Starts analyzing the frequency, ending any current analysis.  Call on the JavaFX application thread.
     */
    public void analyze(long frequency)
    {
        Tuner tuner = mTunerSupplier != null ? mTunerSupplier.get() : null;

        if(tuner == null)
        {
            return;
        }

        endAnalysis();
        long generation = ++mGeneration;
        long durationMillis = mPanel.durationSecondsProperty().get() * 1000L;
        mFrequency = frequency;
        mSnapshot = null;
        mOpen = true;
        mPanel.start(frequency, durationMillis);
        getSpectralDisplay().addDisplayOverlay(mOverlay);

        LiveSignalAnalysis analysis = new LiveSignalAnalysis(tuner, frequency, durationMillis,
            snapshot -> receive(generation, snapshot));
        mAnalysisTuner = tuner;

        if(mStartListener != null)
        {
            mStartListener.accept(tuner, frequency);
        }

        mAnalysis = analysis;

        //Obtaining a channel can retune the tuner, so it's off the JavaFX thread
        ThreadPool.CACHED.execute(analysis::start);
        requestRender();
    }

    /**
     * Restarts the analysis of the current frequency
     */
    private void restart()
    {
        if(mOpen)
        {
            analyze(mFrequency);
        }
    }

    /**
     * Ends the current analysis early, keeping its results showing
     */
    private void stop()
    {
        LiveSignalAnalysis analysis = mAnalysis;

        if(analysis != null)
        {
            ThreadPool.CACHED.execute(analysis::stop);
        }
    }

    /**
     * Closes the analysis, which releases its tuner channel, then adds a playlist channel for the identified protocol
     * and starts it, or starts the playlist's channel for the frequency and protocol when it has one
     */
    private void play()
    {
        Channel channel = AnalysisChannel.create(mSnapshot);
        RadioReferencePlaylistActions actions = mPlaylistActions;
        close();

        if(channel != null && actions != null)
        {
            actions.addChannel(channel, true, this::showError);
        }
    }

    /**
     * Shows an error alert over the display.  Can be called from any thread.
     */
    private void showError(String message)
    {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
            alert.setTitle("Signal Analysis");
            alert.setHeaderText("Can't add or start the channel");

            if(getSpectralDisplay() != null && getSpectralDisplay().getScene() != null)
            {
                alert.initOwner(getSpectralDisplay().getScene().getWindow());
            }

            alert.show();
        });
    }

    /**
     * Ends the analysis and closes the panel.  Safe to call from any thread.
     */
    public void close()
    {
        if(!Platform.isFxApplicationThread())
        {
            Platform.runLater(this::close);
            return;
        }

        endAnalysis();
        mGeneration++;
        mOpen = false;
        mSnapshot = null;

        if(getSpectralDisplay() != null)
        {
            getSpectralDisplay().removeDisplayOverlay(mOverlay);
        }

        requestRender();
    }

    /**
     * Stops the current analysis, if any, off the JavaFX thread
     */
    private void endAnalysis()
    {
        LiveSignalAnalysis analysis = mAnalysis;
        mAnalysis = null;
        mAnalysisTuner = null;

        if(analysis != null)
        {
            ThreadPool.CACHED.execute(analysis::stop);
        }
    }

    /**
     * Receives a snapshot on the analysis thread and shows the latest one on the JavaFX thread
     */
    private void receive(long generation, AnalysisSnapshot snapshot)
    {
        if(mPendingSnapshot.getAndSet(snapshot) == null)
        {
            Platform.runLater(() -> {
                AnalysisSnapshot latest = mPendingSnapshot.getAndSet(null);

                if(latest != null && generation == mGeneration && mOpen)
                {
                    mSnapshot = latest;
                    mPanel.update(latest);
                    requestRender();
                }
            });
        }
    }

    /**
     * Center frequency of the analyzed signal: the frequency plus the offset the analyzer centered the signal by
     */
    private double getSignalCenter()
    {
        AnalysisSnapshot snapshot = mSnapshot;
        return mFrequency + (snapshot != null ? snapshot.centerOffset() : 0.0);
    }

    private double getSignalBandwidth()
    {
        AnalysisSnapshot snapshot = mSnapshot;
        return snapshot != null && snapshot.occupiedBandwidth() > 0 ? snapshot.occupiedBandwidth() : DEFAULT_BANDWIDTH;
    }

    @Override
    public void renderSpectrumBackground(GraphicsContext gc, RenderArea area)
    {
        if(!mOpen)
        {
            return;
        }

        SpectralDisplayModel model = getModel();
        SpectralDisplayTheme theme = getSpectralDisplay().getTheme();
        double center = getSignalCenter();
        double half = getSignalBandwidth() / 2.0;
        double left = model.getX(center - half, area.width());
        double right = model.getX(center + half, area.width());
        Color color = theme.getChannelSelected();
        gc.setFill(color.deriveColor(0, 1, 1, 0.16));
        gc.fillRect(left, 0, Math.max(1, right - left), area.plotHeight());
        gc.setStroke(color.deriveColor(0, 1, 1, 0.8));
        gc.setLineWidth(1);
        gc.setLineDashes(4, 3);
        gc.strokeLine(Math.round(left) + 0.5, 0, Math.round(left) + 0.5, area.plotHeight());
        gc.strokeLine(Math.round(right) + 0.5, 0, Math.round(right) + 0.5, area.plotHeight());
        gc.setLineDashes((double[])null);
    }

    @Override
    public void renderSpectrumForeground(GraphicsContext gc, RenderArea area)
    {
        if(mOpen)
        {
            positionPanel(area.width());
        }
    }

    @Override
    public void renderWaterfall(GraphicsContext gc, RenderArea area)
    {
        if(!mOpen)
        {
            return;
        }

        //Also placed here for a display that shows only the waterfall
        positionPanel(area.width());
        SpectralDisplayModel model = getModel();
        double center = getSignalCenter();
        double half = getSignalBandwidth() / 2.0;
        double left = model.getX(center - half, area.width());
        double right = model.getX(center + half, area.width());
        gc.setStroke(getSpectralDisplay().getTheme().getChannelSelected().deriveColor(0, 1, 1, 0.6));
        gc.setLineWidth(1);
        gc.setLineDashes(4, 3);
        gc.strokeLine(Math.round(left) + 0.5, 0, Math.round(left) + 0.5, area.height());
        gc.strokeLine(Math.round(right) + 0.5, 0, Math.round(right) + 0.5, area.height());
        gc.setLineDashes((double[])null);
    }

    /**
     * Places the panel to the right of the analyzed signal, or to its left when there's no room on the right, or at
     * the right edge of the display when there's no room on either side.
     */
    private void positionPanel(double width)
    {
        SpectralDisplayModel model = getModel();

        if(model == null || width <= 0)
        {
            return;
        }

        double center = getSignalCenter();
        double half = getSignalBandwidth() / 2.0;
        double right = model.getX(center + half, width);
        double left = model.getX(center - half, width);
        double panelWidth = SignalAnalysisPanel.WIDTH;
        double x;

        if(right + PANEL_GAP + panelWidth <= width - PANEL_MARGIN)
        {
            x = right + PANEL_GAP;
        }
        else if(left - PANEL_GAP - panelWidth >= PANEL_MARGIN)
        {
            x = left - PANEL_GAP - panelWidth;
        }
        else
        {
            x = Math.max(PANEL_MARGIN, width - panelWidth - PANEL_MARGIN);
        }

        x = Math.max(PANEL_MARGIN, Math.min(x, width - panelWidth - PANEL_MARGIN));

        if(Math.abs(mPanel.getLayoutX() - x) > 0.5 || mPanel.getLayoutY() != PANEL_MARGIN)
        {
            mPanel.relocate(Math.round(x), PANEL_MARGIN);
        }
    }

    @Override
    public void dispose()
    {
        close();
    }
}
