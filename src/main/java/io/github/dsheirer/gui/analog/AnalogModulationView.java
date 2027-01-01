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
package io.github.dsheirer.gui.analog;

import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.gui.symbol.ChannelView;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.analog.AnalogModulation;
import io.github.dsheirer.module.decode.fleetsync2.message.Fleetsync2Message;
import io.github.dsheirer.module.decode.mdc1200.MDCMessage;
import io.github.dsheirer.sample.Listener;
import java.net.URL;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.TextAlignment;
import javafx.scene.transform.Scale;

/**
 * Modulation analysis of an analog (FM or AM) channel, in the manner of a communications service monitor, from the
 * measurements of an AnalogAnalyzer (see there for the measurements).  Four tiles:
 *
 * - Measurements: peak deviation (FM) or modulation depth (AM) in large type, RMS deviation or depth, carrier
 * frequency error, audio frequency (a tone), the sub-audible tone (CTCSS, with its measured frequency and deviation) or
 * DCS code, the most recent MDC1200 or FleetSync identifier when those decoders are enabled on the channel, and the
 * signal level, with the level variation for FM.
 * - Deviation (FM) or Depth (AM): a meter of the current positive and negative peaks with a 3 second peak hold and the
 * nominal deviation (one fifth of the channel bandwidth) or 100% marked, over a chart of the peaks for 30 seconds.
 * - Scope: 50 ms of the demodulated audio, triggered on a rising zero crossing.
 * - Audio Spectrum: 50 Hz to 4 kHz on a log frequency scale, in dB relative to a sine at the nominal deviation or
 * 100% modulation, with the sub-audible tone marked.
 *
 * Values beyond a plot's scale are off scale and aren't drawn.  The measurements show "-" until the squelch has been
 * open for a second.
 */
public class AnalogModulationView extends ChannelView
{
    private static final double RANGE = 1.5;
    private static final int HISTORY = 300;
    private static final int PEAK_HOLD = 30;
    private static final double SPECTRUM_MINIMUM_HZ = 50.0;
    private static final double SPECTRUM_MAXIMUM_HZ = 4000.0;
    private static final double SPECTRUM_TOP_DB = 6.0;
    private static final double SPECTRUM_BOTTOM_DB = -80.0;
    private static final double LABEL_WIDTH = 44.0;
    private static final long SIGNALING_HOLD_MS = 5 * 60 * 1000;

    private final AnalogAnalyzer mAnalyzer = new AnalogAnalyzer(this::receive);
    private final AtomicReference<AnalogAnalyzer.Snapshot> mPending = new AtomicReference<>();
    private final AtomicBoolean mUpdateScheduled = new AtomicBoolean();
    private final Label mLegend = new Label();
    private final Measurements mMeasurements = new Measurements();
    private final Tile mMeterTile = new Tile("Deviation", this::drawMeter);
    private final Tile mScopeTile = new Tile("Scope", this::drawScope);
    private final Tile mSpectrumTile = new Tile("Audio Spectrum", this::drawSpectrum);
    private final float[] mHistoryPositive = new float[HISTORY];
    private final float[] mHistoryNegative = new float[HISTORY];
    private int mHistoryPointer;
    private AnalogAnalyzer.Snapshot mSnapshot;
    private String mProtocol = "";
    private boolean mProtocolIsAM;
    private String mSignaling;
    private long mSignalingTime;
    private Color mBackground = Color.BLACK;
    private Color mTraceColor = Color.WHITE;
    private Color mGridColor = Color.gray(0.75, 0.35);
    private Color mTextColor = Color.gray(0.75);

    /**
     * Constructs an instance.  Construct on the JavaFX application thread.
     */
    public AnalogModulationView()
    {
        getStyleClass().add("analog-view");
        URL stylesheet = AnalogModulationView.class.getResource("/spectral_display.css");

        if(stylesheet != null)
        {
            getStylesheets().add(stylesheet.toExternalForm());
        }

        HBox legend = new HBox(mLegend);
        legend.setAlignment(Pos.CENTER_LEFT);
        legend.setPadding(new Insets(4, 8, 4, 8));
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        grid.setPadding(new Insets(0, 4, 4, 4));
        grid.setMinSize(0, 0);

        for(int x = 0; x < 2; x++)
        {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(50.0);
            column.setMinWidth(0);
            grid.getColumnConstraints().add(column);
            RowConstraints row = new RowConstraints();
            row.setPercentHeight(50.0);
            row.setMinHeight(0);
            grid.getRowConstraints().add(row);
        }

        grid.add(mMeasurements, 0, 0);
        grid.add(mMeterTile, 1, 0);
        grid.add(mScopeTile, 0, 1);
        grid.add(mSpectrumTile, 1, 1);
        VBox.setVgrow(grid, Priority.ALWAYS);
        getChildren().addAll(legend, grid);
        clear();
    }

    /**
     * Listener for the decoder's channel samples.  Register it only while the view is showing.
     */
    public AnalogAnalyzer getAnalyzer()
    {
        return mAnalyzer;
    }

    /**
     * Listener for the channel's decoded messages, for the MDC1200 and FleetSync identifiers.  Thread safe.
     */
    public Listener<IMessage> getMessageListener()
    {
        return message -> {
            if(message instanceof MDCMessage || message instanceof Fleetsync2Message)
            {
                String text = message.toString();
                long time = System.currentTimeMillis();
                Platform.runLater(() -> {
                    mSignaling = text;
                    mSignalingTime = time;
                    mMeasurements.update();
                });
            }
        };
    }

    /**
     * Sets the protocol shown in the legend.  JavaFX thread only.
     */
    public void setProtocol(String protocol)
    {
        mProtocol = protocol;
        mProtocolIsAM = AnalogModulation.AM.name().equals(protocol);
        //Refresh the labels and tiles so the modulation-specific wording and scaling match the new protocol before the
        //first snapshot arrives
        updateLegend();
        mMeasurements.update();
        draw();
    }

    /**
     * Follows the spectral display theme colors.  JavaFX thread only.
     */
    public void followTheme(ObservableValue<SpectralDisplayTheme> theme)
    {
        theme.addListener((observable, oldValue, newValue) -> setTheme(newValue));
        setTheme(theme.getValue());
    }

    /**
     * Applies the theme colors.  JavaFX thread only.
     */
    public void setTheme(SpectralDisplayTheme theme)
    {
        if(theme == null)
        {
            theme = SpectralDisplayTheme.getDefault();
        }

        Color line = theme.getLine();
        Color trace = theme.getTrace();
        mBackground = theme.getBackground();
        mTraceColor = Color.color(trace.getRed(), trace.getGreen(), trace.getBlue());
        mGridColor = theme.getLine(0.35);
        mTextColor = Color.color(line.getRed(), line.getGreen(), line.getBlue());
        //Looked-up colors used by the analog-view rules in spectral_display.css
        setStyle("analog-background: " + toWeb(mBackground) + ";" + "analog-text: " + toWeb(mTextColor) + ";");
        draw();
    }

    private static String toWeb(Color color)
    {
        return String.format("#%02x%02x%02x%02x", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255),
                Math.round(color.getOpacity() * 255));
    }

    /**
     * Clears the display and the measurement history, for example when the channel changes.  JavaFX thread only.
     */
    public void clear()
    {
        mPending.set(null);
        mSnapshot = null;
        mSignaling = null;
        Arrays.fill(mHistoryPositive, Float.NaN);
        Arrays.fill(mHistoryNegative, Float.NaN);
        mHistoryPointer = 0;
        updateLegend();
        mMeasurements.update();
        draw();
    }

    /**
     * Receives a snapshot of the measurements on the decoder thread and updates the display on the JavaFX thread.
     */
    private void receive(AnalogAnalyzer.Snapshot snapshot)
    {
        mPending.set(snapshot);

        if(mUpdateScheduled.compareAndSet(false, true))
        {
            Platform.runLater(() -> {
                mUpdateScheduled.set(false);
                AnalogAnalyzer.Snapshot pending = mPending.getAndSet(null);

                if(pending != null)
                {
                    update(pending);
                }
            });
        }
    }

    /**
     * Shows a snapshot of the measurements.  JavaFX thread only.
     */
    void update(AnalogAnalyzer.Snapshot snapshot)
    {
        mSnapshot = snapshot;
        mHistoryPositive[mHistoryPointer] = snapshot.open() ? (float)snapshot.peakPositive() : Float.NaN;
        mHistoryNegative[mHistoryPointer] = snapshot.open() ? (float)snapshot.peakNegative() : Float.NaN;
        mHistoryPointer = (mHistoryPointer + 1) % HISTORY;
        updateLegend();
        mMeasurements.update();
        draw();
    }

    private void updateLegend()
    {
        boolean closed = mSnapshot != null && !mSnapshot.open();
        mLegend.setText(mProtocol + " Modulation" + (closed ? " - squelch closed" : ""));
    }

    /**
     * Redraws the tiles.  JavaFX thread only.
     */
    void draw()
    {
        mMeterTile.setTitle(isAM() ? "Modulation Depth" : "Deviation");
        mMeterTile.draw();
        mScopeTile.draw();
        mSpectrumTile.draw();
    }

    private boolean isAM()
    {
        //Before the first snapshot arrives after a channel change, fall back to the protocol so an AM channel doesn't
        //briefly show FM labels and scaling, or vice versa
        if(mSnapshot != null)
        {
            return mSnapshot.modulation() == AnalogModulation.AM;
        }

        return mProtocolIsAM;
    }

    /**
     * Formats a deviation (Hertz) or depth (percent) value with its units.
     */
    private String format(double value, boolean sign)
    {
        if(!Double.isFinite(value))
        {
            return "-";
        }

        if(isAM())
        {
            return String.format(sign ? "%+.0f %%" : "%.0f %%", value);
        }

        return String.format(sign ? "%+.2f kHz" : "%.2f kHz", value / 1000.0);
    }

    private String formatAxis(double value)
    {
        if(isAM())
        {
            return value == 0.0 ? "0" : String.format("%+.0f%%", value);
        }

        return value == 0.0 ? "0" : String.format("%+.1fk", value / 1000.0);
    }

    private void dotted(GraphicsContext gc, double x1, double y1, double x2, double y2)
    {
        gc.setStroke(mGridColor);
        gc.setLineWidth(1.0);
        gc.setLineDashes(2, 4);
        gc.strokeLine(x1, y1, x2, y2);
        gc.setLineDashes((double[])null);
    }

    private void text(GraphicsContext gc, String text, double x, double y, TextAlignment alignment, VPos baseline)
    {
        gc.setFill(mTextColor);
        gc.setTextAlign(alignment);
        gc.setTextBaseline(baseline);
        gc.fillText(text, x, y);
    }

    /**
     * Clips drawing to the rectangle: values beyond the plot are off scale.  Pair with gc.restore().
     */
    private static void clip(GraphicsContext gc, double x, double y, double width, double height)
    {
        gc.save();
        gc.beginPath();
        gc.rect(x, y, width, height);
        gc.closePath();
        gc.clip();
    }

    /**
     * Deviation or depth meter: the current peaks as a bar with the peak hold, over a chart of the peaks for 30 s.
     */
    private void drawMeter(GraphicsContext gc, double width, double height)
    {
        AnalogAnalyzer.Snapshot snapshot = mSnapshot;

        if(snapshot == null)
        {
            return;
        }

        double nominal = snapshot.nominal();
        double range = nominal * RANGE;
        double plotWidth = width - LABEL_WIDTH;
        double centerX = LABEL_WIDTH + plotWidth / 2.0;
        double xScale = plotWidth / (2.0 * range);
        double barTop = 6.0;
        double barHeight = Math.min(24.0, height / 6.0);
        double axisY = barTop + barHeight + 4.0;

        //Bar: nominal and zero marks, the current peaks, and the peak hold
        for(double value : new double[]{-nominal, 0.0, nominal})
        {
            double x = centerX + value * xScale;
            dotted(gc, x, barTop, x, barTop + barHeight);
            text(gc, formatAxis(value), x, axisY, TextAlignment.CENTER, VPos.TOP);
        }

        clip(gc, LABEL_WIDTH, barTop, plotWidth, barHeight);

        if(snapshot.open())
        {
            gc.setFill(mTraceColor);
            gc.setGlobalAlpha(0.7);
            double left = centerX + snapshot.peakNegative() * xScale;
            double right = centerX + snapshot.peakPositive() * xScale;
            gc.fillRect(left, barTop + barHeight * 0.2, right - left, barHeight * 0.6);
            gc.setGlobalAlpha(1.0);
        }

        double holdPositive = Double.NaN;
        double holdNegative = Double.NaN;

        for(int x = 1; x <= PEAK_HOLD; x++)
        {
            int index = (mHistoryPointer - x + HISTORY) % HISTORY;

            if(Float.isFinite(mHistoryPositive[index]))
            {
                holdPositive = Double.isNaN(holdPositive) ? mHistoryPositive[index] :
                        Math.max(holdPositive, mHistoryPositive[index]);
                holdNegative = Double.isNaN(holdNegative) ? mHistoryNegative[index] :
                        Math.min(holdNegative, mHistoryNegative[index]);
            }
        }

        gc.setStroke(mTraceColor);
        gc.setLineWidth(2.0);

        for(double hold : new double[]{holdPositive, holdNegative})
        {
            if(Double.isFinite(hold))
            {
                double x = centerX + hold * xScale;
                gc.strokeLine(x, barTop, x, barTop + barHeight);
            }
        }

        gc.restore();
        gc.setLineWidth(1.0);

        //Chart of the peaks over the last 30 seconds, newest on the right
        double chartTop = axisY + 20.0;
        double chartHeight = height - chartTop - 4.0;

        if(chartHeight < 20.0)
        {
            return;
        }

        double centerY = chartTop + chartHeight / 2.0;
        double yScale = chartHeight / (2.0 * range);

        for(double value : new double[]{-nominal, 0.0, nominal})
        {
            double y = centerY - value * yScale;
            dotted(gc, LABEL_WIDTH, y, width, y);
            text(gc, formatAxis(value), LABEL_WIDTH - 4, y, TextAlignment.RIGHT, VPos.CENTER);
        }

        text(gc, "30 s", LABEL_WIDTH, chartTop + chartHeight, TextAlignment.LEFT, VPos.BOTTOM);
        clip(gc, LABEL_WIDTH, chartTop, plotWidth, chartHeight);
        gc.setStroke(mTraceColor);
        double step = plotWidth / HISTORY;

        for(int x = 0; x < HISTORY; x++)
        {
            int index = (mHistoryPointer + x) % HISTORY;

            if(Float.isFinite(mHistoryPositive[index]))
            {
                double px = LABEL_WIDTH + (x + 0.5) * step;
                gc.strokeLine(px, centerY - mHistoryPositive[index] * yScale, px,
                        centerY - mHistoryNegative[index] * yScale);
            }
        }

        gc.restore();
    }

    /**
     * Scope: 50 ms of the audio
     */
    private void drawScope(GraphicsContext gc, double width, double height)
    {
        AnalogAnalyzer.Snapshot snapshot = mSnapshot;

        if(snapshot == null)
        {
            return;
        }

        double nominal = snapshot.nominal();
        double plotWidth = width - LABEL_WIDTH;
        double plotHeight = height - 16.0;
        double centerY = plotHeight / 2.0;
        double yScale = plotHeight / (2.0 * nominal * RANGE);

        for(double value : new double[]{-nominal, 0.0, nominal})
        {
            double y = centerY - value * yScale;
            dotted(gc, LABEL_WIDTH, y, width, y);
            text(gc, formatAxis(value), LABEL_WIDTH - 4, y, TextAlignment.RIGHT, VPos.CENTER);
        }

        for(int ms = 0; ms <= 50; ms += 10)
        {
            double x = LABEL_WIDTH + ms / 50.0 * plotWidth;
            dotted(gc, x, 0, x, plotHeight);
            text(gc, ms + " ms", Math.min(x, width - 20), height, TextAlignment.CENTER, VPos.BOTTOM);
        }

        float[] scope = snapshot.scope();

        if(scope == null)
        {
            return;
        }

        clip(gc, LABEL_WIDTH, 0, plotWidth, plotHeight);
        double[] xs = new double[scope.length];
        double[] ys = new double[scope.length];

        for(int x = 0; x < scope.length; x++)
        {
            xs[x] = LABEL_WIDTH + x * plotWidth / (scope.length - 1);
            ys[x] = centerY - scope[x] * yScale;
        }

        gc.setStroke(mTraceColor);
        gc.setLineWidth(1.0);
        gc.strokePolyline(xs, ys, scope.length);
        gc.restore();
    }

    private double frequencyX(double frequency, double plotWidth)
    {
        return LABEL_WIDTH + Math.log(frequency / SPECTRUM_MINIMUM_HZ) / Math.log(SPECTRUM_MAXIMUM_HZ / SPECTRUM_MINIMUM_HZ) *
                plotWidth;
    }

    /**
     * Audio spectrum on a log frequency scale
     */
    private void drawSpectrum(GraphicsContext gc, double width, double height)
    {
        AnalogAnalyzer.Snapshot snapshot = mSnapshot;

        if(snapshot == null)
        {
            return;
        }

        double plotWidth = width - LABEL_WIDTH;
        double plotHeight = height - 16.0;
        double yScale = plotHeight / (SPECTRUM_TOP_DB - SPECTRUM_BOTTOM_DB);

        for(double db = 0.0; db >= SPECTRUM_BOTTOM_DB; db -= 20.0)
        {
            double y = (SPECTRUM_TOP_DB - db) * yScale;
            dotted(gc, LABEL_WIDTH, y, width, y);
            text(gc, String.format("%.0f dB", db), LABEL_WIDTH - 4, y, TextAlignment.RIGHT, VPos.CENTER);
        }

        for(double frequency : new double[]{100.0, 300.0, 1000.0, 3000.0})
        {
            double x = frequencyX(frequency, plotWidth);
            dotted(gc, x, 0, x, plotHeight);
            text(gc, frequency >= 1000.0 ? String.format("%.0fk", frequency / 1000.0) : String.format("%.0f", frequency),
                    x, height, TextAlignment.CENTER, VPos.BOTTOM);
        }

        float[] spectrum = snapshot.spectrum();

        if(spectrum == null)
        {
            return;
        }

        clip(gc, LABEL_WIDTH, 0, plotWidth, plotHeight);

        //Sub-audible tone marker
        if(Double.isFinite(snapshot.toneFrequency()))
        {
            double x = frequencyX(snapshot.toneFrequency(), plotWidth);
            gc.setStroke(mTextColor);
            gc.strokeLine(x, 0, x, plotHeight);
        }

        //The strongest bin under each pixel column, filled down to the bottom of the scale so that a narrow peak shows
        //where its neighbors are off scale.  Values below the scale are off scale: not drawn, and they break the trace.
        double binHz = AnalogAnalyzer.AUDIO_SAMPLE_RATE / AnalogAnalyzer.WINDOW;
        int columns = (int)Math.max(1, plotWidth);
        double[] xs = new double[columns];
        double[] ys = new double[columns];
        int points = 0;
        gc.setStroke(mTraceColor);

        for(int column = 0; column < columns; column++)
        {
            double low = SPECTRUM_MINIMUM_HZ * Math.pow(SPECTRUM_MAXIMUM_HZ / SPECTRUM_MINIMUM_HZ, (double)column / columns);
            double high = SPECTRUM_MINIMUM_HZ * Math.pow(SPECTRUM_MAXIMUM_HZ / SPECTRUM_MINIMUM_HZ,
                    (double)(column + 1) / columns);
            int first = (int)Math.round(low / binHz);
            int last = Math.max(first, (int)Math.round(high / binHz));
            float db = Float.NEGATIVE_INFINITY;

            for(int k = first; k <= last && k < spectrum.length; k++)
            {
                db = Math.max(db, spectrum[k]);
            }

            if(db >= SPECTRUM_BOTTOM_DB)
            {
                xs[points] = LABEL_WIDTH + column + 0.5;
                ys[points] = (SPECTRUM_TOP_DB - db) * yScale;
                gc.setGlobalAlpha(0.6);
                gc.strokeLine(xs[points], ys[points], xs[points], plotHeight);
                gc.setGlobalAlpha(1.0);
                points++;
            }
            else
            {
                if(points > 1)
                {
                    gc.strokePolyline(xs, ys, points);
                }

                points = 0;
            }
        }

        if(points > 1)
        {
            gc.strokePolyline(xs, ys, points);
        }

        gc.restore();
    }

    private interface Painter
    {
        void paint(GraphicsContext gc, double width, double height);
    }

    /**
     * Tile with a title and a canvas.  JavaFX thread only.
     */
    private class Tile extends VBox
    {
        private final Canvas mCanvas = new Canvas();
        private final Painter mPainter;
        private final Label mTitle;

        Tile(String title, Painter painter)
        {
            mPainter = painter;
            getStyleClass().add("analog-tile");
            mTitle = new Label(title);
            mTitle.setPadding(new Insets(0, 4, 0, 4));

            //The canvas is unmanaged and sized to the pane, so the canvas size doesn't feed back into the pane's size
            mCanvas.setManaged(false);
            Pane canvasPane = new Pane(mCanvas)
            {
                @Override
                protected void layoutChildren()
                {
                    super.layoutChildren();
                    mCanvas.relocate(0, 0);

                    if(mCanvas.getWidth() != getWidth() || mCanvas.getHeight() != getHeight())
                    {
                        mCanvas.setWidth(getWidth());
                        mCanvas.setHeight(getHeight());
                        Tile.this.draw();
                    }
                }
            };
            canvasPane.setMinSize(0, 0);
            setMinSize(0, 0);
            VBox.setVgrow(canvasPane, Priority.ALWAYS);
            getChildren().addAll(mTitle, canvasPane);
        }

        void setTitle(String title)
        {
            mTitle.setText(title);
        }

        void draw()
        {
            double width = mCanvas.getWidth();
            double height = mCanvas.getHeight();
            GraphicsContext gc = mCanvas.getGraphicsContext2D();
            gc.setGlobalAlpha(1.0);
            gc.setFill(mBackground);
            gc.fillRect(0, 0, width, height);

            if(width >= 10 && height >= 10)
            {
                mPainter.paint(gc, width, height);
            }
        }
    }

    /**
     * Measurements tile.  JavaFX thread only.
     */
    private class Measurements extends VBox
    {
        private final Label mPeakLabel = new Label();
        private final Label mPeak = new Label();
        private final Label mRmsLabel = new Label();
        private final Label mRms = new Label();
        private final Label mFrequencyError = new Label();
        private final Label mAudioFrequency = new Label();
        private final Label mTone = new Label();
        private final Label mSignaling = new Label();
        private final Label mLevel = new Label();
        private final Label mLevelVariationLabel = new Label("Level Variation");
        private final Label mLevelVariation = new Label();
        private ScalePane mRows;

        Measurements()
        {
            getStyleClass().add("analog-tile");
            Label title = new Label("Measurements");
            title.setPadding(new Insets(0, 4, 0, 4));
            GridPane grid = new GridPane();
            grid.setHgap(12);
            grid.setVgap(6);
            grid.setPadding(new Insets(8, 12, 8, 12));
            grid.addRow(0, mPeakLabel, mPeak);
            grid.addRow(1, mRmsLabel, mRms);
            grid.addRow(2, new Label("Frequency Error"), mFrequencyError);
            grid.addRow(3, new Label("Audio Frequency"), mAudioFrequency);
            grid.addRow(4, new Label("Tone"), mTone);
            grid.addRow(5, new Label("Signaling"), mSignaling);
            grid.addRow(6, new Label("Level"), mLevel);
            grid.addRow(7, mLevelVariationLabel, mLevelVariation);

            for(Label value : new Label[]{mPeak, mRms, mFrequencyError, mAudioFrequency, mTone, mSignaling, mLevel,
                    mLevelVariation})
            {
                value.setMinWidth(Region.USE_PREF_SIZE);
            }

            //The peak deviation or depth is large, to follow while adjusting or pointing an antenna
            mPeak.getStyleClass().add("analog-quality");
            mPeak.setPadding(new Insets(0, 6, 0, 0));
            setMinSize(0, 0);

            //The rows scale to fill the tile, so they neither spill past it nor leave slack when it's small
            mRows = new ScalePane(grid);
            VBox.setVgrow(mRows, Priority.ALWAYS);
            getChildren().addAll(title, mRows);
        }

        void update()
        {
            AnalogAnalyzer.Snapshot s = mSnapshot;
            boolean am = isAM();
            boolean open = s != null && s.open();
            mPeakLabel.setText(am ? "Modulation Depth" : "Peak Deviation");
            mRmsLabel.setText(am ? "RMS Depth" : "RMS Deviation");
            mPeak.setText(open ? format(s.peakPositive(), true) + " / " + format(s.peakNegative(), true) : "-");
            mRms.setText(open ? format(s.rms(), false) : "-");
            mFrequencyError.setText(open ? String.format("%.1f Hz", s.carrierError()) : "-");
            mAudioFrequency.setText(open && Double.isFinite(s.audioFrequency()) ?
                    String.format("%.1f Hz", s.audioFrequency()) : "-");

            String tone = "-";

            if(open && s.dcsCode() != null)
            {
                tone = s.dcsCode().toString();
            }
            else if(open && s.toneCode() != null)
            {
                String deviation = am ? String.format("%.1f %% depth", s.toneAmplitude()) :
                        String.format("%.0f Hz deviation", s.toneAmplitude());
                tone = String.format("CTCSS %s - measured %.2f Hz, %s", s.toneCode().getDisplayString(),
                        s.toneFrequency(), deviation);
            }

            mTone.setText(tone);
            long age = System.currentTimeMillis() - mSignalingTime;
            mSignaling.setText(AnalogModulationView.this.mSignaling != null && age < SIGNALING_HOLD_MS ?
                    AnalogModulationView.this.mSignaling + String.format(" (%d s ago)", age / 1000) : "-");
            mLevel.setText(open ? String.format("%.1f dB", s.level()) : "-");
            mLevelVariationLabel.setVisible(!am);
            mLevelVariation.setVisible(!am);
            mLevelVariation.setText(open && Double.isFinite(s.levelVariation()) ?
                    String.format("%.1f %%", s.levelVariation()) : "-");

            //The row text changed, so the content's preferred size changed: refit it to the tile
            if(mRows != null)
            {
                mRows.requestLayout();
            }
        }
    }

    /**
     * Scales its single content region uniformly to fill the pane, centered, so the content fits at any size without
     * spilling past the pane or leaving slack.  JavaFX thread only.
     */
    private static class ScalePane extends Pane
    {
        private final Region mContent;
        private final Scale mScale = new Scale(1, 1, 0, 0);

        ScalePane(Region content)
        {
            mContent = content;
            mContent.setManaged(false);
            mContent.getTransforms().add(mScale);
            getChildren().add(mContent);
            setMinSize(0, 0);
        }

        @Override
        protected void layoutChildren()
        {
            double prefWidth = mContent.prefWidth(-1);
            double prefHeight = mContent.prefHeight(-1);

            if(!(prefWidth > 0) || !(prefHeight > 0))
            {
                return;
            }

            mContent.resize(prefWidth, prefHeight);
            double scale = Math.min(getWidth() / prefWidth, getHeight() / prefHeight);

            if(!(scale > 0) || !Double.isFinite(scale))
            {
                scale = 1.0;
            }

            mScale.setX(scale);
            mScale.setY(scale);
            mContent.relocate(Math.max(0, (getWidth() - prefWidth * scale) / 2.0),
                    Math.max(0, (getHeight() - prefHeight * scale) / 2.0));
        }
    }
}
