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

package io.github.dsheirer.gui.playlist.channel;

import io.github.dsheirer.gui.control.AccessibleToggleSwitch;
import io.github.dsheirer.gui.control.IntegerTextField;
import io.github.dsheirer.gui.playlist.eventlog.EventLogConfigurationEditor;
import io.github.dsheirer.gui.playlist.record.RecordConfigurationEditor;
import io.github.dsheirer.gui.playlist.source.FrequencyField;
import io.github.dsheirer.gui.playlist.source.FrequencyEditor;
import io.github.dsheirer.gui.playlist.source.SourceConfigurationEditor;
import io.github.dsheirer.gui.table.TableColumnWidthMonitor;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nxdn.channel.ChannelFrequency;
import io.github.dsheirer.module.decode.nxdn.channel.ObservableChannelFrequency;
import io.github.dsheirer.module.decode.tetrapol.DecodeConfigTetrapol;
import io.github.dsheirer.module.decode.tetrapol.Band;
import io.github.dsheirer.module.decode.tetrapol.Polarity;
import io.github.dsheirer.module.log.EventLogType;
import io.github.dsheirer.module.log.config.EventLogConfiguration;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.util.ArrayList;
import java.util.List;
import javafx.collections.FXCollections;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.controlsfx.control.ToggleSwitch;

/**
 * TETRAPOL channel configuration editor
 */
public class TetrapolConfigurationEditor extends ChannelConfigurationEditor
{
    private static final String BAND_AUTOMATIC = "Automatic (from frequency)";
    private static final String[] CHANNEL_SPACING_LABELS = {"None (channel map only)", "6.25 kHz", "10 kHz",
        "12.5 kHz"};
    private static final int[] CHANNEL_SPACINGS = {0, 6250, 10000, 12500};
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private SourceConfigurationEditor mSourceConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private RecordConfigurationEditor mRecordConfigurationEditor;
    private ComboBox<String> mBandComboBox;
    private ComboBox<Polarity> mPolarityComboBox;
    private ComboBox<String> mChannelSpacingComboBox;
    private IntegerTextField mReferenceChannelIdField;
    private FrequencyField mReferenceFrequencyField;
    private ToggleSwitch mAutomaticScramblingSwitch;
    private Spinner<Integer> mScramblingCodeSpinner;
    private Spinner<Integer> mTrafficChannelPoolSizeSpinner;
    private ToggleSwitch mIgnoreDataCallsSwitch;
    private TableView<ObservableChannelFrequency> mChannelMapTable;
    private Button mAddChannelButton;
    private Button mDeleteChannelButton;
    private IntegerTextField mChannelIdField;
    private FrequencyField mDownlinkFrequencyField;

    /**
     * Constructs an instance
     * @param playlistManager for playlists
     * @param tunerManager for tuners
     * @param settings for user settings
     * @param filterProcessor for filtering
     */
    public TetrapolConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
                                       Settings settings, IFilterProcessor filterProcessor)
    {
        super(playlistManager, tunerManager, settings, filterProcessor);
        getTitledPanesBox().getChildren().add(getSourcePane());
        getTitledPanesBox().getChildren().add(getDecoderPane());
        getTitledPanesBox().getChildren().add(getEventLogPane());
        getTitledPanesBox().getChildren().add(getRecordPane());
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.TETRAPOL;
    }

    private TitledPane getSourcePane()
    {
        if(mSourcePane == null)
        {
            mSourcePane = new TitledPane("Source", getSourceConfigurationEditor());
            mSourcePane.setExpanded(true);
        }

        return mSourcePane;
    }

    private TitledPane getDecoderPane()
    {
        if(mDecoderPane == null)
        {
            mDecoderPane = new TitledPane();
            mDecoderPane.setText("Decoder: TETRAPOL");
            mDecoderPane.setExpanded(true);

            GridPane gridPane = new GridPane();
            gridPane.setPadding(new Insets(10,10,10,10));
            gridPane.setHgap(10);
            gridPane.setVgap(10);

            int row = 0;

            Label helpLabel = new Label("Decodes TETRAPOL (PAS 0001) control and traffic channel signalling and clear " +
                "voice from 12.5 kHz channels.  Audio is experimental and requires JMBE library version 3.3.0 or later.  " +
                "Encrypted calls are muted on the traffic channels that a control channel starts.  A channel that is " +
                "tuned directly to a traffic channel can't identify encrypted calls.");
            helpLabel.setWrapText(true);
            GridPane.setConstraints(helpLabel, 0, row, 6, 1);
            gridPane.getChildren().add(helpLabel);

            row++;

            Label bandLabel = new Label("Frequency Band");
            GridPane.setHalignment(bandLabel, HPos.RIGHT);
            GridPane.setConstraints(bandLabel, 0, row);
            gridPane.getChildren().add(bandLabel);
            GridPane.setConstraints(getBandComboBox(), 1, row, 2, 1);
            gridPane.getChildren().add(getBandComboBox());

            Label polarityLabel = new Label("Polarity");
            polarityLabel.setLabelFor(getPolarityComboBox());
            GridPane.setHalignment(polarityLabel, HPos.RIGHT);
            GridPane.setConstraints(polarityLabel, 3, row);
            gridPane.getChildren().add(polarityLabel);
            GridPane.setConstraints(getPolarityComboBox(), 4, row, 2, 1);
            gridPane.getChildren().add(getPolarityComboBox());

            row++;

            Label automaticLabel = new Label("Automatic Scrambling Detection");
            GridPane.setHalignment(automaticLabel, HPos.RIGHT);
            GridPane.setConstraints(automaticLabel, 0, row);
            gridPane.getChildren().add(automaticLabel);
            GridPane.setConstraints(getAutomaticScramblingSwitch(), 1, row);
            gridPane.getChildren().add(getAutomaticScramblingSwitch());

            Label scramblingLabel = new Label("Scrambling Code");
            GridPane.setHalignment(scramblingLabel, HPos.RIGHT);
            GridPane.setConstraints(scramblingLabel, 2, row);
            gridPane.getChildren().add(scramblingLabel);
            GridPane.setConstraints(getScramblingCodeSpinner(), 3, row);
            gridPane.getChildren().add(getScramblingCodeSpinner());

            row++;

            Label poolSizeLabel = new Label("Max Traffic Channels");
            poolSizeLabel.setLabelFor(getTrafficChannelPoolSizeSpinner());
            GridPane.setHalignment(poolSizeLabel, HPos.RIGHT);
            GridPane.setConstraints(poolSizeLabel, 0, row);
            gridPane.getChildren().add(poolSizeLabel);
            GridPane.setConstraints(getTrafficChannelPoolSizeSpinner(), 1, row);
            gridPane.getChildren().add(getTrafficChannelPoolSizeSpinner());

            Label ignoreDataLabel = new Label("Ignore Data Calls");
            ignoreDataLabel.setLabelFor(getIgnoreDataCallsSwitch());
            GridPane.setHalignment(ignoreDataLabel, HPos.RIGHT);
            GridPane.setConstraints(ignoreDataLabel, 2, row);
            gridPane.getChildren().add(ignoreDataLabel);
            GridPane.setConstraints(getIgnoreDataCallsSwitch(), 3, row);
            gridPane.getChildren().add(getIgnoreDataCallsSwitch());

            row++;

            Label channelPlanLabel = new Label("Channel Plan: the network doesn't broadcast the frequency of a " +
                "channel ID.  Channel IDs are normally evenly spaced, so a channel spacing and the downlink " +
                "frequency of one channel ID (or of channel ID 0) give the frequency of every channel ID.");
            channelPlanLabel.setWrapText(true);
            GridPane.setConstraints(channelPlanLabel, 0, row, 6, 1);
            gridPane.getChildren().add(channelPlanLabel);

            row++;

            Label spacingLabel = new Label("Channel Spacing");
            spacingLabel.setLabelFor(getChannelSpacingComboBox());
            GridPane.setHalignment(spacingLabel, HPos.RIGHT);
            GridPane.setConstraints(spacingLabel, 0, row);
            gridPane.getChildren().add(spacingLabel);
            GridPane.setConstraints(getChannelSpacingComboBox(), 1, row);
            gridPane.getChildren().add(getChannelSpacingComboBox());

            HBox referenceBox = new HBox();
            referenceBox.setAlignment(Pos.CENTER_LEFT);
            referenceBox.setSpacing(5);
            Label referenceIdLabel = new Label("Reference Channel ID");
            referenceIdLabel.setLabelFor(getReferenceChannelIdField());
            Label referenceFrequencyLabel = new Label("Downlink Frequency (MHz)");
            referenceFrequencyLabel.setLabelFor(getReferenceFrequencyField());
            referenceFrequencyLabel.setPadding(new Insets(0, 0, 0, 5));
            referenceBox.getChildren().addAll(referenceIdLabel, getReferenceChannelIdField(), referenceFrequencyLabel,
                getReferenceFrequencyField());
            GridPane.setConstraints(referenceBox, 2, row, 4, 1);
            gridPane.getChildren().add(referenceBox);

            row++;

            Label channelMapLabel = new Label("Channel Map: the downlink frequency of individual channel IDs, which " +
                "override the channel plan, for channels outside the plan or when there is no channel plan.");
            channelMapLabel.setWrapText(true);
            GridPane.setConstraints(channelMapLabel, 0, row, 6, 1);
            gridPane.getChildren().add(channelMapLabel);

            row++;

            GridPane.setConstraints(getChannelMapTable(), 0, row, 5, 3);
            gridPane.getChildren().add(getChannelMapTable());

            VBox buttonsBox = new VBox();
            buttonsBox.setAlignment(Pos.CENTER);
            buttonsBox.setSpacing(10);
            buttonsBox.getChildren().addAll(getAddChannelButton(), getDeleteChannelButton());
            GridPane.setConstraints(buttonsBox, 5, row, 1, 3);
            gridPane.getChildren().add(buttonsBox);

            row += 3;

            HBox channelEditorBox = new HBox();
            channelEditorBox.setAlignment(Pos.CENTER_LEFT);
            channelEditorBox.setSpacing(5);
            Label channelIdLabel = new Label("Channel ID");
            channelIdLabel.setLabelFor(getChannelIdField());
            Label downlinkLabel = new Label("Downlink Frequency (MHz)");
            downlinkLabel.setLabelFor(getDownlinkFrequencyField());
            downlinkLabel.setPadding(new Insets(0, 0, 0, 5));
            channelEditorBox.getChildren().addAll(channelIdLabel, getChannelIdField(), downlinkLabel,
                getDownlinkFrequencyField());
            GridPane.setConstraints(channelEditorBox, 0, row, 5, 1);
            gridPane.getChildren().add(channelEditorBox);

            mDecoderPane.setContent(gridPane);
        }

        return mDecoderPane;
    }

    private ComboBox<String> getBandComboBox()
    {
        if(mBandComboBox == null)
        {
            mBandComboBox = new ComboBox<>();
            mBandComboBox.getItems().add(BAND_AUTOMATIC);

            for(Band band : Band.values())
            {
                mBandComboBox.getItems().add(band.name());
            }

            mBandComboBox.getSelectionModel().select(BAND_AUTOMATIC);
            mBandComboBox.setTooltip(new Tooltip("Frequency band, which determines the interleaving and " +
                "differential precoding.  Automatic selects VHF below 150 MHz and UHF otherwise."));
            mBandComboBox.setDisable(true);
            mBandComboBox.getSelectionModel().selectedItemProperty()
                .addListener((o, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mBandComboBox;
    }

    private ComboBox<Polarity> getPolarityComboBox()
    {
        if(mPolarityComboBox == null)
        {
            mPolarityComboBox = new ComboBox<>();
            mPolarityComboBox.getItems().addAll(Polarity.values());
            mPolarityComboBox.getSelectionModel().select(Polarity.DOWNLINK);
            mPolarityComboBox.setTooltip(new Tooltip("Signal polarity.  Downlink (base station, including the " +
                "control channel) and direct mode transmissions are spectrally inverted, uplink transmissions are " +
                "not.  Auto-Detect selects the polarity from the sync pattern, which can also lock to a spectral " +
                "image of the signal."));
            mPolarityComboBox.setDisable(true);
            mPolarityComboBox.getSelectionModel().selectedItemProperty()
                .addListener((o, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mPolarityComboBox;
    }

    private ToggleSwitch getAutomaticScramblingSwitch()
    {
        if(mAutomaticScramblingSwitch == null)
        {
            mAutomaticScramblingSwitch = new AccessibleToggleSwitch();
            mAutomaticScramblingSwitch.setSelected(true);
            mAutomaticScramblingSwitch.setTooltip(new Tooltip("Detect the channel's scrambling code automatically"));
            mAutomaticScramblingSwitch.setDisable(true);
            mAutomaticScramblingSwitch.selectedProperty().addListener((o, oldValue, newValue) -> {
                getScramblingCodeSpinner().setDisable(newValue);
                modifiedProperty().set(true);
            });
        }

        return mAutomaticScramblingSwitch;
    }

    private Spinner<Integer> getScramblingCodeSpinner()
    {
        if(mScramblingCodeSpinner == null)
        {
            mScramblingCodeSpinner = new Spinner<>();
            mScramblingCodeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 127, 0));
            mScramblingCodeSpinner.setEditable(true);
            mScramblingCodeSpinner.setPrefWidth(90);
            mScramblingCodeSpinner.setTooltip(new Tooltip("Scrambling code (0-127) when not detected automatically. " +
                "Code 0 indicates no scrambling."));
            mScramblingCodeSpinner.setDisable(true);
            mScramblingCodeSpinner.valueProperty().addListener((o, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mScramblingCodeSpinner;
    }

    private TitledPane getEventLogPane()
    {
        if(mEventLogPane == null)
        {
            mEventLogPane = new TitledPane("Logging", getEventLogConfigurationEditor());
            mEventLogPane.setExpanded(false);
        }

        return mEventLogPane;
    }

    private TitledPane getRecordPane()
    {
        if(mRecordPane == null)
        {
            mRecordPane = new TitledPane();
            mRecordPane.setText("Recording");
            mRecordPane.setExpanded(false);
            VBox vBox = new VBox();
            vBox.getChildren().addAll(getRecordConfigurationEditor());
            mRecordPane.setContent(vBox);
        }

        return mRecordPane;
    }

    private SourceConfigurationEditor getSourceConfigurationEditor()
    {
        if(mSourceConfigurationEditor == null)
        {
            mSourceConfigurationEditor = new FrequencyEditor(mTunerManager);
            mSourceConfigurationEditor.modifiedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mSourceConfigurationEditor;
    }

    private EventLogConfigurationEditor getEventLogConfigurationEditor()
    {
        if(mEventLogConfigurationEditor == null)
        {
            List<EventLogType> types = new ArrayList<>();
            types.add(EventLogType.CALL_EVENT);
            types.add(EventLogType.DECODED_MESSAGE);

            mEventLogConfigurationEditor = new EventLogConfigurationEditor(types);
            mEventLogConfigurationEditor.setPadding(new Insets(5,5,5,5));
            mEventLogConfigurationEditor.modifiedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mEventLogConfigurationEditor;
    }

    private RecordConfigurationEditor getRecordConfigurationEditor()
    {
        if(mRecordConfigurationEditor == null)
        {
            List<RecorderType> types = new ArrayList<>();
            types.add(RecorderType.BASEBAND);
            types.add(RecorderType.DEMODULATED_BIT_STREAM);
            types.add(RecorderType.TRAFFIC_BASEBAND);
            types.add(RecorderType.TRAFFIC_DEMODULATED_BIT_STREAM);
            mRecordConfigurationEditor = new RecordConfigurationEditor(types);
            mRecordConfigurationEditor.setDisable(true);
            mRecordConfigurationEditor.modifiedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mRecordConfigurationEditor;
    }

    private Spinner<Integer> getTrafficChannelPoolSizeSpinner()
    {
        if(mTrafficChannelPoolSizeSpinner == null)
        {
            mTrafficChannelPoolSizeSpinner = new Spinner<>();
            mTrafficChannelPoolSizeSpinner.setDisable(true);
            mTrafficChannelPoolSizeSpinner.setTooltip(new Tooltip("Maximum number of traffic channels that a " +
                "control channel can follow at the same time"));
            mTrafficChannelPoolSizeSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            mTrafficChannelPoolSizeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 50));
            mTrafficChannelPoolSizeSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mTrafficChannelPoolSizeSpinner;
    }

    private ToggleSwitch getIgnoreDataCallsSwitch()
    {
        if(mIgnoreDataCallsSwitch == null)
        {
            mIgnoreDataCallsSwitch = new AccessibleToggleSwitch();
            mIgnoreDataCallsSwitch.setAccessibleText("Ignore data calls");
            mIgnoreDataCallsSwitch.setDisable(true);
            mIgnoreDataCallsSwitch.setTooltip(new Tooltip("Don't start a traffic channel for the dedicated data " +
                "channels that the control channel announces"));
            mIgnoreDataCallsSwitch.selectedProperty().addListener((o, ov, nv) -> modifiedProperty().set(true));
        }

        return mIgnoreDataCallsSwitch;
    }

    private TableView<ObservableChannelFrequency> getChannelMapTable()
    {
        if(mChannelMapTable == null)
        {
            mChannelMapTable = new TableView<>(FXCollections.observableArrayList(ObservableChannelFrequency.extractor()));
            mChannelMapTable.setAccessibleText("Channel ID to frequency map");
            mChannelMapTable.setPrefHeight(100.0);
            mChannelMapTable.setDisable(true);

            TableColumn<ObservableChannelFrequency,Number> channelColumn = new TableColumn<>("Channel ID");
            channelColumn.setPrefWidth(100);
            channelColumn.setCellValueFactory(cellData -> cellData.getValue().channelProperty());
            mChannelMapTable.getColumns().add(channelColumn);
            mChannelMapTable.getSortOrder().add(channelColumn);

            TableColumn<ObservableChannelFrequency,Number> downlinkColumn = new TableColumn<>("Downlink Frequency (MHz)");
            downlinkColumn.setCellValueFactory(cellData -> cellData.getValue().downlinkProperty());
            downlinkColumn.setPrefWidth(200);
            mChannelMapTable.getColumns().add(downlinkColumn);
            TableColumnWidthMonitor.monitor(mChannelMapTable, "playlist.channel.tetrapol");

            mChannelMapTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> setChannelFrequency(newValue));
        }

        return mChannelMapTable;
    }

    /**
     * Loads the selected channel map entry into the channel ID and frequency fields
     */
    private void setChannelFrequency(ObservableChannelFrequency channelFrequency)
    {
        //Preserve the modified flag since setting the field values changes it
        boolean modified = modifiedProperty().get();
        getChannelIdField().setDisable(channelFrequency == null);
        getDownlinkFrequencyField().setDisable(channelFrequency == null);
        getDeleteChannelButton().setDisable(channelFrequency == null);
        getChannelIdField().set(channelFrequency != null ? channelFrequency.channelProperty().get() : 0);
        getDownlinkFrequencyField().set(channelFrequency != null ? channelFrequency.downlinkProperty().get() : 0);
        modifiedProperty().set(modified);
    }

    private Button getAddChannelButton()
    {
        if(mAddChannelButton == null)
        {
            mAddChannelButton = new Button("Add");
            mAddChannelButton.setAccessibleText("Add channel frequency");
            mAddChannelButton.setMaxWidth(Double.MAX_VALUE);
            mAddChannelButton.setDisable(true);
            mAddChannelButton.setOnAction(event -> {
                ObservableChannelFrequency channelFrequency = new ObservableChannelFrequency();
                getChannelMapTable().getItems().add(channelFrequency);
                getChannelMapTable().scrollTo(channelFrequency);
                getChannelMapTable().getSelectionModel().select(channelFrequency);
                modifiedProperty().set(true);
            });
        }

        return mAddChannelButton;
    }

    private Button getDeleteChannelButton()
    {
        if(mDeleteChannelButton == null)
        {
            mDeleteChannelButton = new Button("Delete");
            mDeleteChannelButton.setAccessibleText("Delete channel frequency");
            mDeleteChannelButton.setMaxWidth(Double.MAX_VALUE);
            mDeleteChannelButton.setDisable(true);
            mDeleteChannelButton.setOnAction(event -> {
                ObservableChannelFrequency selected = getChannelMapTable().getSelectionModel().getSelectedItem();

                if(selected != null)
                {
                    getChannelMapTable().getItems().remove(selected);
                    modifiedProperty().set(true);
                }
            });
        }

        return mDeleteChannelButton;
    }

    private IntegerTextField getChannelIdField()
    {
        if(mChannelIdField == null)
        {
            mChannelIdField = new IntegerTextField();
            mChannelIdField.setDisable(true);
            mChannelIdField.setPrefWidth(65);
            mChannelIdField.setTooltip(new Tooltip("Channel ID (0 - 4095)"));
            mChannelIdField.textProperty().addListener((observable, oldValue, newValue) -> {
                ObservableChannelFrequency selected = getChannelMapTable().getSelectionModel().getSelectedItem();
                Integer value = mChannelIdField.get();

                if(selected != null && value != null)
                {
                    selected.channelProperty().set(value);
                }

                modifiedProperty().set(true);
            });
        }

        return mChannelIdField;
    }

    private ComboBox<String> getChannelSpacingComboBox()
    {
        if(mChannelSpacingComboBox == null)
        {
            mChannelSpacingComboBox = new ComboBox<>();
            mChannelSpacingComboBox.getItems().addAll(CHANNEL_SPACING_LABELS);
            mChannelSpacingComboBox.getSelectionModel().select(0);
            mChannelSpacingComboBox.setTooltip(new Tooltip("Spacing between consecutive channel IDs (PAS 0001-2 " +
                "4.1: 10 or 12.5 kHz, with a possible 6.25 kHz extension).  None uses the channel map only."));
            mChannelSpacingComboBox.setDisable(true);
            mChannelSpacingComboBox.getSelectionModel().selectedIndexProperty().addListener((o, oldValue, newValue) -> {
                updateChannelPlanControls();
                modifiedProperty().set(true);
            });
        }

        return mChannelSpacingComboBox;
    }

    private IntegerTextField getReferenceChannelIdField()
    {
        if(mReferenceChannelIdField == null)
        {
            mReferenceChannelIdField = new IntegerTextField();
            mReferenceChannelIdField.setDisable(true);
            mReferenceChannelIdField.setPrefWidth(65);
            mReferenceChannelIdField.setTooltip(new Tooltip("Channel ID (0 - 4095) with a known downlink frequency, " +
                "for example a traffic channel that a group activation assigned, or 0 for the base frequency"));
            mReferenceChannelIdField.textProperty()
                .addListener((o, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mReferenceChannelIdField;
    }

    private FrequencyField getReferenceFrequencyField()
    {
        if(mReferenceFrequencyField == null)
        {
            mReferenceFrequencyField = new FrequencyField();
            mReferenceFrequencyField.setDisable(true);
            mReferenceFrequencyField.setTooltip(new Tooltip("Downlink frequency of the reference channel ID"));
            mReferenceFrequencyField.textProperty()
                .addListener((o, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mReferenceFrequencyField;
    }

    /**
     * Index of the channel spacing in the spacing options, or 0 (none) for an unlisted spacing.
     */
    private static int getChannelSpacingIndex(int spacing)
    {
        for(int x = 1; x < CHANNEL_SPACINGS.length; x++)
        {
            if(CHANNEL_SPACINGS[x] == spacing)
            {
                return x;
            }
        }

        return 0;
    }

    /**
     * Enables the reference channel controls when a channel spacing is selected for a TETRAPOL configuration.
     */
    private void updateChannelPlanControls()
    {
        boolean disable = getChannelSpacingComboBox().isDisabled() ||
            getChannelSpacingComboBox().getSelectionModel().getSelectedIndex() <= 0;
        getReferenceChannelIdField().setDisable(disable);
        getReferenceFrequencyField().setDisable(disable);
    }

    private FrequencyField getDownlinkFrequencyField()
    {
        if(mDownlinkFrequencyField == null)
        {
            mDownlinkFrequencyField = new FrequencyField();
            mDownlinkFrequencyField.setDisable(true);
            mDownlinkFrequencyField.textProperty().addListener((observable, oldValue, newValue) -> {
                ObservableChannelFrequency selected = getChannelMapTable().getSelectionModel().getSelectedItem();

                if(selected != null)
                {
                    selected.downlinkProperty().set(mDownlinkFrequencyField.get());
                }

                modifiedProperty().set(true);
            });
        }

        return mDownlinkFrequencyField;
    }

    @Override
    protected void setDecoderConfiguration(DecodeConfiguration config)
    {
        boolean disable = !(config instanceof DecodeConfigTetrapol);
        getTrafficChannelPoolSizeSpinner().setDisable(disable);
        getIgnoreDataCallsSwitch().setDisable(disable);
        getChannelMapTable().getItems().clear();
        getChannelMapTable().setDisable(disable);
        getAddChannelButton().setDisable(disable);
        setChannelFrequency(null);

        if(config instanceof DecodeConfigTetrapol decodeConfig)
        {
            getBandComboBox().setDisable(false);
            getPolarityComboBox().setDisable(false);
            getAutomaticScramblingSwitch().setDisable(false);
            getBandComboBox().getSelectionModel().select(decodeConfig.getBand() != null ?
                decodeConfig.getBand().name() : BAND_AUTOMATIC);
            getPolarityComboBox().getSelectionModel().select(decodeConfig.getPolarity());
            getChannelSpacingComboBox().setDisable(false);
            getChannelSpacingComboBox().getSelectionModel()
                .select(getChannelSpacingIndex(decodeConfig.getChannelSpacing()));
            getReferenceChannelIdField().set(decodeConfig.getReferenceChannelId());
            getReferenceFrequencyField().set(decodeConfig.getReferenceFrequency());
            updateChannelPlanControls();
            boolean automatic = decodeConfig.isAutomaticScramblingCode();
            getAutomaticScramblingSwitch().setSelected(automatic);
            getScramblingCodeSpinner().getValueFactory().setValue(automatic ? 0 : decodeConfig.getScramblingCode());
            getScramblingCodeSpinner().setDisable(automatic);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(decodeConfig.getTrafficChannelPoolSize());
            getIgnoreDataCallsSwitch().setSelected(decodeConfig.isIgnoreDataCalls());

            for(ChannelFrequency channelFrequency : decodeConfig.getChannelMap())
            {
                getChannelMapTable().getItems().add(new ObservableChannelFrequency(channelFrequency));
            }
        }
        else
        {
            getBandComboBox().setDisable(true);
            getPolarityComboBox().setDisable(true);
            getAutomaticScramblingSwitch().setDisable(true);
            getScramblingCodeSpinner().setDisable(true);
            getBandComboBox().getSelectionModel().select(BAND_AUTOMATIC);
            getPolarityComboBox().getSelectionModel().select(Polarity.DOWNLINK);
            getChannelSpacingComboBox().setDisable(true);
            getChannelSpacingComboBox().getSelectionModel().select(0);
            getReferenceChannelIdField().set(0);
            getReferenceFrequencyField().set(0);
            updateChannelPlanControls();
            getAutomaticScramblingSwitch().setSelected(true);
            getScramblingCodeSpinner().getValueFactory().setValue(0);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(0);
            getIgnoreDataCallsSwitch().setSelected(false);
        }
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigTetrapol config;

        if(getItem().getDecodeConfiguration() instanceof DecodeConfigTetrapol tetrapol)
        {
            config = tetrapol;
        }
        else
        {
            config = new DecodeConfigTetrapol();
        }

        String band = getBandComboBox().getSelectionModel().getSelectedItem();
        config.setBand(band == null || BAND_AUTOMATIC.equals(band) ? null : Band.valueOf(band));
        config.setPolarity(getPolarityComboBox().getSelectionModel().getSelectedItem());
        int spacingIndex = getChannelSpacingComboBox().getSelectionModel().getSelectedIndex();
        config.setChannelSpacing(spacingIndex > 0 ? CHANNEL_SPACINGS[spacingIndex] : 0);
        Integer referenceChannelId = getReferenceChannelIdField().get();
        config.setReferenceChannelId(referenceChannelId != null ? referenceChannelId : 0);
        config.setReferenceFrequency(getReferenceFrequencyField().get());

        if(getAutomaticScramblingSwitch().isSelected())
        {
            config.setScramblingCode(DecodeConfigTetrapol.SCRAMBLING_CODE_AUTOMATIC);
        }
        else
        {
            Integer code = getScramblingCodeSpinner().getValue();
            config.setScramblingCode(code != null ? code : 0);
        }

        config.setTrafficChannelPoolSize(getTrafficChannelPoolSizeSpinner().getValue());
        config.setIgnoreDataCalls(getIgnoreDataCallsSwitch().isSelected());
        List<ChannelFrequency> channelMap = new ArrayList<>();

        for(ObservableChannelFrequency channelFrequency : getChannelMapTable().getItems())
        {
            channelMap.add(channelFrequency.getChannel());
        }

        config.setChannelMap(channelMap);
        getItem().setDecodeConfiguration(config);
    }

    @Override
    protected void setEventLogConfiguration(EventLogConfiguration config)
    {
        getEventLogConfigurationEditor().setItem(config);
    }

    @Override
    protected void saveEventLogConfiguration()
    {
        getEventLogConfigurationEditor().save();

        if(getEventLogConfigurationEditor().getItem().getLoggers().isEmpty())
        {
            getItem().setEventLogConfiguration(null);
        }
        else
        {
            getItem().setEventLogConfiguration(getEventLogConfigurationEditor().getItem());
        }
    }

    @Override
    protected void setAuxDecoderConfiguration(AuxDecodeConfiguration config)
    {
        //no-op
    }

    @Override
    protected void saveAuxDecoderConfiguration()
    {
        //no-op
    }

    @Override
    protected void setRecordConfiguration(RecordConfiguration config)
    {
        getRecordConfigurationEditor().setDisable(config == null);
        getRecordConfigurationEditor().setItem(config);
    }

    @Override
    protected void saveRecordConfiguration()
    {
        getRecordConfigurationEditor().save();
        getItem().setRecordConfiguration(getRecordConfigurationEditor().getItem());
    }

    @Override
    protected void setSourceConfiguration(SourceConfiguration config)
    {
        getSourceConfigurationEditor().setSourceConfiguration(config);
    }

    @Override
    protected void saveSourceConfiguration()
    {
        getSourceConfigurationEditor().save();
        getItem().setSourceConfiguration(getSourceConfigurationEditor().getSourceConfiguration());
    }
}
