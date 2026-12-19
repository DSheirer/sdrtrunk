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
package io.github.dsheirer.gui.symbol;

import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.module.decode.ISymbolSampleListener;
import io.github.dsheirer.module.decode.SymbolModulation;
import java.net.URL;
import java.util.Arrays;
import javafx.animation.AnimationTimer;
import javafx.application.Platform;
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

/**
 * Modulation analysis of a decoder's symbols, in the style of a radio test set's modulation analyzer.  All of the
 * frequency measurements are of the deviation through the decoder's own demodulator and receive filter, at the
 * decoder's own symbol instants.  The plots are relative to the carrier: the measured frequency error is removed.
 *
 * - Measurements: modulation fidelity (see ModulationMeasurement), and EVM for differential phase modulation, in large
 * type to follow while pointing an antenna, with the frequency error, symbol deviation and magnitude error.
 * - Eye diagram: the deviation over two symbol periods, centered on a symbol instant.
 * - Constellation (frequency): the deviation at each symbol instant across, with markers at the protocol's nominal
 * deviation for each symbol level, and the magnitude error up and down: the signal magnitude at the symbol instant in
 * dB from the median of the most recent symbols, from +6 dB to -20 dB.  A steady signal is a flat line through the
 * markers; fades and multipath spread the points up and down.  Points outside the level axis aren't drawn.
 * - Distribution: a histogram of the deviation at the symbol instants, with dotted lines at the nominal deviations.
 *
 * Decoders of differential phase modulation (P25 LSM and Phase 2 H-DQPSK, TETRA) also provide the complex samples,
 * which add:
 *
 * - Trajectory (I/Q): the complex samples across each symbol period, derotated by a carrier tracker (see
 * CoherentCarrierTracker), with markers at the eight positions.
 * - Constellation (I/Q): the derotated complex samples at the symbol instants.
 *
 * Use on the JavaFX application thread, except for the ISymbolSampleListener methods.
 */
public class ModulationView extends ChannelView implements ISymbolSampleListener
{
    private static final int TRACE_LENGTH = TRACE_POINTS + 1;
    //Symbols measured and plotted in the constellation and distribution
    static final int SYMBOL_COUNT = 2000;
    //Symbol periods plotted in the eye diagram and trajectory
    private static final int TRACE_COUNT = 400;
    private static final int QUEUE_SIZE = 100;
    //Plotted deviation range, relative to the nominal outer symbol deviation
    private static final double DEVIATION_RANGE = 1.5;
    //Largest plotted I/Q magnitude, relative to the median magnitude at the most recent symbol instants
    private static final double MAX_RADIUS = 1.6;
    static final int SCALE_SYMBOLS = 500;
    private static final int HISTOGRAM_BINS = 240;
    private static final int AGE_STEPS = 8;
    private static final double MIN_ALPHA = 0.15;
    private static final double TRACE_ALPHA = 0.25;
    private static final double POINT_SIZE = 2.5;
    private static final double MARKER_SIZE = 12.0;
    //Space for the symbol level labels along the bottom of the distribution
    private static final double LABEL_HEIGHT = 16.0;
    //Level (magnitude error) axis of the frequency constellation, dB from the recent median level.  Two equal signals
    //(ie simulcast) add to at most +6 dB but can cancel far deeper, so the axis extends further down than up.
    private static final double LEVEL_TOP = 6.0;
    private static final double LEVEL_BOTTOM = -20.0;
    private static final double[] LEVEL_GRID = {6.0, 0.0, -6.0, -12.0, -20.0};
    private static final double[] LEVELS = {-3, -1, 1, 3};
    private static final double QUARTER_PI = Math.PI / 4.0;

    //Queue filled on the decoder thread(s) and flushed to the JavaFX thread, guarded by the queue lock.  The
    //generation increments on clear() so that flushes queued for a previous decoder are dropped.  Each entry is a
    //symbol with its traces, a gap (NaN symbol) or a modulation change (non-null modulation).
    private final Object mQueueLock = new Object();
    private final float[] mQueueSymbol = new float[QUEUE_SIZE];
    private final float[] mQueueGap = new float[QUEUE_SIZE];
    private final float[][] mQueueDeviation = new float[QUEUE_SIZE][TRACE_LENGTH];
    private final float[] mQueueMagnitude = new float[QUEUE_SIZE];
    private final float[][] mQueueI = new float[QUEUE_SIZE][TRACE_LENGTH];
    private final float[][] mQueueQ = new float[QUEUE_SIZE][TRACE_LENGTH];
    private final SymbolModulation[] mQueueModulation = new SymbolModulation[QUEUE_SIZE];
    private int mQueuePointer = 0;
    private int mGeneration = 0;

    //Display state, JavaFX thread only
    private SymbolModulation mModulation;
    private final CoherentCarrierTracker mTracker = new CoherentCarrierTracker();
    private final float[] mDerotated = new float[2];
    //Symbol history: deviation and level at each symbol instant, derotated complex sample at each symbol instant
    private final float[] mSymbolDeviation = new float[SYMBOL_COUNT];
    private final byte[] mSymbolLevel = new byte[SYMBOL_COUNT];
    private final float[] mSymbolI = new float[SYMBOL_COUNT];
    private final float[] mSymbolQ = new float[SYMBOL_COUNT];
    private final float[] mSymbolMagnitude = new float[SYMBOL_COUNT];
    private int mSymbolPointer = 0;
    private int mSymbolCount = 0;
    //Trace history: deviation across two symbol periods (eye) and derotated complex samples across a symbol period
    private final float[][] mEye = new float[TRACE_COUNT][2 * TRACE_POINTS + 1];
    private final float[][] mTrajectoryI = new float[TRACE_COUNT][TRACE_LENGTH];
    private final float[][] mTrajectoryQ = new float[TRACE_COUNT][TRACE_LENGTH];
    private int mTracePointer = 0;
    private int mTraceCount = 0;
    private final float[] mPreviousDeviation = new float[TRACE_LENGTH];
    private boolean mHasPrevious = false;
    private ModulationMeasurement.Result mMeasurement;
    private double mEvm = Double.NaN;
    private double mMagnitudeError = Double.NaN;

    private boolean mDirty = false;
    private final AnimationTimer mRedrawTimer = new AnimationTimer()
    {
        @Override
        public void handle(long now)
        {
            if(mDirty)
            {
                mDirty = false;
                draw();
            }
        }
    };

    private final Label mLegend = new Label();
    private final GridPane mGrid = new GridPane();
    private final Measurements mMeasurements = new Measurements();
    private final Tile mEyeTile = new Tile("Eye Diagram", this::drawEye);
    private final Tile mTrajectoryTile = new Tile("Trajectory (I/Q)", this::drawTrajectory);
    private final Tile mFrequencyTile = new Tile("Constellation (Frequency)", this::drawFrequencyConstellation);
    private final Tile mIQTile = new Tile("Constellation (I/Q)", this::drawIQConstellation);
    private final Tile mDistributionTile = new Tile("Distribution", this::drawDistribution);
    private Boolean mLayoutDifferential;
    private Color mBackground = Color.BLACK;
    private Color mPointColor = Color.WHITE;
    private Color mGridColor = Color.gray(0.75, 0.18);
    private Color mTextColor = Color.gray(0.75);

    /**
     * Constructs an instance.  Construct on the JavaFX application thread.
     */
    public ModulationView()
    {
        getStyleClass().add("modulation-view");
        URL stylesheet = ModulationView.class.getResource("/spectral_display.css");

        if(stylesheet != null)
        {
            getStylesheets().add(stylesheet.toExternalForm());
        }

        HBox controls = new HBox(10, mLegend);
        controls.setAlignment(Pos.CENTER_LEFT);
        controls.setPadding(new Insets(4, 8, 4, 8));
        mGrid.setHgap(6);
        mGrid.setVgap(6);
        mGrid.setPadding(new Insets(0, 4, 4, 4));
        mGrid.setMinSize(0, 0);
        VBox.setVgrow(mGrid, Priority.ALWAYS);
        getChildren().addAll(controls, mGrid);
        layoutTiles(false);
    }

    /**
     * Arranges the tiles: two by two for frequency modulation, or three by two with the I/Q tiles for differential
     * phase modulation.
     */
    private void layoutTiles(boolean differential)
    {
        if(mLayoutDifferential != null && mLayoutDifferential == differential)
        {
            return;
        }

        mLayoutDifferential = differential;
        mGrid.getChildren().clear();
        mGrid.getColumnConstraints().clear();
        mGrid.getRowConstraints().clear();
        int columns = differential ? 3 : 2;

        for(int x = 0; x < columns; x++)
        {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(100.0 / columns);
            column.setMinWidth(0);
            mGrid.getColumnConstraints().add(column);
        }

        for(int x = 0; x < 2; x++)
        {
            RowConstraints row = new RowConstraints();
            row.setPercentHeight(50.0);
            row.setMinHeight(0);
            mGrid.getRowConstraints().add(row);
        }

        mGrid.add(mMeasurements, 0, 0);
        mGrid.add(mEyeTile, 1, 0);
        mGrid.add(mFrequencyTile, 0, 1);

        if(differential)
        {
            mGrid.add(mTrajectoryTile, 2, 0);
            mGrid.add(mIQTile, 1, 1);
            mGrid.add(mDistributionTile, 2, 1);
        }
        else
        {
            mGrid.add(mDistributionTile, 1, 1);
        }

        mMeasurements.setDifferential(differential);
    }

    /**
     * Updates the legend with the currently displayed protocol
     * @param protocol that is being processed/displayed.
     */
    public void setProtocol(String protocol)
    {
        Platform.runLater(() -> mLegend.setText(protocol + " Modulation"));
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
        mPointColor = Color.color(trace.getRed(), trace.getGreen(), trace.getBlue());
        mGridColor = theme.getLine(0.35);
        mTextColor = Color.color(line.getRed(), line.getGreen(), line.getBlue());
        //Looked-up colors used by the modulation-view rules in spectral_display.css
        setStyle("modulation-background: " + toWeb(mBackground) + ";" +
                "modulation-text: " + toWeb(mTextColor) + ";");
        draw();
    }

    private static String toWeb(Color color)
    {
        return String.format("#%02x%02x%02x%02x", Math.round(color.getRed() * 255),
                Math.round(color.getGreen() * 255), Math.round(color.getBlue() * 255),
                Math.round(color.getOpacity() * 255));
    }

    /**
     * Clears the display, any queued symbols and the carrier tracker, for example when the decoder changes.  JavaFX
     * thread only.
     */
    public void clear()
    {
        synchronized(mQueueLock)
        {
            mQueuePointer = 0;
            mGeneration++;
        }

        clearHistory();
        draw();
    }

    private void clearHistory()
    {
        mTracker.reset();
        mSymbolPointer = 0;
        mSymbolCount = 0;
        mTracePointer = 0;
        mTraceCount = 0;
        mHasPrevious = false;
        mMeasurement = null;
        mEvm = Double.NaN;
        mMagnitudeError = Double.NaN;
    }

    @Override
    public void setShowing(boolean showing)
    {
        super.setShowing(showing);

        if(showing)
        {
            //Symbols received after the view was hidden don't follow the symbols received before
            gap(Float.NaN);
            mRedrawTimer.start();
        }
        else
        {
            mRedrawTimer.stop();
        }
    }

    @Override
    public void modulation(SymbolModulation modulation)
    {
        enqueue(Float.NaN, Float.NaN, null, Float.NaN, null, null, modulation);
    }

    @Override
    public void receive(float symbol, float[] deviation, float[] magnitude, float[] i, float[] q)
    {
        if(isShowing())
        {
            float symbolMagnitude = magnitude != null && magnitude.length == TRACE_LENGTH ? magnitude[TRACE_POINTS] :
                    Float.NaN;
            enqueue(symbol, Float.NaN, deviation, symbolMagnitude, i, q, null);
        }
    }

    @Override
    public void gap(float symbols)
    {
        enqueue(Float.NaN, symbols, null, Float.NaN, null, null, null);
    }

    private static void copy(float[] source, float[] destination)
    {
        if(source != null && source.length == destination.length)
        {
            System.arraycopy(source, 0, destination, 0, destination.length);
        }
        else
        {
            Arrays.fill(destination, Float.NaN);
        }
    }

    /**
     * Adds an entry to the queue and flushes the queue to the JavaFX thread when full.
     */
    private void enqueue(float symbol, float gap, float[] deviation, float magnitude, float[] i, float[] q,
                         SymbolModulation modulation)
    {
        float[] symbols = null;
        float[] gaps = null;
        float[] magnitudes = null;
        float[][] deviations = null;
        float[][] samplesI = null;
        float[][] samplesQ = null;
        SymbolModulation[] modulations = null;
        int generation = 0;

        //More than one decoder thread can be here briefly when the displayed channel changes
        synchronized(mQueueLock)
        {
            mQueueSymbol[mQueuePointer] = symbol;
            mQueueGap[mQueuePointer] = gap;
            copy(deviation, mQueueDeviation[mQueuePointer]);
            mQueueMagnitude[mQueuePointer] = magnitude;
            copy(i, mQueueI[mQueuePointer]);
            copy(q, mQueueQ[mQueuePointer]);
            mQueueModulation[mQueuePointer] = modulation;
            mQueuePointer++;

            //Flush a modulation change right away, so the layout follows a decoder that isn't producing symbols
            if(mQueuePointer >= QUEUE_SIZE || modulation != null)
            {
                int count = mQueuePointer;
                symbols = Arrays.copyOf(mQueueSymbol, count);
                gaps = Arrays.copyOf(mQueueGap, count);
                magnitudes = Arrays.copyOf(mQueueMagnitude, count);
                deviations = new float[count][];
                samplesI = new float[count][];
                samplesQ = new float[count][];

                for(int x = 0; x < count; x++)
                {
                    deviations[x] = mQueueDeviation[x].clone();
                    samplesI[x] = mQueueI[x].clone();
                    samplesQ[x] = mQueueQ[x].clone();
                }

                modulations = Arrays.copyOf(mQueueModulation, count);
                generation = mGeneration;
                mQueuePointer = 0;
            }
        }

        if(symbols != null)
        {
            Entries entries = new Entries(symbols, gaps, deviations, magnitudes, samplesI, samplesQ, modulations,
                    generation);
            Platform.runLater(() -> flush(entries));
        }
    }

    private record Entries(float[] symbols, float[] gaps, float[][] deviations, float[] magnitudes, float[][] i,
                           float[][] q,
                           SymbolModulation[] modulations, int generation)
    {
    }

    /**
     * Adds the queued symbols to the display, unless they were queued before the last clear().  JavaFX thread only.
     */
    private void flush(Entries entries)
    {
        synchronized(mQueueLock)
        {
            if(entries.generation() != mGeneration)
            {
                return;
            }
        }

        for(int x = 0; x < entries.symbols().length; x++)
        {
            if(entries.modulations()[x] != null)
            {
                setModulation(entries.modulations()[x]);
            }
            else if(Float.isNaN(entries.symbols()[x]))
            {
                addGap(entries.gaps()[x]);
            }
            else
            {
                add(entries.symbols()[x], entries.deviations()[x], entries.magnitudes()[x], entries.i()[x],
                        entries.q()[x]);
            }
        }

        measure();
        mDirty = true;
    }

    /**
     * Applies a modulation change: clears the history and arranges the tiles.  JavaFX thread only.
     */
    void setModulation(SymbolModulation modulation)
    {
        if(!modulation.equals(mModulation))
        {
            mModulation = modulation;
            clearHistory();
            layoutTiles(modulation.differential());
        }
    }

    /**
     * Adds a gap between symbols that aren't consecutive.  JavaFX thread only.
     * @param symbols periods missing, or NaN when not known
     */
    void addGap(float symbols)
    {
        mTracker.gap(symbols);
        mHasPrevious = false;
    }

    /**
     * Adds a symbol to the history.  JavaFX thread only.
     * @param symbol decided
     * @param deviation trace
     * @param magnitude signal magnitude at the symbol instant, or NaN
     * @param i trace
     * @param q trace
     */
    void add(float symbol, float[] deviation, float magnitude, float[] i, float[] q)
    {
        if(mModulation == null)
        {
            return;
        }

        mSymbolDeviation[mSymbolPointer] = deviation[TRACE_POINTS];
        mSymbolMagnitude[mSymbolPointer] = magnitude;
        mSymbolLevel[mSymbolPointer] = ModulationMeasurement.level(symbol);
        mSymbolI[mSymbolPointer] = Float.NaN;
        mSymbolQ[mSymbolPointer] = Float.NaN;

        //Eye: the previous symbol period followed by this one, centered on the previous symbol instant
        float[] eye = mEye[mTracePointer];

        for(int x = 0; x < TRACE_LENGTH; x++)
        {
            eye[x] = mHasPrevious ? mPreviousDeviation[x] : Float.NaN;
            eye[TRACE_POINTS + x] = deviation[x];
        }

        System.arraycopy(deviation, 0, mPreviousDeviation, 0, TRACE_LENGTH);
        mHasPrevious = true;
        Arrays.fill(mTrajectoryI[mTracePointer], Float.NaN);
        Arrays.fill(mTrajectoryQ[mTracePointer], Float.NaN);

        if(mModulation.differential())
        {
            //Coarse carrier rate from the measured frequency error, so that the trajectory between symbol instants is
            //derotated by the true rate and not by a rate that is off by a multiple of PI/2 per symbol
            double rateHint = mMeasurement != null && Double.isFinite(mMeasurement.frequencyError()) ?
                    2.0 * Math.PI * mMeasurement.frequencyError() / mModulation.symbolRate() : 0.0;

            if(mTracker.process(symbol, i[TRACE_POINTS], q[TRACE_POINTS], rateHint, mDerotated))
            {
                mSymbolI[mSymbolPointer] = mDerotated[0];
                mSymbolQ[mSymbolPointer] = mDerotated[1];
                double phase = mTracker.getDerotationPhase();
                double rate = mTracker.getRate();

                for(int x = 0; x < TRACE_LENGTH; x++)
                {
                    double pointPhase = phase - rate * (TRACE_POINTS - x) / TRACE_POINTS;
                    double cos = Math.cos(pointPhase);
                    double sin = Math.sin(pointPhase);
                    mTrajectoryI[mTracePointer][x] = (float)(i[x] * cos + q[x] * sin);
                    mTrajectoryQ[mTracePointer][x] = (float)(q[x] * cos - i[x] * sin);
                }
            }
        }

        mSymbolPointer = (mSymbolPointer + 1) % SYMBOL_COUNT;
        mSymbolCount = Math.min(SYMBOL_COUNT, mSymbolCount + 1);
        mTracePointer = (mTracePointer + 1) % TRACE_COUNT;
        mTraceCount = Math.min(TRACE_COUNT, mTraceCount + 1);
    }

    /**
     * Updates the measurements from the symbol history.  JavaFX thread only.
     */
    void measure()
    {
        mMeasurement = ModulationMeasurement.measure(mSymbolDeviation, mSymbolLevel, mSymbolCount);
        mEvm = mModulation != null && mModulation.differential() ?
                ModulationMeasurement.evm(mSymbolI, mSymbolQ, mSymbolCount) : Double.NaN;
        mMagnitudeError = ModulationMeasurement.magnitudeError(mSymbolMagnitude, mSymbolCount);
    }

    /**
     * Current magnitude error percent, or NaN.  JavaFX thread only.
     */
    double getMagnitudeError()
    {
        return mMagnitudeError;
    }

    /**
     * Current measurements, or null.  JavaFX thread only.
     */
    ModulationMeasurement.Result getMeasurement()
    {
        return mMeasurement;
    }

    /**
     * Current EVM percent, or NaN.  JavaFX thread only.
     */
    double getEvm()
    {
        return mEvm;
    }

    /**
     * Median magnitude of the complex points, ignoring zero and non-finite magnitudes.
     * @param i inphase values
     * @param q quadrature values
     * @param count of values to evaluate, from the start of the arrays
     * @return median, or NaN when there are no valid values.
     */
    static double getMedianMagnitude(float[] i, float[] q, int count)
    {
        double[] valid = new double[count];
        int validCount = 0;

        for(int x = 0; x < count; x++)
        {
            double magnitude = Math.sqrt(i[x] * i[x] + q[x] * q[x]);

            if(magnitude > 0.0 && Double.isFinite(magnitude))
            {
                valid[validCount++] = magnitude;
            }
        }

        if(validCount == 0)
        {
            return Double.NaN;
        }

        Arrays.sort(valid, 0, validCount);
        int middle = validCount / 2;
        return validCount % 2 == 1 ? valid[middle] : (valid[middle - 1] + valid[middle]) / 2.0;
    }

    /**
     * Median magnitude of the most recent complex points at the symbol instants (SCALE_SYMBOLS), so that the I/Q scale
     * follows a level change (ie aiming an antenna) quickly.  JavaFX thread only.
     * @return median, or NaN when there are no valid points.
     */
    private double getRecentMedianMagnitude()
    {
        int count = Math.min(SCALE_SYMBOLS, mSymbolCount);
        float[] i = new float[count];
        float[] q = new float[count];

        for(int x = 0; x < count; x++)
        {
            int index = (mSymbolPointer - count + x + SYMBOL_COUNT) % SYMBOL_COUNT;
            i[x] = mSymbolI[index];
            q[x] = mSymbolQ[index];
        }

        return getMedianMagnitude(i, q, count);
    }

    /**
     * Median of the most recent signal magnitudes at the symbol instants (SCALE_SYMBOLS), the 0 dB reference of the
     * frequency constellation's level axis.  JavaFX thread only.
     * @return median, or NaN when there are no valid magnitudes.
     */
    private double getRecentMedianLevel()
    {
        int count = Math.min(SCALE_SYMBOLS, mSymbolCount);
        float[] magnitudes = new float[count];

        for(int x = 0; x < count; x++)
        {
            magnitudes[x] = mSymbolMagnitude[(mSymbolPointer - count + x + SYMBOL_COUNT) % SYMBOL_COUNT];
        }

        return getMedianMagnitude(magnitudes, new float[count], count);
    }

    /**
     * Histogram of the values across the range, ignoring values outside of it and non-finite values.
     * @return counts per bin.
     */
    static int[] histogram(float[] values, int count, double minimum, double maximum, int bins)
    {
        int[] histogram = new int[bins];

        for(int x = 0; x < count; x++)
        {
            double bin = (values[x] - minimum) / (maximum - minimum) * bins;

            if(bin >= 0 && bin < bins)
            {
                histogram[(int)bin]++;
            }
        }

        return histogram;
    }

    /**
     * Draws the tiles and updates the measurements.  JavaFX thread only.
     */
    void draw()
    {
        mMeasurements.update();
        mEyeTile.draw();
        mFrequencyTile.draw();
        mDistributionTile.draw();

        if(mModulation != null && mModulation.differential())
        {
            mTrajectoryTile.draw();
            mIQTile.draw();
        }
    }

    /**
     * Measured frequency error removed from the plotted deviations, in Hertz, or 0 when not measured.
     */
    private double getPlotOffset()
    {
        return mMeasurement != null && Double.isFinite(mMeasurement.frequencyError()) ? mMeasurement.frequencyError() :
                0.0;
    }

    /**
     * Plotted deviation range, in Hertz
     */
    private double getDeviationRange()
    {
        return DEVIATION_RANGE * (mModulation != null ? mModulation.outerDeviation() : 1.0);
    }

    private void dotted(GraphicsContext gc, double x1, double y1, double x2, double y2)
    {
        gc.setStroke(mGridColor);
        gc.setLineWidth(1.0);
        gc.setLineDashes(2, 4);
        gc.strokeLine(x1, y1, x2, y2);
        gc.setLineDashes((double[])null);
    }

    /**
     * Labels the symbol levels (-3, -1, 1, 3) along the bottom of a frequency axis tile, under the nominal deviations.
     */
    private void drawLevelLabels(GraphicsContext gc, double width, double height)
    {
        double xScale = width / (2.0 * getDeviationRange());
        gc.setFill(mTextColor);
        gc.setTextAlign(TextAlignment.CENTER);
        gc.setTextBaseline(VPos.BOTTOM);

        for(double level : LEVELS)
        {
            double x = width / 2.0 + level * mModulation.outerDeviation() / 3.0 * xScale;
            gc.fillText(String.valueOf((int)level), x, height - 2);
        }
    }

    private void drawEye(GraphicsContext gc, double width, double height)
    {
        if(mModulation == null)
        {
            return;
        }

        double range = getDeviationRange();
        double yScale = height / (2.0 * range);
        double xScale = width / (2.0 * TRACE_POINTS);
        double centerY = height / 2.0;
        double offset = getPlotOffset();

        for(double level : LEVELS)
        {
            double y = centerY - level * mModulation.outerDeviation() / 3.0 * yScale;
            dotted(gc, 0, y, width, y);
        }

        dotted(gc, width / 2.0, 0, width / 2.0, height);
        gc.setStroke(mPointColor);
        gc.setLineWidth(1.0);
        gc.setGlobalAlpha(TRACE_ALPHA);
        double[] xs = new double[2 * TRACE_POINTS + 1];
        double[] ys = new double[xs.length];

        for(int trace = 0; trace < mTraceCount; trace++)
        {
            float[] eye = mEye[trace];
            int points = 0;

            for(int x = 0; x < eye.length; x++)
            {
                if(Float.isFinite(eye[x]))
                {
                    xs[points] = x * xScale;
                    //Off scale beyond the canvas, which spans +/- range
                    ys[points] = centerY - (eye[x] - offset) * yScale;
                    points++;
                }
                else if(points > 0)
                {
                    gc.strokePolyline(xs, ys, points);
                    points = 0;
                }
            }

            if(points > 1)
            {
                gc.strokePolyline(xs, ys, points);
            }
        }

        gc.setGlobalAlpha(1.0);
    }

    private void drawFrequencyConstellation(GraphicsContext gc, double width, double height)
    {
        if(mModulation == null)
        {
            return;
        }

        double range = getDeviationRange();
        double xScale = width / (2.0 * range);
        double centerX = width / 2.0;
        double marker = Math.min(MARKER_SIZE, height / 8.0);
        //Level axis from LEVEL_TOP (top) to LEVEL_BOTTOM (above the symbol level labels), with the deviation axis at 0 dB
        double top = marker;
        double levelScale = (height - LABEL_HEIGHT - top) / (LEVEL_TOP - LEVEL_BOTTOM);
        double centerY = top + LEVEL_TOP * levelScale;
        drawLevelLabels(gc, width, height);
        gc.setStroke(mGridColor);
        gc.strokeLine(0, centerY, width, centerY);
        gc.strokeLine(centerX, top, centerX, top + (LEVEL_TOP - LEVEL_BOTTOM) * levelScale);

        //Level axis: dotted every 6 dB and at the bottom, labeled on the left
        gc.setFill(mTextColor);
        gc.setTextAlign(TextAlignment.LEFT);
        gc.setTextBaseline(VPos.CENTER);

        for(double db : LEVEL_GRID)
        {
            double y = centerY - db * levelScale;

            if(db != 0.0)
            {
                dotted(gc, 0, y, width, y);
            }

            gc.fillText(String.format("%+.0f dB", db), 2, y);
        }

        //Bull's-eye markers at the nominal deviation for each symbol level
        gc.setStroke(mTextColor);

        for(double level : LEVELS)
        {
            double x = centerX + level * mModulation.outerDeviation() / 3.0 * xScale;
            gc.strokeOval(x - marker, centerY - marker, 2 * marker, 2 * marker);
            gc.strokeOval(x - marker / 3, centerY - marker / 3, 2 * marker / 3, 2 * marker / 3);
        }

        //Points: deviation across, magnitude error (dB from the recent median level) up and down
        double offset = getPlotOffset();
        double reference = getRecentMedianLevel();
        int oldest = (mSymbolPointer - mSymbolCount + SYMBOL_COUNT) % SYMBOL_COUNT;
        gc.setFill(mPointColor);

        for(int age = 0; age < mSymbolCount; age++)
        {
            if(age % Math.max(1, mSymbolCount / AGE_STEPS) == 0)
            {
                gc.setGlobalAlpha(MIN_ALPHA + (1.0 - MIN_ALPHA) * age / mSymbolCount);
            }

            int index = (oldest + age) % SYMBOL_COUNT;
            float deviation = mSymbolDeviation[index];

            float magnitude = mSymbolMagnitude[index];
            double db = reference > 0.0 && Float.isFinite(magnitude) ? 20.0 * Math.log10(magnitude / reference) : 0.0;

            //Points beyond the level axis or the deviation range are off scale and not drawn
            if(Float.isFinite(deviation) && Math.abs(deviation - offset) <= range && db <= LEVEL_TOP &&
                    db >= LEVEL_BOTTOM)
            {
                double x = centerX + (deviation - offset) * xScale;
                double y = centerY - db * levelScale;
                gc.fillRect(x - POINT_SIZE / 2, y - POINT_SIZE / 2, POINT_SIZE, POINT_SIZE);
            }
        }

        gc.setGlobalAlpha(1.0);
    }

    private void drawDistribution(GraphicsContext gc, double width, double height)
    {
        if(mModulation == null)
        {
            return;
        }

        double range = getDeviationRange();
        double centerX = width / 2.0;
        double xScale = width / (2.0 * range);

        for(double level : LEVELS)
        {
            double x = centerX + level * mModulation.outerDeviation() / 3.0 * xScale;
            dotted(gc, x, 0, x, height - LABEL_HEIGHT);
        }

        drawLevelLabels(gc, width, height);
        double offset = getPlotOffset();
        int[] histogram = histogram(mSymbolDeviation, mSymbolCount, offset - range, offset + range, HISTOGRAM_BINS);
        int peak = Arrays.stream(histogram).max().orElse(0);

        if(peak == 0)
        {
            return;
        }

        double base = height - LABEL_HEIGHT;
        double yScale = (base - 4) / peak;
        double[] xs = new double[HISTOGRAM_BINS];
        double[] ys = new double[HISTOGRAM_BINS];

        for(int bin = 0; bin < HISTOGRAM_BINS; bin++)
        {
            xs[bin] = (bin + 0.5) * width / HISTOGRAM_BINS;
            ys[bin] = base - histogram[bin] * yScale;
        }

        gc.setStroke(mPointColor);
        gc.setLineWidth(1.0);
        gc.strokePolyline(xs, ys, HISTOGRAM_BINS);
    }

    /**
     * Scale and grid of the I/Q tiles: axes, unit circle and markers at the eight positions.
     * @return pixels per unit (median magnitude), or NaN when there are no points.
     */
    private double drawIQGrid(GraphicsContext gc, double width, double height)
    {
        double centerX = width / 2.0;
        double centerY = height / 2.0;
        double scale = Math.min(width, height) * 0.48 / MAX_RADIUS;
        gc.setStroke(mGridColor);
        gc.setLineWidth(1.0);
        gc.strokeLine(centerX - MAX_RADIUS * scale, centerY, centerX + MAX_RADIUS * scale, centerY);
        gc.strokeLine(centerX, centerY - MAX_RADIUS * scale, centerX, centerY + MAX_RADIUS * scale);
        gc.strokeOval(centerX - scale, centerY - scale, 2 * scale, 2 * scale);
        gc.setStroke(mTextColor);
        double marker = MARKER_SIZE / 2.0;

        for(int k = 0; k < 8; k++)
        {
            double x = centerX + Math.cos(k * QUARTER_PI) * scale;
            double y = centerY - Math.sin(k * QUARTER_PI) * scale;
            gc.strokeOval(x - marker, y - marker, 2 * marker, 2 * marker);
        }

        double reference = getRecentMedianMagnitude();
        return reference > 0.0 ? scale / reference : Double.NaN;
    }

    private void drawTrajectory(GraphicsContext gc, double width, double height)
    {
        double scale = drawIQGrid(gc, width, height);

        if(!Double.isFinite(scale))
        {
            return;
        }

        double centerX = width / 2.0;
        double centerY = height / 2.0;
        double limit = Math.min(width, height) * 0.48;
        gc.setStroke(mPointColor);
        gc.setGlobalAlpha(TRACE_ALPHA);
        double[] xs = new double[TRACE_LENGTH];
        double[] ys = new double[TRACE_LENGTH];

        for(int trace = 0; trace < mTraceCount; trace++)
        {
            int points = 0;

            for(int x = 0; x < TRACE_LENGTH; x++)
            {
                float i = mTrajectoryI[trace][x];
                float q = mTrajectoryQ[trace][x];

                //Points beyond the plot radius are off scale: the trajectory breaks there
                if(Float.isFinite(i) && Float.isFinite(q) && Math.hypot(i * scale, q * scale) <= limit)
                {
                    xs[points] = centerX + i * scale;
                    ys[points] = centerY - q * scale;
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
        }

        gc.setGlobalAlpha(1.0);
    }

    private void drawIQConstellation(GraphicsContext gc, double width, double height)
    {
        double scale = drawIQGrid(gc, width, height);

        if(!Double.isFinite(scale))
        {
            return;
        }

        double centerX = width / 2.0;
        double centerY = height / 2.0;
        double limit = Math.min(width, height) * 0.48;
        int oldest = (mSymbolPointer - mSymbolCount + SYMBOL_COUNT) % SYMBOL_COUNT;
        gc.setFill(mPointColor);

        for(int age = 0; age < mSymbolCount; age++)
        {
            if(age % Math.max(1, mSymbolCount / AGE_STEPS) == 0)
            {
                gc.setGlobalAlpha(MIN_ALPHA + (1.0 - MIN_ALPHA) * age / mSymbolCount);
            }

            int index = (oldest + age) % SYMBOL_COUNT;

            double x = mSymbolI[index] * scale;
            double y = mSymbolQ[index] * scale;

            //Points beyond the plot radius are off scale and not drawn
            if(Math.hypot(x, y) <= limit)
            {
                gc.fillRect(centerX + x - POINT_SIZE / 2, centerY - y - POINT_SIZE / 2, POINT_SIZE, POINT_SIZE);
            }
        }

        gc.setGlobalAlpha(1.0);
    }

    /**
     * Draws a tile's canvas
     */
    private interface Painter
    {
        void paint(GraphicsContext gc, double width, double height);
    }

    /**
     * Tile: a title and a canvas.  JavaFX thread only.
     */
    private class Tile extends VBox
    {
        private final Canvas mCanvas = new Canvas();
        private final Painter mPainter;

        Tile(String title, Painter painter)
        {
            mPainter = painter;
            getStyleClass().add("modulation-tile");
            Label label = new Label(title);
            label.setPadding(new Insets(0, 4, 0, 4));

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
            getChildren().addAll(label, canvasPane);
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
        private final Label mFrequencyError = new Label();
        private final Label mSymbolDeviation = new Label();
        private final Label mFidelity = new Label();
        private final Label mEvmLabel = new Label();
        private final Label mEvmValue = new Label();
        private final Label mMagnitudeErrorValue = new Label();

        Measurements()
        {
            getStyleClass().add("modulation-tile");
            Label title = new Label("Measurements");
            title.setPadding(new Insets(0, 4, 0, 4));
            GridPane grid = new GridPane();
            grid.setHgap(12);
            grid.setVgap(6);
            grid.setPadding(new Insets(8, 12, 8, 12));
            //The modulation quality figures are large, to follow while pointing an antenna
            grid.addRow(0, new Label("Mod Fidelity"), mFidelity);
            grid.addRow(1, mEvmLabel, mEvmValue);
            grid.addRow(2, new Label("Frequency Error"), mFrequencyError);
            grid.addRow(3, new Label("Symbol Deviation"), mSymbolDeviation);
            grid.addRow(4, new Label("Magnitude Error"), mMagnitudeErrorValue);
            for(Label value : new Label[]{mFidelity, mEvmValue, mFrequencyError, mSymbolDeviation, mMagnitudeErrorValue})
            {
                value.setMinWidth(Region.USE_PREF_SIZE);
            }

            mFidelity.getStyleClass().add("modulation-quality");
            mEvmValue.getStyleClass().add("modulation-quality");
            mEvmLabel.setText("EVM");
            setMinSize(0, 0);
            getChildren().addAll(title, grid);
        }

        void setDifferential(boolean differential)
        {
            mEvmLabel.setVisible(differential);
            mEvmValue.setVisible(differential);
            mEvmLabel.setManaged(differential);
            mEvmValue.setManaged(differential);
        }

        void update()
        {
            ModulationMeasurement.Result result = mMeasurement;
            boolean valid = result != null && Double.isFinite(result.symbolDeviation());
            mFrequencyError.setText(valid ? String.format("%.1f Hz", result.frequencyError()) : "-");
            mSymbolDeviation.setText(valid ? String.format("%.1f Hz (nominal %.0f)", result.symbolDeviation(),
                    mModulation.outerDeviation()) : "-");
            mFidelity.setText(valid ? String.format("%.2f %%", result.fidelity()) : "-");
            mEvmValue.setText(Double.isFinite(mEvm) ? String.format("%.2f %%", mEvm) : "-");
            mMagnitudeErrorValue.setText(Double.isFinite(mMagnitudeError) ? String.format("%.2f %%", mMagnitudeError) :
                    "-");
        }
    }
}
