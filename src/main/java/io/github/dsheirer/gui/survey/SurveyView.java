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

import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelProcessingManager;
import io.github.dsheirer.gui.playlist.radioreference.RadioReferencePlaylistActions;
import io.github.dsheirer.gui.table.ColumnConfigurationButton;
import io.github.dsheirer.gui.table.TableColumnMonitor;
import io.github.dsheirer.gui.table.TableRowCopy;
import io.github.dsheirer.module.survey.SurveyConfiguration;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyManager;
import io.github.dsheirer.module.survey.SurveyModel;
import io.github.dsheirer.module.survey.SurveyPlaylist;
import io.github.dsheirer.module.survey.SurveyRecording;
import io.github.dsheirer.module.survey.SurveyResults;
import io.github.dsheirer.module.survey.SurveySummary;
import io.github.dsheirer.service.radioreference.RadioReference;
import io.github.dsheirer.source.wave.IQRecording;
import io.github.dsheirer.util.DesktopLauncher;
import io.github.dsheirer.util.ThreadPool;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Spinner;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TreeItem;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import jiconfont.icons.font_awesome.FontAwesome;
import jiconfont.javafx.IconNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Survey tab: the survey configuration and controls, above the table of the signals that the survey found.  The table
 * shows the survey's results file: the running survey's results as they change, or an earlier survey's results when
 * it is opened for review.
 */
public class SurveyView extends VBox
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyView.class);
    private static final String TABLE_KEY = "survey.results";
    static final DecimalFormat MHZ = new DecimalFormat("0.00000");
    private static final DecimalFormat RANGE_MHZ = new DecimalFormat("0.######");
    static final DecimalFormat KHZ = new DecimalFormat("0.0");
    static final DecimalFormat DB = new DecimalFormat("0.0");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        .withZone(ZoneId.systemDefault());

    private static final DateTimeFormatter SCHEDULE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final SurveyManager mSurveyManager;
    private final SurveyReferenceSupport mReference;
    private final RadioReferencePlaylistActions mPlaylistActions;
    private final TextField mScheduleStartField = new TextField();
    private final TextField mScheduleEndField = new TextField();
    private final Button mPlaylistButton = new Button("Add to Playlist");
    private final Button mCreatePlaylistButton = new Button("Create Playlist");
    private final ObservableList<SurveyEntry> mEntries = FXCollections.observableArrayList();
    private final Map<Integer,Integer> mRowIndexes = new HashMap<>();
    //The table stays sorted as signals are found and change
    private final SortedList<SurveyEntry> mSortedEntries = new SortedList<>(mEntries);
    private final TableView<SurveyEntry> mTableView = new TableView<>(mSortedEntries);
    private final TableColumnMonitor<SurveyEntry> mTableColumnMonitor;
    private final SurveySummaryView mSummaryView;
    private final SurveyDetailsPanel mDetailsPanel;
    //The table, with the selected signal's details beside it
    private final SplitPane mTablePane;
    private final SurveyDetailsPanel mSummaryDetailsPanel;
    //The summary, with the selected channel's details beside it
    private final SplitPane mSummaryPane;
    private SignalReevaluator mReevaluator;
    //Signal listened to in the survey spectral display, marked in the table, or -1
    private int mListeningId = -1;
    private final Runnable mListeningListener = () -> Platform.runLater(this::updateListening);
    private final ToggleButton mTableToggle = new ToggleButton("Table");
    private final ToggleButton mSummaryToggle = new ToggleButton("Summary");
    private ColumnConfigurationButton mColumnButton;
    private final ComboBox<SurveyConfiguration.Source> mSourceComboBox = new ComboBox<>();
    private final ComboBox<String> mTunerComboBox = new ComboBox<>();
    private final TextField mRecordingPathField = new TextField();
    private final Button mBrowseButton = new Button("Browse...");
    private final CheckBox mSubfoldersCheckBox = new CheckBox("Include Subfolders");
    private final CheckBox mSkipSurveyedCheckBox = new CheckBox("Skip Surveyed Recordings");
    private final CheckBox mOpcodeInventoryCheckBox = new CheckBox("Opcode Inventory");
    private final Spinner<Integer> mMaxWindowSpinner = new Spinner<>(0, 1440,
        SurveyConfiguration.DEFAULT_MAX_WINDOW_MINUTES);
    private final Label mTunerLabel = new Label("Tuner");
    private final Button mStopChannelsButton = new Button("Stop All Channels");
    private final ChannelProcessingManager mChannelProcessingManager;
    private final HBox mRecordingBox = new HBox(6);
    private final TextField mNameField = new TextField();
    private final TextField mRangesField = new TextField();
    private final Spinner<Integer> mDwellSpinner = new Spinner<>(5, 600, SurveyConfiguration.DEFAULT_DWELL_SECONDS);
    private final Spinner<Double> mThresholdSpinner = new Spinner<>(3.0, 30.0, 6.0, 0.5);
    private final Spinner<Integer> mAnalysisSpinner = new Spinner<>(3, 60,
        SurveyConfiguration.DEFAULT_ANALYSIS_SECONDS);
    private final Spinner<Integer> mConcurrentSpinner = new Spinner<>(1,
        SurveyConfiguration.MAXIMUM_CONCURRENT_ANALYSES,
        SurveyConfiguration.DEFAULT_MAX_CONCURRENT_ANALYSES);
    private final Spinner<Integer> mCapturesSpinner = new Spinner<>(1,
        SurveyConfiguration.MAXIMUM_CONCURRENT_CAPTURES, SurveyConfiguration.DEFAULT_MAX_CONCURRENT_CAPTURES);
    private final ComboBox<SurveyConfiguration.RunMode> mRunModeComboBox = new ComboBox<>();
    private final Spinner<Integer> mDurationSpinner = new Spinner<>(1, 10080, 60);
    //Run mode controls, shown only for the run mode that uses them
    private HBox mDurationBox;
    private HBox mScheduleBox;
    private final CheckBox mKeepIdentifiedCheckBox = new CheckBox("Identified Signals");
    private final CheckBox mKeepUnknownCheckBox = new CheckBox("Unknown Signals");
    private final Spinner<Integer> mBasebandSecondsSpinner = new Spinner<>(5, 600,
        SurveyConfiguration.DEFAULT_BASEBAND_SECONDS);
    private final Spinner<Integer> mMaxDiskSpinner = new Spinner<>(10, 1_000_000,
        SurveyConfiguration.DEFAULT_MAX_DISK_MB, 256);
    private final CheckBox mVoiceCheckBox = new CheckBox("Voice Recordings");
    private final CheckBox mAutoGainCheckBox = new CheckBox("Auto Gain");
    private final CheckBox mMultiPassCheckBox = new CheckBox("Quick First Pass");
    private final Spinner<Integer> mVoiceChannelsSpinner = new Spinner<>(1, 32,
        SurveyConfiguration.DEFAULT_MAX_VOICE_CHANNELS);
    private long mDiskUsageBytes;
    private int mDiskLimitMB;
    //Starts a survey, and while one runs, stops it
    private final Button mStartStopButton = new Button("Start Survey");
    private final IconNode mStartIcon = new IconNode(FontAwesome.PLAY);
    private final IconNode mStopIcon = new IconNode(FontAwesome.STOP);
    private final Button mOpenButton = new Button("Open Survey...");
    private final Button mFolderButton = new Button("Open Folder");
    private final Label mStateLabel = new Label("No survey");
    //Refreshes the time left of a timed or scheduled survey
    private final Timeline mCountdown = new Timeline(new KeyFrame(Duration.seconds(1), event -> updateStateLabel()));
    private SurveyResults mHeader;
    private final Label mSummaryLabel = new Label();
    private final TitledPane mConfigurationPane;
    private final SurveyModel.Listener mModelListener = new SurveyModel.Listener()
    {
        @Override
        public void entryChanged(SurveyEntry entry)
        {
            Platform.runLater(() -> updateEntry(entry));
        }

        @Override
        public void entryRemoved(int id)
        {
            Platform.runLater(() -> removeEntry(id));
        }

        @Override
        public void surveyChanged(SurveyResults header)
        {
            Platform.runLater(() -> updateHeader(header));
        }
    };
    private final SurveyManager.Listener mManagerListener = new SurveyManager.Listener()
    {
        @Override
        public void modelChanged(SurveyModel model)
        {
            Platform.runLater(() -> showModel(model));
        }

        @Override
        public void runningChanged(boolean running)
        {
            Platform.runLater(SurveyView.this::updateControls);
        }
    };
    private SurveyModel mModel;
    private SurveyResults.State mState;
    private final ReadOnlyObjectWrapper<Set<Integer>> mSelectedEntryIds = new ReadOnlyObjectWrapper<>(Set.of());
    private final SurveyLayer.Actions mLayerActions = new SurveyLayer.Actions()
    {
        @Override
        public void selectEntry(int id)
        {
            SurveyView.this.selectEntry(id);
        }

        @Override
        public boolean canAddToPlaylist()
        {
            return mPlaylistActions != null && mModel != null;
        }

        @Override
        public void addToPlaylist(SurveyEntry entry)
        {
            SurveyView.this.addToPlaylist(new ArrayList<>(List.of(entry)));
        }
    };

    /**
     * Constructs an instance
     * @param surveyManager that runs the surveys
     * @param playlistActions for adding the survey's channels to the playlist, or null
     */
    public SurveyView(SurveyManager surveyManager, RadioReferencePlaylistActions playlistActions)
    {
        this(surveyManager, playlistActions, null, null);
    }

    /**
     * Constructs an instance
     * @param surveyManager that runs the surveys
     * @param playlistActions for adding the survey's channels to the playlist, or null
     * @param channelProcessingManager of the playlist channels, for freeing tuners for a live survey, or null
     * @param radioReference for comparing the signals with the radio reference listings near the user, or null
     */
    public SurveyView(SurveyManager surveyManager, RadioReferencePlaylistActions playlistActions,
                      ChannelProcessingManager channelProcessingManager, RadioReference radioReference)
    {
        mSurveyManager = surveyManager;
        mReference = new SurveyReferenceSupport(radioReference, this::refreshReference);
        mPlaylistActions = playlistActions;
        mChannelProcessingManager = channelProcessingManager;

        setSpacing(6);
        setPadding(new Insets(6));
        getStyleClass().add("survey-view");

        //Bound first: the table drops a sort order that it can't apply
        mSortedEntries.comparatorProperty().bind(mTableView.comparatorProperty());
        createColumns();
        mTableColumnMonitor = new TableColumnMonitor<>(mTableView, TABLE_KEY);
        mTableView.setPlaceholder(new Label("Start a survey, or open an earlier survey, to see the signals found"));
        mTableView.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        mTableView.setRowFactory(table -> createRow());
        //The survey spectral display draws the selected signals brighter
        mTableView.getSelectionModel().getSelectedItems().addListener(
            (javafx.collections.ListChangeListener<SurveyEntry>) change -> updateSelectedEntryIds());
        mDetailsPanel = new SurveyDetailsPanel(mReference, "Select a signal in the table to see its details");
        mTableView.getSelectionModel().selectedItemProperty().addListener((observable, oldEntry, entry) -> {
            //Replacing an updated entry's row can briefly clear the selection: keep showing the signal until the
            //selection really is empty
            if(entry != null || mTableView.getSelectionModel().isEmpty())
            {
                mDetailsPanel.show(entry);
            }
        });
        mTableView.setOnKeyPressed(event -> {
            if(TableRowCopy.isCopy(event))
            {
                TableRowCopy.copySelected(mTableView);
                event.consume();
            }
        });
        mSummaryView = new SurveySummaryView(SurveyView::getDescription, entry -> createContextMenu(entry, false),
            playlistActions != null ? this::addToPlaylist : null, mReference);
        mSummaryView.setVisible(false);
        mSummaryDetailsPanel = new SurveyDetailsPanel(mReference,
            "Select a channel in the summary to see its details");
        //The summary's channel rows select their signals for the details and the survey spectral display
        mSummaryView.getSelectionModel().getSelectedItems().addListener(
            (javafx.collections.ListChangeListener<TreeItem<SurveySummary.Node>>) change -> {
                if(!mSummaryView.isRebuilding())
                {
                    updateSummarySelection();
                }
            });
        mSummaryView.setOnRebuilt(this::updateSummarySelection);
        //Both views see every change of the entries
        mEntries.addListener((javafx.collections.ListChangeListener<SurveyEntry>) change ->
            mSummaryView.setEntries(mEntries));
        //The tables shrink and scroll their columns sideways, and the details panels keep the width the user gives
        //them with the divider
        mTableView.setMinWidth(150);
        mTablePane = createDetailsSplit(mTableView, mDetailsPanel);
        mSummaryView.setMinWidth(150);
        mSummaryPane = createDetailsSplit(mSummaryView, mSummaryDetailsPanel);
        mSummaryPane.setVisible(false);
        StackPane views = new StackPane(mTablePane, mSummaryPane);
        VBox.setVgrow(views, Priority.ALWAYS);

        mConfigurationPane = new TitledPane("Survey Configuration", createConfiguration());
        mConfigurationPane.setCollapsible(true);

        getChildren().addAll(mConfigurationPane, createControlBar(), createTableBar(), views);

        load(mSurveyManager.getLastConfiguration());
        mSurveyManager.addListener(mManagerListener);
        mSurveyManager.getSignalTools().addListeningListener(mListeningListener);

        if(mSurveyManager.getModel() != null)
        {
            showModel(mSurveyManager.getModel());
        }

        updateControls();
    }

    /**
     * Re-evaluates a signal: extracts its channel from the survey's recording and analyzes it again
     */
    public interface SignalReevaluator
    {
        /**
         * Why the signal can't be re-evaluated now, or null when it can
         */
        String getUnavailableReason(SurveyEntry entry);

        /**
         * Indicates if the signal is being re-evaluated
         */
        boolean isReevaluating(SurveyEntry entry);

        /**
         * Starts re-evaluating the signal.  JavaFX thread.
         */
        void reevaluate(SurveyEntry entry);
    }

    /**
     * Sets the re-evaluator of the details panels' Re-evaluate buttons.  JavaFX thread.
     * @param reevaluator, or null to hide the buttons
     */
    public void setSignalReevaluator(SignalReevaluator reevaluator)
    {
        mReevaluator = reevaluator;
        mDetailsPanel.setReevaluator(reevaluator);
        mSummaryDetailsPanel.setReevaluator(reevaluator);
    }

    /**
     * Removes the re-evaluator, when it's the one set.  JavaFX thread.
     */
    public void removeSignalReevaluator(SignalReevaluator reevaluator)
    {
        if(mReevaluator == reevaluator)
        {
            setSignalReevaluator(null);
        }
    }

    /**
     * Updates the details panels' actions, e.g. after a re-evaluation starts or ends.  JavaFX thread.
     */
    public void refreshSignalActions()
    {
        mDetailsPanel.refreshActions();
        mSummaryDetailsPanel.refreshActions();
    }

    /**
     * Split pane with the view on the left and the details panel on the right.  The divider adjusts the panel's
     * width, and the panel keeps its width when the window resizes: the view takes the change.
     */
    private static SplitPane createDetailsSplit(Region view, SurveyDetailsPanel panel)
    {
        SplitPane split = new SplitPane(view, panel);
        SplitPane.setResizableWithParent(panel, false);

        //The divider is a fraction of the width: place it for the panel's preferred width at the first layout
        split.widthProperty().addListener(new ChangeListener<>()
        {
            @Override
            public void changed(ObservableValue<? extends Number> observable, Number oldWidth, Number width)
            {
                if(width.doubleValue() > 0)
                {
                    split.widthProperty().removeListener(this);
                    split.setDividerPositions(Math.max(0.1, 1.0 - panel.getPrefWidth() / width.doubleValue()));
                }
            }
        });

        return split;
    }

    /**
     * Ids of the signals selected in the view that is showing: the table, or the summary's channel rows (a selected
     * group row doesn't select its channels).  Updated on the JavaFX application thread.
     */
    public ReadOnlyObjectProperty<Set<Integer>> selectedEntryIdsProperty()
    {
        return mSelectedEntryIds.getReadOnlyProperty();
    }

    /**
     * Actions of the survey spectral display's signals: select a signal in the table, or add it to the playlist
     */
    public SurveyLayer.Actions getLayerActions()
    {
        return mLayerActions;
    }

    private void updateSelectedEntryIds()
    {
        Set<Integer> ids = new HashSet<>();
        boolean summary = mSummaryView != null && mSummaryView.isVisible();

        for(SurveyEntry entry: summary ? mSummaryView.getSelectedChannels() :
            mTableView.getSelectionModel().getSelectedItems())
        {
            if(entry != null)
            {
                ids.add(entry.getId());
            }
        }

        if(!ids.equals(mSelectedEntryIds.get()))
        {
            mSelectedEntryIds.set(Set.copyOf(ids));
        }
    }

    /**
     * Shows the table, selects the signal's row and scrolls to it.  JavaFX thread.
     * @param id of the signal
     */
    public void selectEntry(int id)
    {
        mTableToggle.setSelected(true);

        for(int index = 0; index < mSortedEntries.size(); index++)
        {
            if(mSortedEntries.get(index).getId() == id)
            {
                mTableView.getSelectionModel().clearAndSelect(index);
                mTableView.scrollTo(Math.max(0, index - 2));
                mTableView.requestFocus();
                return;
            }
        }
    }

    /**
     * Stops listening to the survey manager and model
     */
    public void dispose()
    {
        mSurveyManager.removeListener(mManagerListener);
        mSurveyManager.getSignalTools().removeListeningListener(mListeningListener);
        mReference.dispose();

        if(mModel != null)
        {
            mModel.removeListener(mModelListener);
        }
    }

    private GridPane createConfiguration()
    {
        GridPane grid = new GridPane();
        grid.setHgap(6);
        grid.setVgap(6);
        grid.setPadding(new Insets(6));

        mTunerComboBox.setPromptText("Choose an idle tuner");
        mTunerComboBox.setOnShowing(event -> refreshTuners());
        mTunerComboBox.setTooltip(new Tooltip("The survey reserves this tuner while it runs.  Tuners with " +
            "playlist channels aren't listed."));
        mSourceComboBox.getItems().addAll(SurveyConfiguration.Source.LIVE, SurveyConfiguration.Source.RECORDING,
            SurveyConfiguration.Source.FOLDER);
        mSourceComboBox.setTooltip(new Tooltip("Survey a live tuner, a tuner baseband recording, or each tuner " +
            "baseband recording in a folder.  A recording survey covers the whole recording, plays it once in real " +
            "time, and keeps its results in a folder next to the recording."));
        mSourceComboBox.valueProperty().addListener((observable, oldValue, newValue) -> updateControls());
        mRecordingPathField.setPromptText("Choose a recording");
        mBrowseButton.setOnAction(event -> browse());
        mSubfoldersCheckBox.setTooltip(new Tooltip("Also survey the recordings in the folder's subfolders"));
        mSkipSurveyedCheckBox.setTooltip(new Tooltip("Skip the recordings that already have a completed survey next " +
            "to them"));
        mOpcodeInventoryCheckBox.setTooltip(new Tooltip("Counts the vendor-specific (non-standard) opcodes, and the " +
            "standard opcodes that the decoder doesn't recognize, in each signal's valid messages.  The counts are " +
            "shown at the bottom of the signal details and saved with the survey results."));
        mRecordingBox.getChildren().addAll(mRecordingPathField, mBrowseButton, mSubfoldersCheckBox,
            mSkipSurveyedCheckBox);
        mRecordingBox.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(mRecordingPathField, Priority.ALWAYS);
        mNameField.setPromptText("Optional, used in the survey folder name");
        mRangesField.setPromptText("e.g. 851-869, 450-470");
        mRangesField.setTooltip(new Tooltip("Frequency ranges in MHz, as minimum-maximum, separated by commas.  A " +
            "range wider than the tuner is covered by parking the tuner on one window of it at a time."));
        mMultiPassCheckBox.setSelected(true);
        mMultiPassCheckBox.setTooltip(new Tooltip("For frequency ranges wider than the tuner: first visits every " +
            "window for 5 seconds, then returns to the windows with the most signals left to identify, and to quiet " +
            "windows now and then.  Otherwise the tuner stays on each window until every signal there is accounted " +
            "for, or the maximum window time is up."));
        mDwellSpinner.setTooltip(new Tooltip("Length of each activity measurement.  With a quick first pass, also the " +
            "most time a later visit to a window takes, or twice as long when the visit waits for signals that are " +
            "off the air.  Otherwise the least time the tuner stays on a window: until every signal in the window is " +
            "accounted for and no new signal has appeared for a dwell."));
        mMaxWindowSpinner.setTooltip(new Tooltip("Most time the tuner stays on one window of several when a signal " +
            "there isn't accounted for, e.g. one that keyed up once.  0 stays until every signal is accounted for.  " +
            "A survey of one window never retunes."));
        mThresholdSpinner.setTooltip(new Tooltip("Level above the local noise floor that counts as activity"));
        mAnalysisSpinner.setTooltip(new Tooltip("Time each new signal is analyzed to identify it"));
        mConcurrentSpinner.setTooltip(new Tooltip("Signals analyzed at the same time.  Each analysis runs every " +
            "decoder, so more analyses need more processing."));
        mCapturesSpinner.setTooltip(new Tooltip("Signals captured at the same time by a live survey.  Each capture " +
            "takes a tuner channel and writes its baseband to disk for analysis.  A recording survey captures every " +
            "signal: its replay waits for them."));

        mKeepIdentifiedCheckBox.setTooltip(new Tooltip("The survey captures each signal's channel baseband to disk " +
            "while it's on the air and analyzes the captures.  Keeps the captured baseband of the signals that a " +
            "decoder identified, e.g. to decode them again later.  Otherwise it's deleted."));
        mKeepUnknownCheckBox.setTooltip(new Tooltip("Keeps the captured channel baseband of the signals that no " +
            "decoder recognized, for a later look in the recording viewer or signal analysis.  Otherwise it's " +
            "deleted."));
        mKeepIdentifiedCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> updateControls());
        mKeepUnknownCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> updateControls());
        mBasebandSecondsSpinner.setTooltip(new Tooltip("Most seconds of signal kept for each signal.  The survey " +
            "goes on capturing a kept signal until it has this much."));
        mVoiceCheckBox.setTooltip(new Tooltip("Decodes the identified voice and traffic channels while the tuner is " +
            "on their window, and records their calls to the survey folder only, not to the Calls tab or the call " +
            "database.  Control channels don't follow traffic channels during a survey: the survey finds the traffic " +
            "channels itself as they key up."));
        mVoiceCheckBox.selectedProperty().addListener((observable, oldValue, newValue) -> updateControls());
        mVoiceChannelsSpinner.setTooltip(new Tooltip("Most signals decoded at the same time"));
        mMaxDiskSpinner.setTooltip(new Tooltip("Most disk space the survey folder may use.  The survey stops making " +
            "recordings at the limit, and keeps surveying."));

        for(Spinner<?> spinner: List.of(mDwellSpinner, mThresholdSpinner, mAnalysisSpinner, mConcurrentSpinner,
            mCapturesSpinner,
            mDurationSpinner, mBasebandSecondsSpinner, mMaxDiskSpinner, mVoiceChannelsSpinner,
            mMaxWindowSpinner))
        {
            spinner.setEditable(true);
            spinner.setPrefWidth(90);
        }

        mRunModeComboBox.getItems().addAll(SurveyConfiguration.RunMode.CONTINUOUS,
            SurveyConfiguration.RunMode.DURATION, SurveyConfiguration.RunMode.SCHEDULED);
        mScheduleStartField.setPromptText("yyyy-MM-dd HH:mm");
        mScheduleEndField.setPromptText("yyyy-MM-dd HH:mm");
        mScheduleStartField.setPrefColumnCount(11);
        mScheduleEndField.setPrefColumnCount(11);
        mScheduleStartField.setTooltip(new Tooltip("Local start time of a scheduled survey.  The survey waits for " +
            "the tuner if it is in use at the start time."));
        mScheduleEndField.setTooltip(new Tooltip("Local end time of a scheduled survey"));
        mRunModeComboBox.valueProperty().addListener((observable, oldValue, newValue) -> updateControls());

        mStopChannelsButton.setTooltip(new Tooltip("Stops every running playlist channel, so their tuners are free " +
            "for a survey.  The channels stay in the playlist: start them again from the playlist editor."));
        mStopChannelsButton.setOnAction(event -> stopAllChannels());
        mAutoGainCheckBox.setSelected(true);
        mAutoGainCheckBox.setTooltip(new Tooltip("Before the survey starts, sets the tuner's manual gain for each " +
            "window of the frequency ranges: measures the strongest narrowband (12.5 kHz) signal in the window over " +
            "the tuner's gain steps and uses the lowest gain that gives it its best signal to noise ratio without " +
            "overload.  The survey uses the lowest gain chosen for any window and restores the tuner's gain " +
            "settings when it ends.  Takes up to about a minute per window."));
        HBox source = new HBox(6, mSourceComboBox, mTunerLabel, mTunerComboBox, mAutoGainCheckBox,
            mStopChannelsButton, mRecordingBox);
        source.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(mRecordingBox, Priority.ALWAYS);
        grid.addRow(0, new Label("Source"), source, new Label("Name"), mNameField);
        GridPane.setHgrow(source, Priority.ALWAYS);
        grid.add(new Label("Frequency Ranges (MHz)"), 0, 1);
        //A reasonable width for several ranges, so that the opcode inventory option stays beside it
        mRangesField.setPrefColumnCount(30);
        mRangesField.setMaxWidth(Region.USE_PREF_SIZE);
        HBox ranges = new HBox(12, mRangesField, mMultiPassCheckBox, mOpcodeInventoryCheckBox);
        ranges.setAlignment(Pos.CENTER_LEFT);
        grid.add(ranges, 1, 1, 3, 1);
        HBox timing = new HBox(6, new Label("Dwell (s)"), mDwellSpinner, new Label("Max Window (min)"),
            mMaxWindowSpinner, new Label("Threshold (dB)"), mThresholdSpinner, new Label("Analysis (s)"),
            mAnalysisSpinner, new Label("Concurrent Analyses"), mConcurrentSpinner, new Label("Concurrent Captures"),
            mCapturesSpinner);
        timing.setAlignment(Pos.CENTER_LEFT);
        grid.add(timing, 0, 2, 4, 1);
        mDurationBox = new HBox(6, new Label("Duration (minutes)"), mDurationSpinner);
        mDurationBox.setAlignment(Pos.CENTER_LEFT);
        mScheduleBox = new HBox(6, new Label("Start"), mScheduleStartField, new Label("End"), mScheduleEndField);
        mScheduleBox.setAlignment(Pos.CENTER_LEFT);
        HBox run = new HBox(6, new Label("Run"), mRunModeComboBox, mDurationBox, mScheduleBox);
        run.setAlignment(Pos.CENTER_LEFT);
        grid.add(run, 0, 3, 4, 1);
        HBox recording = new HBox(6, new Label("Keep Channel Basebands"), mKeepIdentifiedCheckBox,
            mKeepUnknownCheckBox, new Label("Up to (s) per Signal"), mBasebandSecondsSpinner,
            new Label("Disk Limit (MB)"), mMaxDiskSpinner);
        HBox voice = new HBox(6, mVoiceCheckBox, new Label("Voice Channels"), mVoiceChannelsSpinner);
        voice.setAlignment(Pos.CENTER_LEFT);
        grid.add(voice, 0, 5, 4, 1);
        recording.setAlignment(Pos.CENTER_LEFT);
        grid.add(recording, 0, 4, 4, 1);
        mNameField.setPrefColumnCount(14);
        mTunerComboBox.setPrefWidth(260);
        return grid;
    }

    private HBox createControlBar()
    {
        mStartIcon.setFill(Color.GREEN);
        mStopIcon.setFill(Color.RED);
        mStartStopButton.setGraphic(mStartIcon);
        mStartStopButton.setOnAction(event -> {
            if(mSurveyManager.isRunning())
            {
                mSurveyManager.stop();
            }
            else
            {
                start();
            }
        });
        mOpenButton.setOnAction(event -> openSurvey());
        mFolderButton.setOnAction(event -> openFolder());
        mCountdown.setCycleCount(Animation.INDEFINITE);
        mStateLabel.setMinWidth(0);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox bar = new HBox(6, mStartStopButton, mOpenButton, mFolderButton, mStateLabel, spacer);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private HBox createTableBar()
    {
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        mPlaylistButton.setTooltip(new Tooltip("Adds channels for the selected signals, or for every identified " +
            "signal when none is selected, to the playlist.  The channels aren't started."));
        mPlaylistButton.setOnAction(event -> addToPlaylist());
        mPlaylistButton.setDisable(mPlaylistActions == null);
        mCreatePlaylistButton.setTooltip(new Tooltip("Adds a channel for each signal of the finished survey to the " +
            "playlist: the control channels of trunked systems (not their traffic channels), standalone repeaters " +
            "and other conventional channels with their protocol's decoder, and signals of unknown protocol with " +
            "an NBFM decoder.  The channels aren't started.  Available once the survey has finished, or for a " +
            "saved survey that you opened."));
        mCreatePlaylistButton.setOnAction(event -> createPlaylist());
        mCreatePlaylistButton.setDisable(true);
        ToggleGroup views = new ToggleGroup();
        mTableToggle.setToggleGroup(views);
        mSummaryToggle.setToggleGroup(views);
        mTableToggle.setTooltip(new Tooltip("Every signal found, one row each"));
        mSummaryToggle.setTooltip(new Tooltip("Signals organized by protocol, trunked or conventional, and trunked " +
            "systems by WACN, system and site"));
        mTableToggle.setSelected(true);
        views.selectedToggleProperty().addListener((observable, oldToggle, toggle) -> {
            if(toggle == null)
            {
                //One view is always shown
                oldToggle.setSelected(true);
            }
            else
            {
                showSummary(toggle == mSummaryToggle);
            }
        });
        HBox viewToggles = new HBox(mTableToggle, mSummaryToggle);
        mColumnButton = new ColumnConfigurationButton(mTableColumnMonitor, "Survey Columns");
        HBox bar = new HBox(6, viewToggles, mSummaryLabel, spacer, mCreatePlaylistButton, mPlaylistButton,
            mColumnButton);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    /**
     * Shows the summary of the systems, or the table of signals
     */
    private void showSummary(boolean summary)
    {
        //The summary view rebuilds only while it's visible, so it's shown and hidden along with its pane
        mSummaryView.setVisible(summary);
        mSummaryPane.setVisible(summary);
        mTablePane.setVisible(!summary);
        mColumnButton.setVisible(!summary);
        mColumnButton.setManaged(!summary);
        //The survey spectral display follows the selection of the view that is showing
        updateSelectedEntryIds();
    }

    private void createColumns()
    {
        TableColumn<SurveyEntry,Long> frequency = column("frequency", "Frequency (MHz)", 125,
            SurveyEntry::getFrequency, value -> MHZ.format(value / 1E6));
        frequency.setCellFactory(column -> new TableCell<>()
        {
            private final IconNode mListeningIcon = createListeningIcon();

            @Override
            protected void updateItem(Long item, boolean empty)
            {
                super.updateItem(item, empty);
                SurveyEntry entry = empty || getTableRow() == null ? null : getTableRow().getItem();
                setText(empty || item == null ? null : MHZ.format(item / 1E6));
                setGraphic(entry != null && entry.getId() == mListeningId ? mListeningIcon : null);
            }
        });
        mTableView.getColumns().add(frequency);
        mTableView.getColumns().add(column("protocol", "Protocol", 140, SurveyEntry::getProtocol, value -> value));
        mTableView.getColumns().add(column("vendors", "Vendors", 120, SurveyEntry::getVendors, value -> value));
        mTableView.getColumns().add(column("channel.type", "Channel Type", 95, SurveyEntry::getChannelType,
            value -> value));
        TableColumn<SurveyEntry,String> details = column("details", "Details", 380, SurveyEntry::getDetailsText,
            value -> value);
        details.setCellFactory(column -> new TableCell<>()
        {
            @Override
            protected void updateItem(String item, boolean empty)
            {
                super.updateItem(item, empty);
                SurveyEntry entry = empty || getTableRow() == null ? null : getTableRow().getItem();
                setText(empty ? null : item);
                setTooltip(entry != null ? new Tooltip(getDescription(entry)) : null);
            }
        });
        mTableView.getColumns().add(details);
        mTableView.getColumns().add(createReferenceColumn());
        mTableView.getColumns().add(column("status", "Status", 85, SurveyEntry::getStatus, Object::toString));
        //Hidden by default: the details panel shows these for the selected signal
        mTableView.getColumns().add(hidden(column("duty", "Activity", 65, SurveyEntry::getDutyCycle,
            value -> Math.round(value * 100) + "%")));
        mTableView.getColumns().add(hidden(column("snr", "Peak SNR (dB)", 105, SurveyEntry::getPeakSnrDb,
            value -> Double.isNaN(value) ? "" : DB.format(value))));
        mTableView.getColumns().add(hidden(column("bandwidth", "Bandwidth (kHz)", 115, SurveyEntry::getBandwidth,
            value -> KHZ.format(value / 1E3))));
        mTableView.getColumns().add(column("confidence", "Confidence", 85, SurveyEntry::getConfidence,
            value -> value > 0 ? Math.round(value * 100) + "%" : ""));
        mTableView.getColumns().add(hidden(column("first.seen", "First Seen", 140, SurveyEntry::getFirstSeen,
            value -> value > 0 ? TIME.format(Instant.ofEpochMilli(value)) : "")));
        mTableView.getColumns().add(hidden(column("last.seen", "Last Seen", 140, SurveyEntry::getLastSeen,
            value -> value > 0 ? TIME.format(Instant.ofEpochMilli(value)) : "")));
        mTableView.getColumns().add(column("recordings", "Recordings", 75, entry -> entry.getRecordings().size(),
            value -> value > 0 ? String.valueOf(value) : ""));
        mTableView.getSortOrder().add(frequency);
    }

    /**
     * Speaker icon beside the frequency of the signal listened to.  It follows the row's text color, so it shows on
     * a selected row and with either theme.
     */
    private static IconNode createListeningIcon()
    {
        IconNode icon = new IconNode(FontAwesome.VOLUME_UP);
        icon.setIconSize(13);
        icon.setStyle("-fx-fill: -fx-text-background-color;");
        return icon;
    }

    /**
     * Marks the signal listened to in the table.  JavaFX thread.
     */
    private void updateListening()
    {
        int id = mSurveyManager.getSignalTools().getListeningId(mModel);

        if(id != mListeningId)
        {
            mListeningId = id;
            mTableView.refresh();
        }
    }

    /**
     * Hides the column by default.  The user can show it with the column configuration.
     */
    private static <T> TableColumn<SurveyEntry,T> hidden(TableColumn<SurveyEntry,T> column)
    {
        column.setVisible(false);
        return column;
    }

    /**
     * Column that compares each signal with its radio reference listing: blank without a premium account
     */
    private TableColumn<SurveyEntry,SurveyEntry> createReferenceColumn()
    {
        TableColumn<SurveyEntry,SurveyEntry> column = new TableColumn<>("Radio Reference");
        column.setId("radio.reference");
        column.setPrefWidth(130);
        column.setCellValueFactory(cdf -> new ReadOnlyObjectWrapper<>(cdf.getValue()));
        column.setComparator(Comparator.comparingInt(mReference::getRank));
        column.setCellFactory(c -> new TableCell<>()
        {
            @Override
            protected void updateItem(SurveyEntry entry, boolean empty)
            {
                super.updateItem(entry, empty);
                setText(null);
                setGraphic(empty ? null : mReference.createGraphic(entry));
            }
        });
        TableRowCopy.setCopyText(column, mReference::getCopyText);
        return column;
    }

    /**
     * Redraws the radio reference comparisons after the listings change
     */
    private void refreshReference()
    {
        mTableView.refresh();
        mSummaryView.refresh();
        mDetailsPanel.show(mTableView.getSelectionModel().getSelectedItem());
        mSummaryDetailsPanel.show(mSummaryDetailsPanel.getEntryId() >= 0 ? findEntry(mSummaryDetailsPanel.getEntryId()) :
            null);
    }

    /**
     * Shows the details of the summary's selected channel.  A rebuilt summary selects its rows again, so the
     * channel shown stays shown while it's still selected.
     */
    private void updateSummarySelection()
    {
        updateSelectedEntryIds();

        int shown = mSummaryDetailsPanel.getEntryId();

        for(SurveyEntry entry: mSummaryView.getSelectedEntries())
        {
            if(entry.getId() == shown)
            {
                mSummaryDetailsPanel.show(entry);
                return;
            }
        }

        mSummaryDetailsPanel.show(mSummaryView.getSelectedEntry());
    }

    /**
     * Current entry with the id, or null
     */
    private SurveyEntry findEntry(int id)
    {
        for(SurveyEntry entry: mEntries)
        {
            if(entry.getId() == id)
            {
                return entry;
            }
        }

        return null;
    }

    /**
     * Column whose cells hold a sortable value, shown with the formatter
     */
    private static <T extends Comparable<T>> TableColumn<SurveyEntry,T> column(String id, String title, double width,
                                                                               Function<SurveyEntry,T> value,
                                                                               Function<T,String> formatter)
    {
        TableColumn<SurveyEntry,T> column = new TableColumn<>(title);
        column.setId(id);
        column.setPrefWidth(width);
        column.setCellValueFactory(cdf -> new ReadOnlyObjectWrapper<>(cdf.getValue() != null ?
            value.apply(cdf.getValue()) : null));
        column.setCellFactory(c -> new TableCell<>()
        {
            @Override
            protected void updateItem(T item, boolean empty)
            {
                super.updateItem(item, empty);
                setText(empty || item == null ? null : formatter.apply(item));
            }
        });
        TableRowCopy.setCopyText(column, entry -> {
            T item = value.apply(entry);
            return item != null ? formatter.apply(item) : "";
        });
        return column;
    }

    /**
     * Full description of an entry for its tooltip: the details, heuristics and recordings
     */
    static String getDescription(SurveyEntry entry)
    {
        StringBuilder sb = new StringBuilder();
        sb.append(MHZ.format(entry.getFrequency() / 1E6)).append(" MHz");

        if(entry.getProtocol() != null)
        {
            sb.append(" - ").append(entry.getProtocol());
        }

        for(Map.Entry<String,String> detail: entry.getDetails().entrySet())
        {
            sb.append("\n").append(detail.getKey()).append(": ").append(detail.getValue());
        }

        for(String signaling: entry.getSignaling())
        {
            sb.append("\n").append(signaling);
        }

        if(!entry.getHeuristics().isEmpty())
        {
            sb.append("\n\nHeuristics:");

            for(String heuristic: entry.getHeuristics())
            {
                sb.append("\n  ").append(heuristic);
            }
        }

        sb.append("\n\nSeen in ").append(entry.getObservations()).append(" dwell(s), analyzed ")
            .append(entry.getAnalyses()).append(" time(s)");

        if(entry.getMissedAnalyses() > 0)
        {
            sb.append(", off during ").append(entry.getMissedAnalyses()).append(" analysis attempt(s)");
        }

        for(SurveyRecording recording: entry.getRecordings())
        {
            sb.append("\n").append(recording.type()).append(": ").append(recording.path());
        }

        return sb.toString();
    }

    private TableRow<SurveyEntry> createRow()
    {
        TableRow<SurveyEntry> row = new TableRow<>();
        row.setOnContextMenuRequested(event -> {
            if(!row.isEmpty())
            {
                if(!mTableView.getSelectionModel().isSelected(row.getIndex()))
                {
                    mTableView.getSelectionModel().clearAndSelect(row.getIndex());
                }

                createContextMenu(row.getItem(), true).show(row, event.getScreenX(), event.getScreenY());
                event.consume();
            }
        });
        return row;
    }

    /**
     * Context menu for the entry under the pointer, and the selected entries
     */
    protected ContextMenu createContextMenu(SurveyEntry entry, boolean tableRows)
    {
        MenuItem copyRows = new MenuItem("Copy Selected Rows");
        copyRows.setOnAction(event -> TableRowCopy.copySelected(mTableView));
        copyRows.setVisible(tableRows);
        MenuItem copyFrequency = new MenuItem("Copy Frequency");
        copyFrequency.setOnAction(event -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(MHZ.format(entry.getFrequency() / 1E6));
            Clipboard.getSystemClipboard().setContent(content);
        });
        MenuItem playlist = new MenuItem("Add Selected to Playlist");
        playlist.setOnAction(event -> addToPlaylist());
        playlist.setDisable(mPlaylistActions == null);
        MenuItem folder = new MenuItem("Open Survey Folder");
        folder.setOnAction(event -> openFolder());
        folder.setDisable(mModel == null);
        ContextMenu menu = new ContextMenu(copyRows, copyFrequency, new SeparatorMenuItem(), playlist, folder);

        if(mModel != null && !entry.getRecordings().isEmpty())
        {
            menu.getItems().add(new SeparatorMenuItem());

            for(SurveyRecording recording: entry.getRecordings())
            {
                Path file = mModel.getFolder().resolve(recording.path());
                MenuItem open = new MenuItem("Open " + recording.type() + " Recording " +
                    TIME.format(Instant.ofEpochMilli(recording.start())));
                open.setDisable(!Files.exists(file));
                open.setOnAction(event -> openFile(file));
                menu.getItems().add(open);
            }
        }

        return menu;
    }

    /**
     * Fills the configuration controls
     */
    private void load(SurveyConfiguration configuration)
    {
        //A recording's own survey shows the recording, and a folder survey's recordings show as a folder survey
        mSourceComboBox.setValue(configuration.getSource());
        mRecordingPathField.setText(configuration.getRecordingPath());
        mSubfoldersCheckBox.setSelected(configuration.isIncludeSubfolders());
        mSkipSurveyedCheckBox.setSelected(configuration.isSkipSurveyed());
        mOpcodeInventoryCheckBox.setSelected(configuration.isOpcodeInventory());
        mMaxWindowSpinner.getValueFactory().setValue(configuration.getMaxWindowMinutes());

        if(configuration.getTunerName() != null)
        {
            if(!mTunerComboBox.getItems().contains(configuration.getTunerName()))
            {
                mTunerComboBox.getItems().add(configuration.getTunerName());
            }

            mTunerComboBox.setValue(configuration.getTunerName());
        }

        mNameField.setText(configuration.getName());
        mRangesField.setText(formatRanges(configuration.getRanges()));
        mDwellSpinner.getValueFactory().setValue(configuration.getDwellSeconds());
        mThresholdSpinner.getValueFactory().setValue(configuration.getThresholdDb());
        mAnalysisSpinner.getValueFactory().setValue(configuration.getAnalysisSeconds());
        mConcurrentSpinner.getValueFactory().setValue(configuration.getMaxConcurrentAnalyses());
        mCapturesSpinner.getValueFactory().setValue(configuration.getMaxConcurrentCaptures());
        mRunModeComboBox.setValue(configuration.getRunMode());
        LocalDateTime nextHour = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(1);
        mScheduleStartField.setText(configuration.getScheduleStart() > System.currentTimeMillis() ?
            SCHEDULE.format(toLocal(configuration.getScheduleStart())) : SCHEDULE.format(nextHour));
        mScheduleEndField.setText(configuration.getScheduleEnd() > System.currentTimeMillis() ?
            SCHEDULE.format(toLocal(configuration.getScheduleEnd())) : SCHEDULE.format(nextHour.plusHours(1)));
        mDurationSpinner.getValueFactory().setValue(configuration.getDurationMinutes());
        mKeepIdentifiedCheckBox.setSelected(configuration.isKeepIdentifiedBaseband());
        mKeepUnknownCheckBox.setSelected(configuration.isKeepUnknownBaseband());
        mBasebandSecondsSpinner.getValueFactory().setValue(configuration.getBasebandSeconds());
        mMaxDiskSpinner.getValueFactory().setValue(configuration.getMaxDiskMB());
        mVoiceCheckBox.setSelected(configuration.isVoiceRecording());
        mAutoGainCheckBox.setSelected(configuration.isAutoGain());
        mMultiPassCheckBox.setSelected(configuration.isMultiPass());
        mVoiceChannelsSpinner.getValueFactory().setValue(configuration.getMaxVoiceChannels());
    }

    /**
     * Configuration from the controls
     * @throws IllegalArgumentException when a control's value isn't valid
     */
    private SurveyConfiguration getConfiguration()
    {
        SurveyConfiguration configuration = mSurveyManager.getLastConfiguration();
        configuration.setSource(mSourceComboBox.getValue());
        configuration.setRecordingPath(mRecordingPathField.getText() != null && !mRecordingPathField.getText().isBlank() ?
            mRecordingPathField.getText().trim() : null);
        configuration.setIncludeSubfolders(mSubfoldersCheckBox.isSelected());
        configuration.setSkipSurveyed(mSkipSurveyedCheckBox.isSelected());
        configuration.setOpcodeInventory(mOpcodeInventoryCheckBox.isSelected());
        configuration.setMaxWindowMinutes(mMaxWindowSpinner.getValue());
        configuration.setTunerName(mTunerComboBox.getValue());
        configuration.setName(mNameField.getText() != null ? mNameField.getText().trim() : null);
        //A recording survey covers the whole recording, and keeps the live survey's ranges for later
        if(configuration.getSource() == SurveyConfiguration.Source.LIVE)
        {
            configuration.setRanges(parseRanges(mRangesField.getText()));
        }
        configuration.setDwellSeconds(mDwellSpinner.getValue());
        configuration.setThresholdDb(mThresholdSpinner.getValue());
        configuration.setAnalysisSeconds(mAnalysisSpinner.getValue());
        configuration.setMaxConcurrentAnalyses(mConcurrentSpinner.getValue());
        configuration.setMaxConcurrentCaptures(mCapturesSpinner.getValue());
        configuration.setRunMode(mRunModeComboBox.getValue());
        configuration.setDurationMinutes(mDurationSpinner.getValue());

        if(configuration.getRunMode() == SurveyConfiguration.RunMode.SCHEDULED)
        {
            long start = parseTime(mScheduleStartField.getText(), "start");
            long end = parseTime(mScheduleEndField.getText(), "end");

            if(end <= start || end <= System.currentTimeMillis())
            {
                throw new IllegalArgumentException("The scheduled end time must be after the start time and in the " +
                    "future");
            }

            configuration.setScheduleStart(start);
            configuration.setScheduleEnd(end);
        }

        configuration.setKeepIdentifiedBaseband(mKeepIdentifiedCheckBox.isSelected());
        configuration.setKeepUnknownBaseband(mKeepUnknownCheckBox.isSelected());
        configuration.setBasebandSeconds(mBasebandSecondsSpinner.getValue());
        configuration.setMaxDiskMB(mMaxDiskSpinner.getValue());
        configuration.setVoiceRecording(mVoiceCheckBox.isSelected());
        configuration.setAutoGain(mAutoGainCheckBox.isSelected());
        configuration.setMultiPass(mMultiPassCheckBox.isSelected());
        configuration.setMaxVoiceChannels(mVoiceChannelsSpinner.getValue());
        return configuration;
    }

    private static LocalDateTime toLocal(long millis)
    {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault());
    }

    /**
     * Parses a local schedule time
     * @throws IllegalArgumentException when the text isn't a valid time
     */
    private static long parseTime(String text, String label)
    {
        try
        {
            return LocalDateTime.parse(text != null ? text.trim() : "", SCHEDULE).atZone(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        }
        catch(DateTimeParseException e)
        {
            throw new IllegalArgumentException("The scheduled " + label + " time [" + text + "] isn't yyyy-MM-dd HH:mm");
        }
    }

    /**
     * Adds channels for the selected entries, or every entry when none is selected, to the playlist
     */
    private void addToPlaylist()
    {
        if(mPlaylistActions == null || mModel == null)
        {
            return;
        }

        List<SurveyEntry> entries = mSummaryView.isVisible() ? mSummaryView.getSelectedEntries() :
            new ArrayList<>(mTableView.getSelectionModel().getSelectedItems());

        if(entries.isEmpty())
        {
            entries.addAll(mEntries);
        }

        addToPlaylist(entries);
    }

    /**
     * Adds channels for the entries to the playlist
     */
    private void addToPlaylist(List<SurveyEntry> entries)
    {
        if(mPlaylistActions == null || mModel == null)
        {
            return;
        }

        SurveyResults results = mModel.getResults();
        List<Channel> channels = SurveyPlaylist.createChannels(results, entries);
        Alert alert;

        if(channels.isEmpty())
        {
            alert = new Alert(Alert.AlertType.INFORMATION, "None of these signals is identified with a decoder.  " +
                "Traffic and data channels are left out: their control channel follows them.");
            alert.setHeaderText("No channels to add");
        }
        else
        {
            List<String> errors = new ArrayList<>();

            for(Channel channel: channels)
            {
                mPlaylistActions.addChannel(channel, false, errors::add);
            }

            alert = new Alert(Alert.AlertType.INFORMATION, channels.size() + " channel" +
                (channels.size() == 1 ? "" : "s") + " added to the playlist under system [" +
                SurveyPlaylist.getSystemName(results) + "], not started.  Channels already in the playlist were " +
                "skipped.");
            alert.setHeaderText("Added to the playlist");
        }

        alert.initOwner(getScene() != null ? getScene().getWindow() : null);
        alert.show();
    }

    /**
     * Parses frequency ranges in MHz, e.g. "851-869, 450.5-451.5"
     * @throws IllegalArgumentException when a range isn't valid
     */
    public static List<SurveyConfiguration.FrequencyRange> parseRanges(String text)
    {
        List<SurveyConfiguration.FrequencyRange> ranges = new ArrayList<>();

        if(text == null || text.isBlank())
        {
            return ranges;
        }

        for(String part: text.split("[,;]"))
        {
            String trimmed = part.trim();

            if(trimmed.isEmpty())
            {
                continue;
            }

            String[] bounds = trimmed.split("\\s*-\\s*");

            if(bounds.length != 2)
            {
                throw new IllegalArgumentException("Frequency range [" + trimmed + "] isn't minimum-maximum in MHz");
            }

            try
            {
                long minimum = Math.round(Double.parseDouble(bounds[0].trim()) * 1E6);
                long maximum = Math.round(Double.parseDouble(bounds[1].trim()) * 1E6);

                if(minimum <= 0 || maximum <= minimum)
                {
                    throw new IllegalArgumentException("Frequency range [" + trimmed + "] needs a minimum below its " +
                        "maximum");
                }

                ranges.add(new SurveyConfiguration.FrequencyRange(minimum, maximum));
            }
            catch(NumberFormatException e)
            {
                throw new IllegalArgumentException("Frequency range [" + trimmed + "] isn't minimum-maximum in MHz");
            }
        }

        return ranges;
    }

    /**
     * Ranges as text in MHz
     */
    public static String formatRanges(List<SurveyConfiguration.FrequencyRange> ranges)
    {
        List<String> parts = new ArrayList<>();

        for(SurveyConfiguration.FrequencyRange range: ranges)
        {
            parts.add(RANGE_MHZ.format(range.minimum() / 1E6) + "-" + RANGE_MHZ.format(range.maximum() / 1E6));
        }

        return String.join(", ", parts);
    }

    private void refreshTuners()
    {
        String selected = mTunerComboBox.getValue();
        List<String> names = mSurveyManager.getIdleTunerNames();

        if(selected != null && !names.contains(selected))
        {
            names.add(0, selected);
        }

        mTunerComboBox.getItems().setAll(names);
        mTunerComboBox.setValue(selected);
    }

    /**
     * Stops every running playlist channel, after the user confirms, to free the tuners for a live survey
     */
    private void stopAllChannels()
    {
        if(mChannelProcessingManager == null)
        {
            return;
        }

        int count = mChannelProcessingManager.getProcessingChannels().size();
        Alert alert;

        if(count == 0)
        {
            alert = new Alert(Alert.AlertType.INFORMATION, "No playlist channels are running.");
            alert.setHeaderText("Stop All Channels");
            alert.initOwner(getScene() != null ? getScene().getWindow() : null);
            alert.show();
            return;
        }

        alert = new Alert(Alert.AlertType.CONFIRMATION, "Stop the " + count + " running channel" +
            (count == 1 ? "" : "s") + ", including traffic channels, to free their tuners?  The channels stay in the " +
            "playlist and can be started again from the playlist editor.", ButtonType.OK, ButtonType.CANCEL);
        alert.setHeaderText("Stop All Channels");
        alert.initOwner(getScene() != null ? getScene().getWindow() : null);

        if(alert.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK)
        {
            return;
        }

        mStopChannelsButton.setDisable(true);

        ThreadPool.CACHED.execute(() -> {
            try
            {
                mChannelProcessingManager.shutdown();
            }
            finally
            {
                Platform.runLater(() -> {
                    mStopChannelsButton.setDisable(false);
                    refreshTuners();
                });
            }
        });
    }

    /**
     * Chooses the recording, or the folder of recordings, to survey
     */
    private void browse()
    {
        String current = mRecordingPathField.getText();
        Path start = current != null && !current.isBlank() ? Path.of(current.trim()) : null;

        if(start != null && !Files.isDirectory(start))
        {
            start = start.getParent();
        }

        java.io.File selected;

        if(mSourceComboBox.getValue() == SurveyConfiguration.Source.FOLDER)
        {
            javafx.stage.DirectoryChooser chooser = new javafx.stage.DirectoryChooser();
            chooser.setTitle("Folder of Baseband Recordings");

            if(start != null && Files.isDirectory(start))
            {
                chooser.setInitialDirectory(start.toFile());
            }

            selected = chooser.showDialog(getScene() != null ? getScene().getWindow() : null);
        }
        else
        {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Baseband Recording");
            List<String> basebandGlobs = new ArrayList<>();
            basebandGlobs.add("*.wav");
            basebandGlobs.addAll(Arrays.asList(IQRecording.getExtensionGlobs()));
            FileChooser.ExtensionFilter basebandFilter = new FileChooser.ExtensionFilter(
                "Baseband Recordings (" + String.join(", ", basebandGlobs) + ")", basebandGlobs);
            chooser.getExtensionFilters().addAll(basebandFilter,
                new FileChooser.ExtensionFilter("Wave Recordings (*.wav)", "*.wav"),
                new FileChooser.ExtensionFilter("Raw I/Q Recordings (" +
                    String.join(", ", IQRecording.getExtensionGlobs()) + ")", IQRecording.getExtensionGlobs()));
            chooser.setSelectedExtensionFilter(basebandFilter);

            if(start != null && Files.isDirectory(start))
            {
                chooser.setInitialDirectory(start.toFile());
            }

            selected = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);
        }

        if(selected != null)
        {
            mRecordingPathField.setText(selected.getAbsolutePath());
        }
    }

    private void start()
    {
        try
        {
            mSurveyManager.start(getConfiguration());
        }
        catch(Exception e)
        {
            Alert alert = new Alert(Alert.AlertType.WARNING, e.getMessage());
            alert.setHeaderText("Can't start the survey");
            alert.initOwner(getScene() != null ? getScene().getWindow() : null);
            alert.show();
        }
    }

    private void openSurvey()
    {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Open Survey Results");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Survey results", SurveyResults.FILE_NAME));
        Path surveys = mSurveyManager.getSurveysFolder();

        if(Files.isDirectory(surveys))
        {
            chooser.setInitialDirectory(surveys.toFile());
        }

        File file = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);

        if(file != null)
        {
            try
            {
                mSurveyManager.open(file.toPath());
            }
            catch(Exception e)
            {
                mLog.error("Unable to open survey " + file, e);
                Alert alert = new Alert(Alert.AlertType.ERROR, e.getMessage());
                alert.setHeaderText("Can't open the survey");
                alert.initOwner(getScene() != null ? getScene().getWindow() : null);
                alert.show();
            }
        }
    }

    private void openFile(Path file)
    {
        ThreadPool.CACHED.submit(() -> {
            try
            {
                DesktopLauncher.open(file.toFile());
            }
            catch(Exception e)
            {
                mLog.error("Couldn't open the survey recording " + file, e);
            }
        });
    }

    private void openFolder()
    {
        Path folder = mModel != null ? mModel.getFolder() : mSurveyManager.getSurveysFolder();

        ThreadPool.CACHED.submit(() -> {
            try
            {
                Files.createDirectories(folder);
                DesktopLauncher.open(folder.toFile());
            }
            catch(Exception e)
            {
                mLog.error("Couldn't open the survey folder " + folder, e);
            }
        });
    }

    /**
     * Shows the survey's results and follows its changes
     */
    private void showModel(SurveyModel model)
    {
        if(mModel != null)
        {
            mModel.removeListener(mModelListener);
        }

        mModel = model;
        mEntries.clear();
        mRowIndexes.clear();

        if(model != null)
        {
            //Listen first, so that no change is missed: a change applied twice just replaces the row
            model.addListener(mModelListener);
            SurveyResults results = model.getResults();

            //A reviewed survey shows how it was run
            if(model.isReadOnly())
            {
                load(results.getConfiguration());
            }

            for(SurveyEntry entry: results.getEntries())
            {
                updateEntry(entry);
            }

            updateHeader(results);
        }

        updateControls();
    }

    /**
     * Adds or replaces the entry's row
     */
    /**
     * Removes the row of an entry merged into another
     */
    private void removeEntry(int id)
    {
        mEntries.removeIf(entry -> entry.getId() == id);

        if(mDetailsPanel.getEntryId() == id)
        {
            mDetailsPanel.show(mTableView.getSelectionModel().getSelectedItem());
        }

        if(mSummaryDetailsPanel.getEntryId() == id)
        {
            mSummaryDetailsPanel.show(null);
        }
        //Row positions changed
        mRowIndexes.clear();
        updateSummary();

        //The signal listened to can merge into another
        if(id == mListeningId)
        {
            updateListening();
        }
    }

    private void updateEntry(SurveyEntry entry)
    {
        Integer index = mRowIndexes.get(entry.getId());

        if(index != null && index < mEntries.size() && mEntries.get(index).getId() == entry.getId())
        {
            mEntries.set(index, entry);
        }
        else
        {
            //Removing a row moves the rows after it: find the row, or add it
            int found = -1;

            for(int x = 0; x < mEntries.size(); x++)
            {
                if(mEntries.get(x).getId() == entry.getId())
                {
                    found = x;
                    break;
                }
            }

            if(found >= 0)
            {
                mEntries.set(found, entry);
                mRowIndexes.put(entry.getId(), found);
            }
            else
            {
                mEntries.add(entry);
                mRowIndexes.put(entry.getId(), mEntries.size() - 1);
            }
        }

        //The selected signal's details follow its changes
        if(mDetailsPanel.getEntryId() == entry.getId())
        {
            mDetailsPanel.show(entry);
        }

        if(mSummaryDetailsPanel.getEntryId() == entry.getId())
        {
            mSummaryDetailsPanel.show(entry);
        }

        updateSummary();
    }

    private void updateHeader(SurveyResults header)
    {
        mStateLabel.setText(getStateText(header));
        mState = header.getState();
        mHeader = header;

        if(header.getState() == SurveyResults.State.RUNNING && header.getPlannedEndTime() > 0 &&
           (mModel == null || !mModel.isReadOnly()))
        {
            mCountdown.play();
        }
        else
        {
            mCountdown.stop();
        }

        updateControls();
        mDiskUsageBytes = header.getDiskUsageBytes();
        mDiskLimitMB = header.getConfiguration() != null ? header.getConfiguration().getMaxDiskMB() : 0;
        updateSummary();
        mStateLabel.setTooltip(mModel != null ? new Tooltip(mModel.getFolder().toString()) : null);
    }

    /**
     * State of the survey, e.g. Running (Timed, 42:05 left): message
     */
    private String getStateText(SurveyResults header)
    {
        StringBuilder sb = new StringBuilder();

        if(mModel != null && mModel.isReadOnly())
        {
            sb.append("Reviewing survey started ");
            sb.append(header.getStartTime() > 0 ? TIME.format(Instant.ofEpochMilli(header.getStartTime())) : "-");
            sb.append(" (").append(header.getState()).append(")");
        }
        else
        {
            sb.append(header.getState());
            String runMode = getRunModeText(header);

            if(runMode != null)
            {
                sb.append(" (").append(runMode).append(")");
            }

            if(header.getStateMessage() != null && !header.getStateMessage().equals(header.getState().toString()))
            {
                sb.append(": ").append(header.getStateMessage());
            }
        }

        return sb.toString();
    }

    /**
     * Run setting of a running survey, with the time left of a timed or scheduled survey, e.g. Timed, 42:05 left
     * @return text, or null when the survey isn't running or surveys recordings
     */
    private static String getRunModeText(SurveyResults header)
    {
        SurveyConfiguration configuration = header.getConfiguration();

        if(header.getState() != SurveyResults.State.RUNNING || configuration == null ||
           configuration.getSource() != SurveyConfiguration.Source.LIVE)
        {
            return null;
        }

        String text = configuration.getRunMode().toString();

        if(header.getPlannedEndTime() > 0)
        {
            text += ", " + formatTimeLeft(header.getPlannedEndTime() - System.currentTimeMillis()) + " left";
        }

        return text;
    }

    /**
     * Formats a time left as h:mm:ss, or m:ss under an hour
     */
    static String formatTimeLeft(long millis)
    {
        long seconds = Math.max(0, (millis + 999) / 1000);
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        seconds %= 60;
        return hours > 0 ? String.format("%d:%02d:%02d", hours, minutes, seconds) :
            String.format("%d:%02d", minutes, seconds);
    }

    /**
     * Refreshes the state label, for the countdown of a timed or scheduled survey
     */
    private void updateStateLabel()
    {
        if(mHeader != null)
        {
            mStateLabel.setText(getStateText(mHeader));
        }
    }

    private void updateSummary()
    {
        int identified = 0;

        for(SurveyEntry entry: mEntries)
        {
            if(entry.getStatus() == SurveyEntry.Status.IDENTIFIED)
            {
                identified++;
            }
        }

        String summary = mEntries.size() + " signal" + (mEntries.size() == 1 ? "" : "s") + ", " + identified +
            " identified";

        if(mModel != null && mDiskUsageBytes > 0)
        {
            summary += " \u00B7 " + KHZ.format(mDiskUsageBytes / (1024.0 * 1024.0)) + " MB" +
                (mDiskLimitMB > 0 ? " of " + mDiskLimitMB + " MB" : "") + " used";
        }

        mSummaryLabel.setText(summary);
        mPlaylistButton.setDisable(mPlaylistActions == null || mEntries.isEmpty());
        updateCreatePlaylistButton();
    }

    /**
     * Enables Create Playlist for a survey with signals that has finished, or a saved survey that the user opened
     */
    private void updateCreatePlaylistButton()
    {
        mCreatePlaylistButton.setDisable(mPlaylistActions == null || !isSurveyFinished() || mEntries.isEmpty());
    }

    /**
     * Indicates if the shown survey is a saved survey that the user opened, or one that has finished: completed, or
     * stopped, which is how a continuous survey ends
     */
    private boolean isSurveyFinished()
    {
        if(mModel == null)
        {
            return false;
        }

        if(mModel.isReadOnly())
        {
            return true;
        }

        return !mSurveyManager.isRunning() && mState != null && mState != SurveyResults.State.RUNNING &&
            mState != SurveyResults.State.WAITING;
    }

    /**
     * Adds a channel for each of the finished survey's signals that can be monitored on its own to the playlist,
     * after the user confirms
     */
    private void createPlaylist()
    {
        if(mPlaylistActions == null || !isSurveyFinished())
        {
            return;
        }

        SurveyResults results = mModel.getResults();
        SurveyPlaylist.PlaylistChannels playlist = SurveyPlaylist.createPlaylistChannels(results,
            new ArrayList<>(mEntries));
        javafx.stage.Window owner = getScene() != null ? getScene().getWindow() : null;
        String leftOut = "Left out: " + playlist.followed() + " traffic or data channel" +
            (playlist.followed() == 1 ? "" : "s") + ", which their control channels follow, and " + playlist.other() +
            " carrier, wideband or undecodable signal" + (playlist.other() == 1 ? "" : "s") + ".";

        if(playlist.channels().isEmpty())
        {
            Alert alert = new Alert(Alert.AlertType.INFORMATION, "None of the survey's signals gets a channel.  " +
                leftOut);
            alert.setHeaderText("No channels to create");
            alert.initOwner(owner);
            alert.show();
            return;
        }

        String system = SurveyPlaylist.getSystemName(results);
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION, "Add " + playlist.channels().size() + " channel" +
            (playlist.channels().size() == 1 ? "" : "s") + " to the playlist under system [" + system + "]?\n\n" +
            playlist.control() + " trunked system control channel" + (playlist.control() == 1 ? "" : "s") + "\n" +
            playlist.conventional() + " repeater or conventional channel" +
            (playlist.conventional() == 1 ? "" : "s") + "\n" +
            playlist.unknown() + " unknown protocol channel" + (playlist.unknown() == 1 ? "" : "s") +
            " (NBFM)\n\n" + leftOut + "  The channels aren't started, and channels already in the playlist are " +
            "skipped.", ButtonType.OK, ButtonType.CANCEL);
        confirm.setHeaderText("Create Playlist");
        confirm.initOwner(owner);
        confirm.showAndWait().filter(ButtonType.OK::equals).ifPresent(button -> {
            List<String> errors = new ArrayList<>();

            for(Channel channel: playlist.channels())
            {
                mPlaylistActions.addChannel(channel, false, errors::add);
            }

            Alert done = new Alert(Alert.AlertType.INFORMATION, playlist.channels().size() + " channel" +
                (playlist.channels().size() == 1 ? "" : "s") + " added to the playlist under system [" + system +
                "], not started." + (errors.isEmpty() ? "" : "\n\n" + String.join("\n", errors)));
            done.setHeaderText("Playlist created");
            done.initOwner(owner);
            done.show();
        });
    }

    private void updateControls()
    {
        boolean running = mSurveyManager.isRunning();
        mOpenButton.setDisable(running);
        //The settings are locked while a survey runs, but the pane's header stays active so it can be collapsed
        mConfigurationPane.getContent().setDisable(running);
        SurveyConfiguration.Source source = mSourceComboBox.getValue() != null ? mSourceComboBox.getValue() :
            SurveyConfiguration.Source.LIVE;
        boolean live = source == SurveyConfiguration.Source.LIVE;
        boolean folder = source == SurveyConfiguration.Source.FOLDER;
        mTunerLabel.setVisible(live);
        mTunerLabel.setManaged(live);
        mTunerComboBox.setVisible(live);
        mTunerComboBox.setManaged(live);
        mAutoGainCheckBox.setVisible(live);
        mAutoGainCheckBox.setManaged(live);
        boolean stopChannels = live && mChannelProcessingManager != null;
        mStopChannelsButton.setVisible(stopChannels);
        mStopChannelsButton.setManaged(stopChannels);
        mRecordingBox.setVisible(!live);
        mRecordingBox.setManaged(!live);
        mSubfoldersCheckBox.setVisible(folder);
        mSubfoldersCheckBox.setManaged(folder);
        mSkipSurveyedCheckBox.setVisible(folder);
        mSkipSurveyedCheckBox.setManaged(folder);
        //The opcode inventory is only taken by a recording or folder survey
        mOpcodeInventoryCheckBox.setVisible(!live);
        mOpcodeInventoryCheckBox.setManaged(!live);
        mRecordingPathField.setPromptText(folder ? "Choose a folder of tuner baseband recordings" :
            "Choose a tuner baseband recording");
        mRangesField.setDisable(!live);
        mMaxWindowSpinner.setDisable(!live);
        mMultiPassCheckBox.setDisable(!live);
        mCapturesSpinner.setDisable(!live);
        mRunModeComboBox.setDisable(!live);
        boolean timed = live && mRunModeComboBox.getValue() == SurveyConfiguration.RunMode.DURATION;
        mDurationBox.setVisible(timed);
        mDurationBox.setManaged(timed);
        boolean scheduled = live && mRunModeComboBox.getValue() == SurveyConfiguration.RunMode.SCHEDULED;
        mScheduleBox.setVisible(scheduled);
        mScheduleBox.setManaged(scheduled);
        //One button: it starts a survey, then stops the running survey, or cancels one waiting for its start time
        if(running)
        {
            mStartStopButton.setText(mState == SurveyResults.State.WAITING ? "Cancel" : "Stop");
            mStartStopButton.setGraphic(mStopIcon);
        }
        else
        {
            mStartStopButton.setText(scheduled ? "Schedule Survey" : folder ? "Survey Recordings" :
                live ? "Start Survey" : "Survey Recording");
            mStartStopButton.setGraphic(mStartIcon);
        }
        mPlaylistButton.setDisable(mPlaylistActions == null || mEntries.isEmpty());
        updateCreatePlaylistButton();
        mBasebandSecondsSpinner.setDisable(!mKeepIdentifiedCheckBox.isSelected() && !mKeepUnknownCheckBox.isSelected());
        mVoiceChannelsSpinner.setDisable(!mVoiceCheckBox.isSelected());
    }
}
