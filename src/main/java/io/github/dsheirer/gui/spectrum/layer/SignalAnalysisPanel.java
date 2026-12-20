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

import io.github.dsheirer.gui.spectrum.SpectralDisplayTheme;
import io.github.dsheirer.module.analyze.AnalysisChannel;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateGroup;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.HeuristicResult;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.StringConverter;

/**
 * Panel that shows a signal analysis beside the analyzed signal: the frequency and signal measurements, the analysis
 * timer and controls, the best matching protocol with its system details, every protocol and signaling candidate with
 * its score, and the signal heuristics.  Candidates with no evidence are hidden unless the user asks to see them.
 *
 * The panel takes its colors from the spectral display theme.  Use it on the JavaFX application thread.
 */
public class SignalAnalysisPanel extends VBox
{
    public static final double WIDTH = 340;
    /**
     * Analysis durations offered, in seconds
     */
    public static final List<Integer> DURATIONS = List.of(10, 30, 60, 120, 300);
    private static final DecimalFormat FREQUENCY_FORMAT = new DecimalFormat("0.00000");
    private static final DecimalFormat OFFSET_FORMAT = new DecimalFormat("+0;-0");
    private static final DecimalFormat KHZ_FORMAT = new DecimalFormat("0.0");
    private static final DecimalFormat DB_FORMAT = new DecimalFormat("0");
    private static final double NAME_WIDTH = 128;
    private static final double BAR_WIDTH = 64;
    private static final double BAR_HEIGHT = 7;
    private static final double PERCENT_WIDTH = 34;
    private static final Font TITLE_FONT = Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, 13);
    private static final Font BOLD_FONT = Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, 11);
    private static final Font FONT = Font.font(11);
    private static final Font SMALL_FONT = Font.font(10);
    private static final Color LIKELY_COLOR = Color.web("#3fb950");
    private static final Color POSSIBLE_COLOR = Color.web("#d29922");

    private final IntegerProperty mDurationSeconds = new SimpleIntegerProperty(30);
    private final BooleanProperty mShowAll = new SimpleBooleanProperty(false);
    private final Label mTitle = new Label("Signal Analysis");
    private final Label mSignalLine = new Label();
    private final Label mStatusLine = new Label();
    private final Label mBestLine = new Label();
    private final Label mBestDetails = new Label();
    private final Rectangle mTimerTrack = new Rectangle(WIDTH - 24, 3);
    private final Rectangle mTimerFill = new Rectangle(0, 3);
    private final Button mStopRestartButton = new Button("Stop");
    private final Button mCloseButton = new Button("\u2715");
    private final Button mPlayButton = new Button("Play now");
    private final Tooltip mPlayTooltip = new Tooltip();
    private final ComboBox<Integer> mDurationCombo = new ComboBox<>();
    private final CheckBox mShowAllCheck = new CheckBox("Show rows without evidence");
    private final VBox mRows = new VBox(2);
    private final ScrollPane mScrollPane = new ScrollPane(mRows);
    private final List<Label> mThemedLabels = new ArrayList<>();
    private SpectralDisplayTheme mTheme;
    private AnalysisSnapshot mSnapshot;
    private long mFrequency;
    private long mDurationMillis;
    private Runnable mStopAction;
    private Runnable mRestartAction;
    private Runnable mPlayAction;
    //Optional action on a completed analysis's result, e.g. adding the signal to a survey
    private final Button mResultButton = new Button();
    private final Tooltip mResultTooltip = new Tooltip();
    private final HBox mResultRow = new HBox(mResultButton);
    private String mResultText;
    private String mResultDoneText;
    private Function<AnalysisSnapshot,String> mResultDescription;
    private Predicate<AnalysisSnapshot> mResultAction;
    private boolean mResultDone;

    /**
     * Constructs an instance
     */
    public SignalAnalysisPanel()
    {
        setSpacing(4);
        setPadding(new Insets(8, 10, 8, 10));
        setPrefWidth(WIDTH);
        setMinWidth(WIDTH);
        setMaxWidth(WIDTH);
        setFillWidth(true);

        mTitle.setFont(TITLE_FONT);
        mCloseButton.setFocusTraversable(false);
        mCloseButton.setTooltip(new Tooltip("Close the analysis"));
        mCloseButton.setStyle("-fx-padding: 0 5 0 5; -fx-font-size: 10;");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox titleRow = new HBox(6, mTitle, spacer, mCloseButton);
        titleRow.setAlignment(Pos.CENTER_LEFT);

        mSignalLine.setFont(FONT);
        mSignalLine.setWrapText(true);
        mStatusLine.setFont(FONT);
        StackPane timer = new StackPane(mTimerTrack, mTimerFill);
        StackPane.setAlignment(mTimerFill, Pos.CENTER_LEFT);
        timer.setAlignment(Pos.CENTER_LEFT);

        mStopRestartButton.setFocusTraversable(false);
        mStopRestartButton.setOnAction(e -> {
            if(mSnapshot != null && isRunning(mSnapshot.state()))
            {
                run(mStopAction);
            }
            else
            {
                run(mRestartAction);
            }
        });
        mDurationCombo.getItems().addAll(DURATIONS);
        mDurationCombo.setFocusTraversable(false);
        mDurationCombo.setConverter(new StringConverter<>()
        {
            @Override
            public String toString(Integer seconds)
            {
                return seconds == null ? "" : seconds < 60 ? seconds + " s" : (seconds / 60) + " min";
            }

            @Override
            public Integer fromString(String string)
            {
                return null;
            }
        });
        mDurationCombo.setTooltip(new Tooltip("How long the analysis runs.  Restart to use a new duration."));
        mDurationCombo.valueProperty().addListener((ob, ov, nv) -> {
            if(nv != null)
            {
                mDurationSeconds.set(nv);
            }
        });
        mDurationSeconds.addListener((ob, ov, nv) -> mDurationCombo.setValue(nv.intValue()));
        mDurationCombo.setValue(mDurationSeconds.get());
        Label durationLabel = themed(new Label("Duration"), FONT);
        mPlayButton.setFocusTraversable(false);
        mPlayButton.setTooltip(mPlayTooltip);
        mPlayButton.setVisible(false);
        mPlayButton.setManaged(false);
        Region controlsSpacer = new Region();
        HBox.setHgrow(controlsSpacer, Priority.ALWAYS);
        HBox controls = new HBox(6, mStopRestartButton, durationLabel, mDurationCombo, controlsSpacer, mPlayButton);
        controls.setAlignment(Pos.CENTER_LEFT);

        mBestLine.setFont(BOLD_FONT);
        mBestLine.setWrapText(true);
        mBestDetails.setFont(FONT);
        mBestDetails.setWrapText(true);

        mShowAllCheck.setFont(SMALL_FONT);
        mShowAllCheck.setFocusTraversable(false);
        mShowAllCheck.selectedProperty().bindBidirectional(mShowAll);
        mShowAll.addListener((ob, ov, nv) -> rebuildRows());

        mScrollPane.setFitToWidth(true);
        mScrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        mScrollPane.setStyle("-fx-background-color: transparent; -fx-background: transparent; " +
            "-fx-background-insets: 0; -fx-padding: 0;");
        VBox.setVgrow(mScrollPane, Priority.ALWAYS);
        //The scroll pane skin caches its viewport as an image, which can show the rows of an earlier snapshot
        mScrollPane.skinProperty().addListener((ob, ov, nv) -> {
            if(nv != null && mScrollPane.lookup(".viewport") != null)
            {
                mScrollPane.lookup(".viewport").setCache(false);
            }
        });

        mResultButton.setFocusTraversable(false);
        mResultButton.setTooltip(mResultTooltip);
        mResultButton.setOnAction(e -> {
            AnalysisSnapshot snapshot = mSnapshot;
            Predicate<AnalysisSnapshot> action = mResultAction;

            if(snapshot != null && action != null && action.test(snapshot))
            {
                mResultDone = true;
                updateHeader();
            }
        });
        mResultRow.setAlignment(Pos.CENTER_RIGHT);
        mResultRow.setVisible(false);
        mResultRow.setManaged(false);

        mThemedLabels.addAll(List.of(mTitle, mSignalLine, mStatusLine, mBestDetails, durationLabel));

        getChildren().addAll(titleRow, mSignalLine, mStatusLine, timer, controls, mBestLine, mBestDetails,
            mResultRow, mScrollPane, mShowAllCheck);
    }

    /**
     * Analysis duration in seconds that the user selected
     */
    public IntegerProperty durationSecondsProperty()
    {
        return mDurationSeconds;
    }

    /**
     * Whether candidates without evidence are listed
     */
    public BooleanProperty showAllProperty()
    {
        return mShowAll;
    }

    /**
     * Sets the actions of the panel buttons
     * @param stop ends the analysis early
     * @param restart starts a new analysis of the frequency
     * @param close ends the analysis and closes the panel
     * @param play adds a channel for the identified protocol to the playlist and starts it, or null when the display
     * has no playlist
     */
    public void setActions(Runnable stop, Runnable restart, Runnable close, Runnable play)
    {
        mStopAction = stop;
        mRestartAction = restart;
        mPlayAction = play;
        mCloseButton.setOnAction(e -> run(close));
        mPlayButton.setOnAction(e -> run(mPlayAction));
    }

    /**
     * Sets an action on a completed analysis's result, shown as a button below the result, e.g. adding the signal to
     * a survey.  The button is shown once the analysis completes, while the description gives a tooltip for the result.
     * @param text of the button
     * @param doneText of the disabled button once the action succeeded for the analysis
     * @param description of what the action does with the result, the button's tooltip, or null when the action
     * doesn't apply to the result, which hides the button
     * @param action on the result, returning true when it succeeded
     */
    public void setResultAction(String text, String doneText, Function<AnalysisSnapshot,String> description,
                                Predicate<AnalysisSnapshot> action)
    {
        mResultText = text;
        mResultDoneText = doneText;
        mResultDescription = description;
        mResultAction = action;
        mResultButton.setText(text);
        updateHeader();
    }

    /**
     * Updates the result action's button
     */
    private void updateResultAction(AnalysisSnapshot snapshot)
    {
        String description = mResultAction != null && snapshot != null && snapshot.state() == AnalysisState.COMPLETE &&
            mResultDescription != null ? mResultDescription.apply(snapshot) : null;
        boolean shown = description != null;
        mResultRow.setVisible(shown);
        mResultRow.setManaged(shown);

        if(shown)
        {
            mResultButton.setText(mResultDone ? mResultDoneText : mResultText);
            mResultButton.setDisable(mResultDone);
            mResultTooltip.setText(description);
        }
    }

    /**
     * Sets the colors from the theme
     */
    public void setTheme(SpectralDisplayTheme theme)
    {
        mTheme = theme;

        if(theme == null)
        {
            return;
        }

        Color background = theme.getBackground(0.94);
        Color border = theme.getLine(0.6);
        setStyle("-fx-background-color: " + css(background) + "; -fx-background-radius: 5; -fx-border-color: " +
            css(border) + "; -fx-border-radius: 5; -fx-border-width: 1;");
        mTimerTrack.setFill(theme.getLine(0.25));
        mTimerFill.setFill(theme.getTrace());
        mShowAllCheck.setTextFill(theme.getText());

        for(Label label: mThemedLabels)
        {
            label.setTextFill(theme.getText());
        }

        updateHeader();
        rebuildRows();
    }

    /**
     * Shows a new analysis of the frequency, before its first snapshot
     * @param frequency analyzed
     * @param durationMillis of the analysis
     */
    public void start(long frequency, long durationMillis)
    {
        mFrequency = frequency;
        mDurationMillis = durationMillis;
        mSnapshot = null;
        mResultDone = false;
        updateHeader();
        rebuildRows();
    }

    /**
     * Shows an analysis snapshot
     */
    public void update(AnalysisSnapshot snapshot)
    {
        mSnapshot = snapshot;
        updateHeader();
        rebuildRows();
    }

    /**
     * Updates the measurements, timer, status and best match
     */
    private void updateHeader()
    {
        AnalysisSnapshot snapshot = mSnapshot;
        StringBuilder signal = new StringBuilder(FREQUENCY_FORMAT.format(mFrequency / 1E6)).append(" MHz");

        if(snapshot != null && snapshot.occupiedBandwidth() > 0)
        {
            signal.append(" \u00B7 centered ").append(OFFSET_FORMAT.format(snapshot.centerOffset())).append(" Hz")
                .append(" \u00B7 ").append(KHZ_FORMAT.format(snapshot.occupiedBandwidth() / 1000.0)).append(" kHz");

            if(!Double.isNaN(snapshot.snr()))
            {
                signal.append(" \u00B7 SNR ").append(DB_FORMAT.format(snapshot.snr())).append(" dB");
            }
        }

        mSignalLine.setText(signal.toString());

        long elapsed = snapshot != null ? snapshot.elapsedMillis() : 0;
        AnalysisState state = snapshot != null ? snapshot.state() : AnalysisState.ACQUIRING;
        String status = state.getLabel();

        if(isRunning(state))
        {
            long remaining = Math.max(0, mDurationMillis - elapsed);
            status += " \u00B7 " + ((remaining + 999) / 1000) + " s left";
        }
        else if(state == AnalysisState.COMPLETE)
        {
            status += " \u00B7 " + (elapsed / 1000) + " s analyzed";
        }

        if(snapshot != null && snapshot.message() != null)
        {
            status += "\n" + snapshot.message();
        }

        mStatusLine.setText(status);
        mStatusLine.setWrapText(true);
        double fraction = mDurationMillis > 0 ? Math.min(1.0, (double)elapsed / mDurationMillis) : 0.0;
        mTimerFill.setWidth(mTimerTrack.getWidth() * (state == AnalysisState.COMPLETE ? 1.0 : fraction));
        mStopRestartButton.setText(isRunning(state) ? "Stop" : "Restart");

        updateResultAction(snapshot);
        CandidateResult best = snapshot != null ? snapshot.getBestProtocol() : null;
        boolean playable = mPlayAction != null && AnalysisChannel.isPlayable(snapshot);
        mPlayButton.setVisible(playable);
        mPlayButton.setManaged(playable);

        if(playable)
        {
            mPlayTooltip.setText("Adds a " + best.name() + " channel at " + AnalysisChannel.getFrequencyLabel(snapshot) +
                " MHz to the playlist and starts it");
        }

        if(best != null && best.score() >= 0.5)
        {
            mBestLine.setText((best.score() >= 0.8 ? "Identified: " : "Possibly: ") + best.name());
            mBestLine.setTextFill(best.score() >= 0.8 ? LIKELY_COLOR : POSSIBLE_COLOR);
            mBestDetails.setText(best.details());
            mBestDetails.setVisible(best.details() != null);
            mBestDetails.setManaged(best.details() != null);
        }
        else
        {
            mBestLine.setText(state == AnalysisState.ERROR ? "Analysis failed" : "No protocol identified" +
                (isRunning(state) ? " yet" : ""));
            mBestLine.setTextFill(mTheme != null ? mTheme.getText() : Color.GRAY);
            mBestDetails.setVisible(false);
            mBestDetails.setManaged(false);
        }
    }

    /**
     * Rebuilds the candidate and heuristic rows
     */
    private void rebuildRows()
    {
        mRows.getChildren().clear();
        AnalysisSnapshot snapshot = mSnapshot;

        if(snapshot == null || mTheme == null)
        {
            return;
        }

        //The best match's details show under the headline, not again in its row
        CandidateResult best = snapshot.getBestProtocol();
        String headlined = best != null && best.score() >= 0.5 ? best.name() : null;

        for(CandidateGroup group: CandidateGroup.values())
        {
            List<CandidateResult> results = new ArrayList<>();
            int hidden = 0;

            for(CandidateResult result: snapshot.candidates())
            {
                if(result.group() == group)
                {
                    if(mShowAll.get() || result.score() > 0 || result.validMessages() > 0)
                    {
                        results.add(result);
                    }
                    else
                    {
                        hidden++;
                    }
                }
            }

            if(results.isEmpty() && hidden == 0)
            {
                continue;
            }

            mRows.getChildren().add(createHeader(group.getLabel()));

            for(CandidateResult result: results)
            {
                String details = result.name().equals(headlined) ? null : result.details();
                mRows.getChildren().add(createRow(result.name(), result.score(), result.evidence(), details,
                    result.status() != null));
            }

            if(hidden > 0)
            {
                Label none = themed(new Label(hidden + " more with no evidence"), SMALL_FONT);
                none.setOpacity(0.6);
                mRows.getChildren().add(none);
            }
        }

        for(HeuristicResult.Group group: HeuristicResult.Group.values())
        {
            List<HeuristicResult> results = new ArrayList<>();
            int hidden = 0;

            for(HeuristicResult result: snapshot.heuristics())
            {
                if(result.heuristic().getGroup() == group)
                {
                    if(mShowAll.get() || result.value() != null || (!result.isMeasurement() && result.score() > 0))
                    {
                        results.add(result);
                    }
                    else
                    {
                        hidden++;
                    }
                }
            }

            if(results.isEmpty() && hidden == 0)
            {
                continue;
            }

            mRows.getChildren().add(createHeader(group.getLabel()));

            for(HeuristicResult result: results)
            {
                mRows.getChildren().add(result.isMeasurement() ?
                    createMeasurementRow(result.heuristic().getLabel(), result.value()) :
                    createRow(result.heuristic().getLabel(), result.score(), null, result.value(), false));
            }

            if(hidden > 0)
            {
                Label none = themed(new Label(hidden + " more with no evidence"), SMALL_FONT);
                none.setOpacity(0.6);
                mRows.getChildren().add(none);
            }
        }
    }

    private Label createHeader(String text)
    {
        Label header = themed(new Label(text.toUpperCase()), Font.font(Font.getDefault().getFamily(),
            FontWeight.BOLD, 10));
        header.setOpacity(0.7);
        header.setPadding(new Insets(6, 0, 1, 0));
        return header;
    }

    /**
     * Row with the name, score bar and percentage, and the evidence, then a details line
     */
    private VBox createRow(String name, double score, String evidence, String details, boolean disabled)
    {
        Label nameLabel = themed(new Label(name), FONT);
        nameLabel.setMinWidth(NAME_WIDTH);
        nameLabel.setPrefWidth(NAME_WIDTH);
        nameLabel.setMaxWidth(NAME_WIDTH);

        Rectangle track = new Rectangle(BAR_WIDTH, BAR_HEIGHT, mTheme.getLine(0.2));
        Rectangle fill = new Rectangle(BAR_WIDTH * Math.max(0.0, Math.min(1.0, score)), BAR_HEIGHT,
            score >= 0.8 ? LIKELY_COLOR : score >= 0.4 ? POSSIBLE_COLOR : mTheme.getLine(0.6));
        StackPane bar = new StackPane(track, fill);
        StackPane.setAlignment(fill, Pos.CENTER_LEFT);
        bar.setAlignment(Pos.CENTER_LEFT);

        Label percent = themed(new Label(Math.round(score * 100) + "%"), FONT);
        percent.setMinWidth(PERCENT_WIDTH);
        percent.setAlignment(Pos.CENTER_RIGHT);

        HBox line = new HBox(6, nameLabel, bar, percent);
        line.setAlignment(Pos.CENTER_LEFT);
        VBox row = new VBox(0, line);
        String secondLine = evidence == null ? details : details == null ? evidence : evidence + " \u00B7 " + details;

        if(secondLine != null)
        {
            Label detailsLabel = themed(new Label(secondLine), SMALL_FONT);
            detailsLabel.setWrapText(true);
            detailsLabel.setOpacity(0.8);
            detailsLabel.setPadding(new Insets(0, 0, 0, 10));
            row.getChildren().add(detailsLabel);
        }

        if(disabled || score <= 0)
        {
            row.setOpacity(disabled ? 0.45 : 0.75);
        }

        return row;
    }

    /**
     * Row with the name of a measurement, which has no score, and its value
     */
    private VBox createMeasurementRow(String name, String value)
    {
        VBox row = new VBox(0, themed(new Label(name), FONT));

        if(value != null)
        {
            Label valueLabel = themed(new Label(value), SMALL_FONT);
            valueLabel.setWrapText(true);
            valueLabel.setOpacity(0.8);
            valueLabel.setPadding(new Insets(0, 0, 0, 10));
            row.getChildren().add(valueLabel);
        }
        else
        {
            row.setOpacity(0.75);
        }

        return row;
    }

    /**
     * Sets the font and theme text color of a label
     */
    private Label themed(Label label, Font font)
    {
        label.setFont(font);

        if(mTheme != null)
        {
            label.setTextFill(mTheme.getText());
        }

        return label;
    }

    private static boolean isRunning(AnalysisState state)
    {
        return state == AnalysisState.ACQUIRING || state == AnalysisState.ANALYZING;
    }

    private static void run(Runnable action)
    {
        if(action != null)
        {
            action.run();
        }
    }

    private static String css(Color color)
    {
        return String.format(Locale.ROOT, "rgba(%d,%d,%d,%.3f)", (int)Math.round(color.getRed() * 255),
            (int)Math.round(color.getGreen() * 255), (int)Math.round(color.getBlue() * 255), color.getOpacity());
    }
}
