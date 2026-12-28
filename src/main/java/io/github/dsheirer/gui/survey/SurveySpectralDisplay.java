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

import io.github.dsheirer.gui.spectrum.ChannelMenus;
import io.github.dsheirer.gui.spectrum.DftSpectralDisplay;
import io.github.dsheirer.gui.spectrum.SpectralDisplayModel;
import io.github.dsheirer.gui.spectrum.layer.ChannelCardLayer;
import io.github.dsheirer.gui.spectrum.layer.SignalAnalysisLayer;
import io.github.dsheirer.gui.spectrum.layer.SignalAnalysisPanel;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.survey.SurveyBasebandExtraction;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyFingerprint;
import io.github.dsheirer.module.survey.SurveyManager;
import io.github.dsheirer.module.survey.SurveyModel;
import io.github.dsheirer.module.survey.SurveyRecording;
import io.github.dsheirer.module.survey.SurveyRecordings;
import io.github.dsheirer.module.survey.SurveySignalTools;
import io.github.dsheirer.properties.SystemProperties;
import io.github.dsheirer.source.ISourceEventProcessor;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.recording.RecordingTuner;
import io.github.dsheirer.source.tuner.recording.RecordingTunerController;
import io.github.dsheirer.util.DesktopLauncher;
import io.github.dsheirer.util.ThreadPool;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.Path;
import io.github.dsheirer.controller.NamingThreadFactory;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.MenuItem;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Spectral display of a survey, shown in place of the main spectral display while the Survey tab is selected.  It
 * shows the sample stream of the live survey's tuner, following the tuner as the survey moves it from window to
 * window, with the survey's signals drawn over the spectrum and waterfall by the {@link SurveyLayer}.
 *
 * For a survey of a recording, being surveyed or opened for review, it replays the recording in real time and loops
 * it, with a tuner of its own: the survey's tuner replays the recording once and often faster than real time.  A
 * folder survey shows each recording as the survey reaches it.  The playlist
 * channel, radio reference and signal analysis layers of the main display are left out, so they don't collide with
 * the survey's signals.
 *
 * The display has its own settings, so its zoom, averaging and the like don't change the main display's.
 *
 * Construct on the JavaFX application thread.  Dispose from another thread, since stopping the tuner's sample stream
 * can block.
 */
public class SurveySpectralDisplay extends DftSpectralDisplay implements ISourceEventProcessor
{
    private static final Logger LOGGER = LoggerFactory.getLogger(SurveySpectralDisplay.class);
    public static final String SETTINGS_PREFIX = "survey.spectral.display";
    private static final String SHOW_LABELS = "survey.labels";
    private static final String SHOW_LEGEND = "survey.legend";
    private static final String HOVER_DETAILS = "survey.hover.details";
    private static final String ANALYSIS_DURATION = "analysis.duration";
    private static final String ANALYSIS_SHOW_ALL = "analysis.show.all";
    //Detail noted on a signal that the user added from a signal analysis
    static final String ADDED_DETAIL = "Added";
    static final String MESSAGE_NO_SURVEY = "Start a survey, or open an earlier survey, to see its signals here";
    static final String MESSAGE_NOT_LIVE = "This survey isn't live - its signals are listed in the survey table";
    //Zooming to a selected signal: the display spans at least this many times the signal's width, and a signal
    //narrower than the minimum width is zoomed to as if it had it
    private static final double ZOOM_SPAN_FACTOR = 6.0;
    private static final double MINIMUM_ZOOM_BANDWIDTH_HZ = 6_250.0;
    static final String MESSAGE_NO_RECORDING = "The survey's recording isn't there anymore: ";
    static final String MESSAGE_PLAYBACK_ERROR = "Unable to play the survey's recording: ";
    private static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    //Time of the recording that a re-evaluation analyzes
    static final long REEVALUATION_WINDOW_MILLIS = 30_000;

    private final SurveyManager mSurveyManager;
    private final SurveyView mSurveyView;
    private final SurveyLayer mSurveyLayer;
    private final SignalAnalysisLayer mSignalAnalysisLayer;
    //Survey time the latest signal analysis started, or 0 when it isn't known.  JavaFX thread.
    private long mAnalysisStartTime;
    //Ends the signal analysis before the survey moves the tuner it's on
    private final Consumer<Tuner> mTunerMovingListener = tuner -> getSignalAnalysisLayer().stopOn(tuner);
    private final Object mTunerLock = new Object();
    private final ExecutorService mExecutor = Executors.newSingleThreadExecutor(
        new NamingThreadFactory("sdrtrunk survey spectral display"));
    private final ChangeListener<Set<Integer>> mSelectionListener;
    private final SurveyManager.Listener mManagerListener = new SurveyManager.Listener()
    {
        @Override
        public void modelChanged(SurveyModel model)
        {
            update();
        }

        @Override
        public void runningChanged(boolean running)
        {
            update();
        }
    };
    //Shows the signal listened to, with a stop button, whichever signal is selected
    private final SurveyListeningBar mListeningBar = new SurveyListeningBar(this::stopListening);
    private final Runnable mListeningListener = () -> runOnFxThread(this::updateListening);
    private Tuner mTuner;
    private boolean mProcessing;
    private volatile boolean mDisposed;
    //Real time, looping replay of the recording of the survey shown.  Display thread only.
    private volatile RecordingTuner mPlaybackTuner;
    private volatile Path mPlaybackPath;
    private String mPlaybackMessage;
    //Signal selected in the table that isn't in the tuner's range yet.  JavaFX thread only.
    private Integer mPendingZoomId;
    //Redraws each second while a signal's channel is extracted, so its card's time counts
    private final Timeline mExtractionTicker;
    //Re-evaluates signals for the survey view's details panels, or null without a survey view
    private final SurveyView.SignalReevaluator mReevaluator;
    //JavaFX thread only
    private boolean mWasExtracting;

    /**
     * Constructs an instance.  JavaFX thread.
     * @param surveyManager for the survey shown and its tuner
     * @param surveyView for the selected signals, and to select a signal from the display, or null
     */
    public SurveySpectralDisplay(SurveyManager surveyManager, SurveyView surveyView)
    {
        this(surveyManager, surveyView, new SurveyLayer(surveyView != null ? surveyView.getLayerActions() : null),
            new SignalAnalysisLayer());
    }

    private SurveySpectralDisplay(SurveyManager surveyManager, SurveyView surveyView, SurveyLayer surveyLayer,
                                  SignalAnalysisLayer signalAnalysisLayer)
    {
        //The analysis marks its signal over the survey's, and the channels card draws last, so it's on top
        super(SETTINGS_PREFIX, true, surveyLayer, signalAnalysisLayer, new ChannelCardLayer());
        mSurveyManager = surveyManager;
        mSurveyView = surveyView;
        mSurveyLayer = surveyLayer;
        mSignalAnalysisLayer = signalAnalysisLayer;

        //Analyzes a signal on the tuner shown, also one the survey missed: the survey holds the live tuner's
        //reservation, and ends the analysis before it retunes the tuner, as it does listening and extracting
        mSignalAnalysisLayer.setTunerSupplier(this::getTuner);
        mSignalAnalysisLayer.setAllowReservedTuner(true);
        mSurveyManager.getSignalTools().addTunerMovingListener(mTunerMovingListener);
        int duration = properties().get(key(ANALYSIS_DURATION), 30);
        mSignalAnalysisLayer.durationSecondsProperty().set(SignalAnalysisPanel.DURATIONS.contains(duration) ?
            duration : 30);
        mSignalAnalysisLayer.durationSecondsProperty().addListener((ob, ov, nv) ->
            save(ANALYSIS_DURATION, nv.intValue()));
        mSignalAnalysisLayer.showAllProperty().set(properties().get(key(ANALYSIS_SHOW_ALL), false));
        mSignalAnalysisLayer.showAllProperty().addListener((ob, ov, nv) -> save(ANALYSIS_SHOW_ALL, nv));
        //A signal that an analysis found is added to the survey, or updates the survey's signal at its frequency
        mSignalAnalysisLayer.setStartListener((tuner, frequency) -> mAnalysisStartTime = getSurveyTime(tuner));
        mSignalAnalysisLayer.setResultAction("Add to Survey", "Added to Survey", this::describeAddToSurvey,
            this::addToSurvey);

        mSurveyLayer.showLabelsProperty().set(properties().get(key(SHOW_LABELS), true));
        mSurveyLayer.showLabelsProperty().addListener((ob, ov, nv) -> save(SHOW_LABELS, nv));
        mSurveyLayer.showLegendProperty().set(properties().get(key(SHOW_LEGEND), true));
        mSurveyLayer.showLegendProperty().addListener((ob, ov, nv) -> save(SHOW_LEGEND, nv));
        mSurveyLayer.hoverDetailsProperty().set(properties().get(key(HOVER_DETAILS), true));
        mSurveyLayer.hoverDetailsProperty().addListener((ob, ov, nv) -> save(HOVER_DETAILS, nv));

        if(surveyView != null)
        {
            mSelectionListener = (ob, ov, nv) -> {
                mSurveyLayer.setSelectedIds(nv);

                //A single signal selected in the table is zoomed to, so it can be seen
                if(nv != null && nv.size() == 1)
                {
                    zoomToEntry(nv.iterator().next());
                }
                else
                {
                    mPendingZoomId = null;
                }
            };
            surveyView.selectedEntryIdsProperty().addListener(mSelectionListener);
            mSurveyLayer.setSelectedIds(surveyView.selectedEntryIdsProperty().get());
        }
        else
        {
            mSelectionListener = null;
        }

        //A signal selected while the tuner was elsewhere, or before the display had a source, is zoomed to when it
        //comes into view
        SpectralDisplayModel displayModel = getSpectralDisplay().getModel();
        displayModel.centerFrequencyProperty().addListener((ob, ov, nv) -> retryPendingZoom());
        displayModel.sampleRateProperty().addListener((ob, ov, nv) -> retryPendingZoom());

        getSpectralDisplay().messageProperty().set(MESSAGE_NO_SURVEY);
        //Left of the configuration panel, and moves aside while the panel is expanded
        StackPane.setAlignment(mListeningBar, Pos.TOP_RIGHT);
        StackPane.setMargin(mListeningBar, new Insets(6, 12, 6, 6));
        getChildren().add(mListeningBar);
        installConfigPanel();
        mListeningBar.translateXProperty().bind(getConfigPanel().widthProperty().negate());
        mSurveyLayer.setListeningId(() -> mSurveyManager.getSignalTools().getListeningId(mSurveyManager.getModel()));
        mSurveyManager.getSignalTools().addListeningListener(mListeningListener);
        updateListening();
        //Clicking the display focuses it, before a control in it takes the focus, so that Escape stops listening
        addEventFilter(MouseEvent.MOUSE_PRESSED, event -> requestFocus());
        addEventHandler(KeyEvent.KEY_PRESSED, event -> {
            if(event.getCode() == KeyCode.ESCAPE && mListeningBar.isVisible())
            {
                stopListening();
                event.consume();
            }
        });
        mSurveyLayer.setSignalMenuItems(this::getSignalMenuItems);
        mSurveyLayer.setSignalActivity(this::getSignalActivity);
        mSurveyLayer.setSignalMarker(this::getSignalMarker);

        //The details panels re-evaluate signals from the recording shown here
        if(mSurveyView != null)
        {
            mReevaluator = new SurveyView.SignalReevaluator()
            {
                @Override
                public String getUnavailableReason(SurveyEntry entry)
                {
                    return getReevaluationUnavailableReason(entry);
                }

                @Override
                public boolean isReevaluating(SurveyEntry entry)
                {
                    return entry != null &&
                        mSurveyManager.getSignalTools().getReevaluationPhase(entry.getId()) != null;
                }

                @Override
                public void reevaluate(SurveyEntry entry)
                {
                    SurveySpectralDisplay.this.reevaluate(entry);
                }
            };
            mSurveyView.setSignalReevaluator(mReevaluator);
        }
        else
        {
            mReevaluator = null;
        }
        //Keeps the extraction time on the signal card counting while the spectrum isn't changing, e.g. paused
        mExtractionTicker = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), event -> {
            boolean extracting = mSurveyManager.getSignalTools().isExtracting();

            //Once more after an extraction ends, so its marker goes away
            if(extracting || mWasExtracting)
            {
                getSpectralDisplay().requestRender();
            }

            mWasExtracting = extracting;
        }));
        mExtractionTicker.setCycleCount(Animation.INDEFINITE);
        mExtractionTicker.play();

        mSurveyManager.addListener(mManagerListener);
        update();
    }

    /**
     * Zooms to the signal, centered, at the deepest zoom where the display spans at least ZOOM_SPAN_FACTOR times its
     * width, so the signal and a little of the spectrum around it show.  When the signal is outside the tuner's range,
     * e.g. a live survey's tuner is on another window, it's zoomed to when the tuner comes back to it.  JavaFX thread.
     * @param id of the signal
     */
    private void zoomToEntry(int id)
    {
        mPendingZoomId = id;
        retryPendingZoom();
    }

    private void retryPendingZoom()
    {
        Integer id = mPendingZoomId;
        SurveyEntry entry = id != null ? mSurveyLayer.getEntry(id) : null;
        SpectralDisplayModel model = getSpectralDisplay().getModel();

        if(entry == null || !model.hasSource() || entry.getFrequency() < model.getMinFrequency() ||
           entry.getFrequency() > model.getMaxFrequency())
        {
            return;
        }

        mPendingZoomId = null;
        model.resetZoom();
        model.setZoom(getZoomLevel(model.getSampleRate(), entry.getBandwidth()), entry.getFrequency(), 0.5);
    }

    /**
     * Deepest zoom level where the display spans at least ZOOM_SPAN_FACTOR times the signal's width
     * @param sampleRate of the source in Hertz
     * @param bandwidth of the signal in Hertz
     */
    static int getZoomLevel(int sampleRate, double bandwidth)
    {
        double width = Math.max(MINIMUM_ZOOM_BANDWIDTH_HZ, bandwidth > 0 ? bandwidth : 0);
        int zoom = SpectralDisplayModel.MIN_ZOOM;

        while(zoom < SpectralDisplayModel.MAX_ZOOM &&
              sampleRate / (double)(1 << (zoom + 1)) >= width * ZOOM_SPAN_FACTOR)
        {
            zoom++;
        }

        return zoom;
    }

    private static SystemProperties properties()
    {
        return SystemProperties.getInstance();
    }

    /**
     * Survey layer of the display
     */
    public SurveyLayer getSurveyLayer()
    {
        return mSurveyLayer;
    }

    /**
     * Signal analysis layer
     */
    public SignalAnalysisLayer getSignalAnalysisLayer()
    {
        return mSignalAnalysisLayer;
    }

    /**
     * Shows the signal listened to, or hides the listening bar when not listening.  JavaFX thread.
     */
    private void updateListening()
    {
        mListeningBar.show(mSurveyManager.getSignalTools().getListeningEntry());
        getSpectralDisplay().requestRender();
    }

    /**
     * Stops listening, on the display's thread since stopping a channel can block.  Any thread.
     */
    private void stopListening()
    {
        runOnDisplayThread(mSurveyManager.getSignalTools()::stopListening);
    }

    /**
     * Menu items for the signal that act on the tuner shown: listening, and extracting its channel.  JavaFX thread.
     */
    private List<MenuItem> getSignalMenuItems(SurveyEntry entry)
    {
        List<MenuItem> items = new ArrayList<>();
        Tuner tuner = getTuner();
        SurveySignalTools tools = mSurveyManager.getSignalTools();

        if(tuner == null)
        {
            return items;
        }

        boolean inRange = isInRange(tuner, entry);

        int listeningId = tools.getListeningId(mSurveyManager.getModel());

        //Listening to another signal switches to it
        if(listeningId != entry.getId() && tools.canListen())
        {
            MenuItem listen = ChannelMenus.createItem("Listen", ChannelMenus.State.CANDIDATE,
                () -> runOnDisplayThread(() -> {
                    if(getTuner() == tuner)
                    {
                        String error = tools.listen(tuner, entry);

                        if(error != null)
                        {
                            showAlert(Alert.AlertType.WARNING, "Unable to listen to " + formatFrequency(entry) +
                                ": " + error);
                        }
                    }
                }));
            listen.setDisable(!inRange);
            items.add(listen);
        }

        //On every signal, so the signal listened to doesn't have to be found again
        if(listeningId >= 0)
        {
            items.add(ChannelMenus.createItem("Stop Listening", ChannelMenus.State.CANDIDATE, this::stopListening));
        }

        //Live analysis of the signal's channel, centered on the signal; the display's own menu item analyzes the
        //frequency clicked, e.g. a signal that the survey missed
        MenuItem analyze = ChannelMenus.createItem("Analyze Signal", ChannelMenus.State.CANDIDATE,
            () -> mSignalAnalysisLayer.analyze(entry.getFrequency()));
        analyze.setDisable(!inRange);
        items.add(analyze);

        RecordingTuner playback = mPlaybackTuner;
        Path recording = mPlaybackPath;
        SurveyModel model = mSurveyManager.getModel();
        Path folder = model != null ? model.getFolder() : null;

        if(folder == null)
        {
            return items;
        }

        if(playback != null && tuner == playback && recording != null)
        {
            //Extracts a window of the signal's channel from the recording and analyzes it again
            if(tools.getReevaluationPhase(entry.getId()) != null)
            {
                MenuItem reevaluating = ChannelMenus.createItem("Re-evaluating Signal\u2026",
                    ChannelMenus.State.CANDIDATE, () -> {});
                reevaluating.setDisable(true);
                items.add(reevaluating);
            }
            else
            {
                items.add(ChannelMenus.createItem("Re-evaluate Signal", ChannelMenus.State.CANDIDATE,
                    () -> reevaluate(entry)));
            }

            //A recording's signal is extracted from the whole recording
            if(tools.isExtractingRecording(entry.getId()))
            {
                MenuItem extracting = ChannelMenus.createItem("Extracting Baseband Channel\u2026",
                    ChannelMenus.State.CANDIDATE, () -> {});
                extracting.setDisable(true);
                items.add(extracting);
            }
            else
            {
                items.add(ChannelMenus.createItem("Extract Baseband Channel", ChannelMenus.State.CANDIDATE, () -> {
                    String error = tools.extractRecording(recording, entry, folder,
                        result -> showExtractionResult(entry, result));

                    if(error != null)
                    {
                        showAlert(Alert.AlertType.WARNING, "Unable to extract " + formatFrequency(entry) + ": " +
                            error);
                    }
                }));
            }
        }
        else if(tools.getExtractionId() == entry.getId())
        {
            long seconds = Math.max(0, (System.currentTimeMillis() - tools.getExtractionStart()) / 1000);
            items.add(ChannelMenus.createItem(String.format("Stop Baseband Extraction (%d:%02d)", seconds / 60,
                seconds % 60), ChannelMenus.State.CANDIDATE, () -> runOnDisplayThread(tools::stopExtraction)));
        }
        else
        {
            //A live signal is extracted until the extraction is stopped
            MenuItem extract = ChannelMenus.createItem("Extract Baseband Channel", ChannelMenus.State.CANDIDATE,
                () -> runOnDisplayThread(() -> {
                    if(getTuner() == tuner)
                    {
                        String error = tools.startExtraction(tuner, entry, folder,
                            result -> showExtractionResult(entry, result));

                        if(error != null)
                        {
                            showAlert(Alert.AlertType.WARNING, "Unable to extract " + formatFrequency(entry) +
                                ": " + error);
                        }
                    }
                }));
            extract.setDisable(!inRange || tools.getExtractionId() >= 0);
            items.add(extract);
        }

        return items;
    }

    /**
     * Why the signal can't be re-evaluated now, or null when it can.  Any thread.
     */
    String getReevaluationUnavailableReason(SurveyEntry entry)
    {
        if(entry == null)
        {
            return "Select a signal to re-evaluate";
        }

        if(mPlaybackTuner == null || mPlaybackPath == null || mSurveyManager.getModel() == null)
        {
            return "Re-evaluating extracts the signal from the survey's recording: it's available while the recording " +
                "plays in the survey spectral display";
        }

        if(mSurveyManager.getSignalTools().getReevaluationPhase(entry.getId()) != null)
        {
            return "This signal is being re-evaluated";
        }

        return null;
    }

    /**
     * Re-evaluates the signal from the recording shown: extracts REEVALUATION_WINDOW_MILLIS of its channel, from a
     * moment before the survey first saw it, analyzes it, and replaces the signal's identification with the result,
     * saving the survey's results.  JavaFX thread.
     */
    void reevaluate(SurveyEntry entry)
    {
        String reason = getReevaluationUnavailableReason(entry);
        Path recording = mPlaybackPath;
        SurveyModel model = mSurveyManager.getModel();

        if(reason != null || recording == null || model == null)
        {
            showAlert(Alert.AlertType.WARNING, "Unable to re-evaluate " + formatFrequency(entry) + ": " +
                (reason != null ? reason : "the recording isn't available"));
            return;
        }

        SurveyEntry before = new SurveyEntry(entry);
        String error = mSurveyManager.getSignalTools().reevaluateRecording(recording, entry, model.getFolder(),
            REEVALUATION_WINDOW_MILLIS, result -> {
                applyReevaluation(model, before, result);
                refreshSignalActions();
            });

        if(error != null)
        {
            showAlert(Alert.AlertType.WARNING, "Unable to re-evaluate " + formatFrequency(entry) + ": " + error);
        }

        refreshSignalActions();
        getSpectralDisplay().requestRender();
    }

    /**
     * Applies a re-evaluation to the signal and tells the user what it found.  The extracted baseband is added to the
     * signal's recordings, also when the analysis found no signal, so it can be listened to.  Any thread.
     * @param model that the signal belongs to
     * @param before the signal as it was when the re-evaluation started
     * @param result of the re-evaluation
     */
    private void applyReevaluation(SurveyModel model, SurveyEntry before, SurveySignalTools.ReevaluationResult result)
    {
        String frequency = formatFrequency(before);

        if(result.file() == null || result.snapshot() == null)
        {
            showAlert(Alert.AlertType.WARNING, "Unable to re-evaluate " + frequency + ": " +
                (result.error() != null ? result.error() : "the analysis didn't run"));
            return;
        }

        AnalysisSnapshot snapshot = result.snapshot();
        boolean found = snapshot.state() == AnalysisState.COMPLETE && SurveyFingerprint.hasSignal(snapshot);
        String relative = model.getFolder().relativize(result.file()).toString().replace('\\', '/');
        SurveyRecording recording = new SurveyRecording(SurveyRecording.Type.BASEBAND, relative, result.start(),
            result.durationMillis(), result.bytes());
        AtomicReference<SurveyEntry> after = new AtomicReference<>();
        boolean revised = model.reviseEntry(before.getId(), e -> {
            if(found)
            {
                SurveyFingerprint.reapply(e, snapshot, result.start() + result.durationMillis(),
                    model.getResults().getConfiguration().isTakingOpcodeInventory());
            }

            List<SurveyRecording> recordings = new ArrayList<>(e.getRecordings());
            recordings.add(recording);
            e.setRecordings(recordings);
            after.set(new SurveyEntry(e));
        });

        long seconds = Math.round(result.durationMillis() / 1000.0);
        String analyzed = String.format("Analyzed %d:%02d of %s's channel from the recording.", seconds / 60,
            seconds % 60, frequency);
        StringBuilder text = new StringBuilder();

        if(!revised)
        {
            text.append(analyzed).append("\n\nThe signal is no longer in the survey's results (it was merged into " +
                "another signal), so the result wasn't applied.");
        }
        else if(!found)
        {
            text.append(analyzed).append("\n\nThe analysis didn't find the signal, so its identification is " +
                "unchanged: ").append(describe(before)).append('.');
        }
        else
        {
            text.append(analyzed).append("\n\nWas: ").append(describe(before)).append("\nNow: ")
                .append(describe(after.get()));
        }

        if(result.error() != null)
        {
            text.append("\n\nThe extraction stopped early: ").append(result.error());
        }

        text.append("\n\nThe extracted baseband was added to the signal's recordings:\n").append(result.file());
        String body = text.toString();
        runOnFxThread(() -> {
            Alert alert = new Alert(found && revised ? Alert.AlertType.INFORMATION : Alert.AlertType.WARNING, body,
                ButtonType.OK);
            alert.setTitle("Signal Re-evaluated");
            alert.setHeaderText("Re-evaluated " + frequency);
            alert.initOwner(getScene() != null ? getScene().getWindow() : null);
            alert.getDialogPane().setMinWidth(560);
            alert.show();
        });
    }

    /**
     * Identification of a signal for the user: its protocol, status and confidence
     */
    static String describe(SurveyEntry entry)
    {
        String protocol = entry.getProtocol() != null && !entry.getProtocol().isBlank() ? entry.getProtocol() :
            "Not identified";
        StringBuilder sb = new StringBuilder(protocol).append(" (").append(entry.getStatus());

        if(entry.getConfidence() > 0)
        {
            sb.append(", ").append(Math.round(entry.getConfidence() * 100)).append("%");
        }

        sb.append(")");
        String details = entry.getDetailsText();

        if(details != null && !details.isBlank())
        {
            sb.append(" - ").append(details);
        }

        return sb.toString();
    }

    /**
     * Updates the survey view's re-evaluate actions after the playback or a re-evaluation changes.  Any thread.
     */
    private void refreshSignalActions()
    {
        if(mSurveyView != null && !mDisposed)
        {
            runOnFxThread(mSurveyView::refreshSignalActions);
        }
    }

    /**
     * Marker of the signal on the spectrum while its channel is extracted (REC) or it's re-evaluated (EVAL), or null.
     * Any thread.
     */
    SurveyLayer.SignalMarker getSignalMarker(SurveyEntry entry)
    {
        SurveySignalTools tools = mSurveyManager.getSignalTools();

        if(tools.getReevaluationPhase(entry.getId()) != null)
        {
            return new SurveyLayer.SignalMarker("EVAL", tools.getReevaluationStart(entry.getId()));
        }

        if(tools.getExtractionId() == entry.getId())
        {
            return new SurveyLayer.SignalMarker("REC", tools.getExtractionStart());
        }

        if(tools.isExtractingRecording(entry.getId()))
        {
            return new SurveyLayer.SignalMarker("REC", tools.getRecordingExtractionStart(entry.getId()));
        }

        return null;
    }

    /**
     * Line for the signal's hover card while its baseband channel is extracted or it's re-evaluated, with the time it
     * has run, or null when neither.  Any thread.
     */
    String getSignalActivity(SurveyEntry entry)
    {
        SurveySignalTools tools = mSurveyManager.getSignalTools();
        SurveySignalTools.ReevaluationPhase phase = tools.getReevaluationPhase(entry.getId());
        long start;
        String activity;

        if(phase != null)
        {
            start = tools.getReevaluationStart(entry.getId());
            activity = "\u25CF Re-evaluating: " + (phase == SurveySignalTools.ReevaluationPhase.EXTRACTING ?
                "extracting baseband channel" : "analyzing baseband channel");
        }
        else if(tools.getExtractionId() == entry.getId())
        {
            start = tools.getExtractionStart();
            activity = "\u25CF Extracting baseband channel";
        }
        else if(tools.isExtractingRecording(entry.getId()))
        {
            start = tools.getRecordingExtractionStart(entry.getId());
            activity = "\u25CF Extracting baseband channel from recording";
        }
        else
        {
            return null;
        }

        if(start <= 0)
        {
            return activity + "\u2026";
        }

        long seconds = Math.max(0, (System.currentTimeMillis() - start) / 1000);
        return String.format("%s\u2026 %d:%02d", activity, seconds / 60, seconds % 60);
    }

    /**
     * Indicates if the signal's channel is inside the tuner's usable bandwidth
     */
    private static boolean isInRange(Tuner tuner, SurveyEntry entry)
    {
        long center = tuner.getTunerController().getFrequency();
        long half = tuner.getTunerController().getUsableBandwidth() / 2;
        long channelHalf = LiveSignalAnalysis.CHANNEL_BANDWIDTH / 2;
        return entry.getFrequency() - channelHalf >= center - half && entry.getFrequency() + channelHalf <= center + half;
    }

    private static String formatFrequency(SurveyEntry entry)
    {
        return MHZ.format(entry.getFrequency() / 1E6) + " MHz";
    }

    /**
     * Runs the task on the display's thread, in order with the tuner changes.  Any thread.
     */
    private void runOnDisplayThread(Runnable task)
    {
        try
        {
            mExecutor.submit(() -> {
                try
                {
                    task.run();
                }
                catch(Exception e)
                {
                    LOGGER.error("Error in survey display signal action", e);
                }
            });
        }
        catch(RejectedExecutionException ree)
        {
            //Disposed
        }
    }

    /**
     * Tells the user where the extracted baseband recording was stored, or why it failed.  Any thread.
     */
    private void showExtractionResult(SurveyEntry entry, SurveyBasebandExtraction.Result result)
    {
        runOnFxThread(() -> {
            if(result.file() == null || result.durationMillis() <= 0)
            {
                String reason = result.error() != null ? result.error() : "no samples were received";
                showAlert(Alert.AlertType.WARNING, "The baseband extraction of " + formatFrequency(entry) +
                    " didn't produce a recording: " + reason);

                if(result.file() != null)
                {
                    ThreadPool.CACHED.execute(() -> {
                        try
                        {
                            Files.deleteIfExists(result.file());
                        }
                        catch(Exception e)
                        {
                            LOGGER.debug("Unable to remove the empty baseband extraction " + result.file(), e);
                        }
                    });
                }

                return;
            }

            long seconds = Math.round(result.durationMillis() / 1000.0);
            String text = String.format("Extracted %d:%02d of %s at 50 kHz to:\n\n%s", seconds / 60, seconds % 60,
                formatFrequency(entry), result.file());

            if(result.error() != null)
            {
                text += "\n\nThe extraction stopped early: " + result.error();
            }

            ButtonType openFolder = new ButtonType("Open Folder");
            Alert alert = new Alert(Alert.AlertType.INFORMATION, text, openFolder, ButtonType.OK);
            alert.setTitle("Baseband Channel Extracted");
            alert.setHeaderText("Baseband channel extracted");
            alert.initOwner(getScene() != null ? getScene().getWindow() : null);
            alert.getDialogPane().setMinWidth(560);
            alert.showAndWait().filter(openFolder::equals).ifPresent(button -> ThreadPool.CACHED.execute(() -> {
                try
                {
                    DesktopLauncher.open(result.file().getParent().toFile());
                }
                catch(Exception e)
                {
                    LOGGER.warn("Unable to open the folder " + result.file().getParent(), e);
                }
            }));
        });
    }

    /**
     * Shows an alert.  Any thread.
     */
    /**
     * Survey time now, on the tuner: the time for a live survey's tuner, or for a recording's replay, the recording's
     * start plus the replay's position in it, as a survey of the recording notes its signals.  0 when it isn't known.
     */
    private long getSurveyTime(Tuner tuner)
    {
        if(tuner == null)
        {
            return 0;
        }

        if(tuner == mPlaybackTuner)
        {
            Path recording = mPlaybackPath;
            long start = recording != null ? SurveyRecordings.getStartTime(recording) : 0;
            long position = tuner.getTunerController() instanceof RecordingTunerController controller ?
                controller.getPlaybackMillis() : -1;
            return start > 0 && position >= 0 ? start + position : 0;
        }

        return tuner == mSurveyManager.getLiveTuner() ? System.currentTimeMillis() : 0;
    }

    /**
     * Tooltip of the Add to Survey button for the analysis result, or null to hide the button: when there's no survey or
     * the analysis didn't find a signal.  JavaFX thread.
     */
    private String describeAddToSurvey(AnalysisSnapshot snapshot)
    {
        SurveyModel model = mSurveyManager.getModel();

        if(model == null || mSignalAnalysisLayer.getAnalysisTuner() != getTuner() ||
           !SurveyFingerprint.hasSignal(snapshot))
        {
            return null;
        }

        long frequency = SignalAnalysisLayer.getSignalFrequency(snapshot, mSignalAnalysisLayer.getFrequency());
        Integer id = model.findEntry(frequency);
        SurveyEntry existing = id != null ? model.getEntry(id) : null;
        String text = existing != null ?
            "Updates the survey's signal at " + formatFrequency(existing) + " with this analysis's identification" :
            "Adds this signal at " + MHZ.format(frequency / 1E6) + " MHz to the survey results";
        return model.isReadOnly() ? text + ", and saves the results" : text;
    }

    /**
     * Adds the signal that the analysis found to the survey, or updates the survey's signal at its frequency with the
     * analysis, and selects it in the survey table.  JavaFX thread.
     * @return true when it was added or updated
     */
    private boolean addToSurvey(AnalysisSnapshot snapshot)
    {
        SurveyModel model = mSurveyManager.getModel();

        if(model == null || !SurveyFingerprint.hasSignal(snapshot))
        {
            return false;
        }

        long frequency = SignalAnalysisLayer.getSignalFrequency(snapshot, mSignalAnalysisLayer.getFrequency());
        long time = mAnalysisStartTime > 0 ? mAnalysisStartTime : getSurveyTime(mSignalAnalysisLayer.getAnalysisTuner());

        if(time <= 0)
        {
            time = System.currentTimeMillis();
        }

        double bandwidth = snapshot.occupiedBandwidth() > 0 ? snapshot.occupiedBandwidth() :
            LiveSignalAnalysis.CHANNEL_BANDWIDTH / 2.0;
        long analyzed = time + snapshot.elapsedMillis();

        try
        {
            SurveyModel.Tracked tracked = model.addSignal(frequency, bandwidth, time, entry -> {
                SurveyFingerprint.reapply(entry, snapshot, analyzed,
                    model.getResults().getConfiguration().isTakingOpcodeInventory());
                entry.getDetails().putIfAbsent(ADDED_DETAIL, "From signal analysis");
            });

            if(mSurveyView != null)
            {
                //After the view has the new entry
                Platform.runLater(() -> mSurveyView.selectEntry(tracked.id()));
            }

            return true;
        }
        catch(Exception e)
        {
            LOGGER.error("Error adding an analyzed signal to the survey", e);
            showAlert(Alert.AlertType.ERROR, "Unable to add the signal to the survey: " + e.getMessage());
            return false;
        }
    }

    private void showAlert(Alert.AlertType type, String text)
    {
        runOnFxThread(() -> {
            Alert alert = new Alert(type, text, ButtonType.OK);
            alert.initOwner(getScene() != null ? getScene().getWindow() : null);
            alert.showAndWait();
        });
    }

    /**
     * Shows the survey that the survey manager shows: the tuner of a live survey, or a replay of the recording of a
     * recording survey.  Tuner changes can block, so
     * they run in order on the display's thread.  Any thread.
     */
    private void update()
    {
        if(mDisposed)
        {
            return;
        }

        try
        {
            mExecutor.submit(() -> {
                if(mDisposed)
                {
                    return;
                }

                SurveyModel model = mSurveyManager.getModel();
                Tuner tuner = mSurveyManager.getLiveTuner();
                Path recording = tuner == null ? mSurveyManager.getRecording() : null;
                mSurveyLayer.setModel(model);
                String message = null;

                if(tuner != null)
                {
                    showTuner(tuner);
                    closePlayback();
                }
                else if(recording != null)
                {
                    if(!recording.equals(mPlaybackPath))
                    {
                        showTuner(null);
                        closePlayback();
                        mPlaybackPath = recording;

                        if(Files.isRegularFile(recording))
                        {
                            openPlayback(recording);
                        }
                        else
                        {
                            mPlaybackMessage = MESSAGE_NO_RECORDING + recording;
                        }
                    }

                    if(mPlaybackTuner != null)
                    {
                        showTuner(mPlaybackTuner);
                    }
                    else
                    {
                        message = mPlaybackMessage;
                    }
                }
                else
                {
                    showTuner(null);
                    closePlayback();
                    message = model == null ? MESSAGE_NO_SURVEY : MESSAGE_NOT_LIVE;
                }

                if(message != null)
                {
                    showMessage(message);
                }

                //A signal can be re-evaluated while its recording plays
                refreshSignalActions();
            });
        }
        catch(RejectedExecutionException ree)
        {
            //Disposed
        }
    }

    /**
     * Shows the message when no tuner is shown.  Any thread.
     */
    private void showMessage(String message)
    {
        runOnFxThread(() -> {
            if(getTuner() == null)
            {
                getSpectralDisplay().messageProperty().set(message);
            }
        });
    }

    /**
     * Starts replaying the recording in real time, looping, for display.  It plays until the survey shown changes or
     * the display is disposed, also after the survey of the recording has ended.  Display thread.
     */
    private void openPlayback(Path recording)
    {
        RecordingTuner tuner = mSurveyManager.createPlaybackTuner(recording, error -> {
            //The recording can't be read: stop showing it
            if(!mDisposed)
            {
                try
                {
                    mExecutor.submit(() -> {
                        RecordingTuner failed = mPlaybackTuner;

                        if(recording.equals(mPlaybackPath) && failed != null)
                        {
                            showTuner(null);
                            mPlaybackTuner = null;
                            stopTuner(failed);
                            mPlaybackMessage = MESSAGE_PLAYBACK_ERROR + error;
                            showMessage(mPlaybackMessage);
                        }
                    });
                }
                catch(RejectedExecutionException ree)
                {
                    //Disposed
                }
            }
        });

        try
        {
            tuner.start();

            if(tuner.getTunerController().getSampleRate() <= 0)
            {
                stopTuner(tuner);
                mPlaybackMessage = MESSAGE_PLAYBACK_ERROR + recording;
                return;
            }

            mPlaybackTuner = tuner;
        }
        catch(Exception e)
        {
            LOGGER.error("Error starting the survey playback of recording [" + recording + "]", e);
            stopTuner(tuner);
            mPlaybackMessage = MESSAGE_PLAYBACK_ERROR + recording;
        }
    }

    /**
     * Stops the recording playback, if any.  Stop showing it first.  Display thread.
     */
    private void closePlayback()
    {
        RecordingTuner tuner = mPlaybackTuner;
        mPlaybackTuner = null;
        mPlaybackPath = null;
        mPlaybackMessage = null;

        if(tuner != null)
        {
            stopTuner(tuner);
        }
    }

    private static void stopTuner(Tuner tuner)
    {
        try
        {
            tuner.stop();
        }
        catch(Exception e)
        {
            LOGGER.error("Error stopping the survey recording playback", e);
        }
    }

    /**
     * Currently displayed tuner, or null
     */
    public Tuner getTuner()
    {
        synchronized(mTunerLock)
        {
            return mTuner;
        }
    }

    /**
     * Shows the tuner and stops showing the previous tuner.  Can block: not on the JavaFX application thread.
     */
    private void showTuner(Tuner tuner)
    {
        synchronized(mTunerLock)
        {
            if(tuner == mTuner)
            {
                return;
            }

            clearTuner();

            if(tuner == null)
            {
                return;
            }

            mTuner = tuner;
            tuner.getTunerController().addListener(this);
            long frequency = tuner.getTunerController().getFrequency();
            int sampleRate = (int)tuner.getTunerController().getSampleRate();
            double sampleSize = tuner.getSampleSize();

            runOnFxThread(() -> {
                if(getTuner() == tuner)
                {
                    SpectralDisplayModel model = getSpectralDisplay().getModel();
                    model.sampleSizeProperty().set(sampleSize);
                    model.centerFrequencyProperty().set(frequency);
                    model.sampleRateProperty().set(sampleRate);
                    getSpectralDisplay().messageProperty().set(null);
                }
            });

            updateProcessing();
        }
    }

    /**
     * Stops showing the current tuner.  Hold the tuner lock.
     */
    private void clearTuner()
    {
        Tuner tuner = mTuner;

        if(tuner != null)
        {
            //Listening and extracting end with the tuner shown
            mSurveyManager.getSignalTools().tunerMoving(tuner);
            stopProcessing();
            tuner.getTunerController().removeListener(this);
            mTuner = null;
        }

        getSpectralDisplay().clear();

        runOnFxThread(() -> {
            if(getTuner() == null)
            {
                SpectralDisplayModel model = getSpectralDisplay().getModel();
                model.sampleRateProperty().set(0);
                model.centerFrequencyProperty().set(0);
                model.resetZoom();
            }
        });
    }

    @Override
    protected void processingEnabledChanged()
    {
        try
        {
            mExecutor.submit(() -> {
                synchronized(mTunerLock)
                {
                    updateProcessing();
                }
            });
        }
        catch(RejectedExecutionException ree)
        {
            //Disposed
        }
    }

    /**
     * Starts or stops processing the tuner sample stream.  Hold the tuner lock.
     */
    private void updateProcessing()
    {
        if(mTuner != null && isProcessingEnabled() && !mDisposed)
        {
            startProcessing();
        }
        else
        {
            stopProcessing();
        }
    }

    private void startProcessing()
    {
        if(!mProcessing && mTuner != null)
        {
            mProcessing = true;
            startDft();

            try
            {
                mTuner.getTunerController().addBufferListener(getDftProcessor());
            }
            catch(Exception e)
            {
                LOGGER.error("Error registering survey spectral display for tuner sample buffers", e);
            }
        }
    }

    private void stopProcessing()
    {
        if(mProcessing)
        {
            mProcessing = false;

            if(mTuner != null)
            {
                mTuner.getTunerController().removeBufferListener(getDftProcessor());
            }

            stopDft();
        }
    }

    /**
     * Receives frequency and sample rate changes from the tuner, e.g. as the survey moves it to the next window
     */
    @Override
    public void process(SourceEvent event)
    {
        switch(event.getEvent())
        {
            case NOTIFICATION_FREQUENCY_CHANGE ->
            {
                long frequency = event.getValue().longValue();
                runOnFxThread(() -> getSpectralDisplay().getModel().centerFrequencyProperty().set(frequency));
            }
            case NOTIFICATION_SAMPLE_RATE_CHANGE ->
            {
                int sampleRate = event.getValue().intValue();
                runOnFxThread(() -> getSpectralDisplay().getModel().sampleRateProperty().set(sampleRate));
            }
            default ->
            {
            }
        }
    }

    /**
     * Stops showing the tuner and releases resources.  Call from a thread other than the JavaFX application thread,
     * since stopping the sample stream can block.
     */
    @Override
    public void dispose()
    {
        mDisposed = true;
        runOnFxThread(mExtractionTicker::stop);
        mSurveyManager.removeListener(mManagerListener);
        mSurveyManager.getSignalTools().removeTunerMovingListener(mTunerMovingListener);
        mSurveyManager.getSignalTools().removeListeningListener(mListeningListener);
        mSignalAnalysisLayer.close();
        mExecutor.shutdown();

        if(mSurveyView != null && mSelectionListener != null)
        {
            runOnFxThread(() -> mSurveyView.selectedEntryIdsProperty().removeListener(mSelectionListener));
        }

        if(mSurveyView != null && mReevaluator != null)
        {
            runOnFxThread(() -> mSurveyView.removeSignalReevaluator(mReevaluator));
        }

        //Let a tuner change in progress finish, so that it doesn't start a playback after it's closed here
        try
        {
            mExecutor.awaitTermination(5, TimeUnit.SECONDS);
        }
        catch(InterruptedException ie)
        {
            Thread.currentThread().interrupt();
        }

        synchronized(mTunerLock)
        {
            clearTuner();
        }

        closePlayback();
        mSurveyLayer.dispose();
        super.dispose();
    }
}
