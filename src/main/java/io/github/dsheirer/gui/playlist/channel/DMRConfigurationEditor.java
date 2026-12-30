/*
 * *****************************************************************************
 * Copyright (C) 2014-2025 Dennis Sheirer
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
import io.github.dsheirer.gui.playlist.source.FrequencyEditor;
import io.github.dsheirer.gui.playlist.source.FrequencyField;
import io.github.dsheirer.gui.playlist.source.SourceConfigurationEditor;
import io.github.dsheirer.gui.table.TableColumnWidthMonitor;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.AccessCodeFilter;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dmr.channel.TimeslotFrequency;
import io.github.dsheirer.module.log.EventLogType;
import io.github.dsheirer.module.log.config.EventLogConfiguration;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.controlsfx.control.ToggleSwitch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * DMR channel configuration editor
 */
public class DMRConfigurationEditor extends ChannelConfigurationEditor
{
    private final static Logger mLog = LoggerFactory.getLogger(DMRConfigurationEditor.class);
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private SourceConfigurationEditor mSourceConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private RecordConfigurationEditor mRecordConfigurationEditor;
    private ToggleSwitch mIgnoreDataCallsButton;
    private ToggleSwitch mIgnoreCRCChecksumsButton;
    private ToggleSwitch mUseCompressedTalkgroupsToggle;
    private Spinner<Integer> mTrafficChannelPoolSizeSpinner;
    private TableView<TimeslotFrequency> mTimeslotFrequencyTable;
    private IntegerTextField mLogicalChannelNumberField;
    private FrequencyField mDownlinkFrequencyField;
    private Button mAddTimeslotFrequencyButton;
    private Button mDeleteTimeslotFrequencyButton;
    private Spinner<Integer> mChannelRotationDelaySpinner;
    private ToggleSwitch mJmbeAGCButton;
    private Slider mJmbeToneGainSlider;
    private ToggleSwitch mLegacyToneLevelsButton;
    private Slider mJmbeNoiseGainSlider;
    private AccessCodeFilterEditor mColorCodeFilterEditor;

    /**
     * Constructs an instance
     * @param playlistManager for playlists
     * @param tunerManager for tuners
     * @param settings for preferences
     */
    public DMRConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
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
        return DecoderType.DMR;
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
            mDecoderPane.setText("Decoder: DMR");
            mDecoderPane.setExpanded(true);

            GridPane gridPane = new GridPane();
            gridPane.setPadding(new Insets(10,10,10,10));
            gridPane.setHgap(10);
            gridPane.setVgap(10);

            int row = 0;

            Label poolSizeLabel = new Label("Max Traffic Channels");
            poolSizeLabel.setLabelFor(getTrafficChannelPoolSizeSpinner());
            GridPane.setHalignment(poolSizeLabel, HPos.RIGHT);
            GridPane.setConstraints(poolSizeLabel, 0, row);
            gridPane.getChildren().add(poolSizeLabel);

            GridPane.setConstraints(getTrafficChannelPoolSizeSpinner(), 1, row);
            gridPane.getChildren().add(getTrafficChannelPoolSizeSpinner());

            GridPane.setConstraints(getIgnoreDataCallsButton(), 2, row);
            gridPane.getChildren().add(getIgnoreDataCallsButton());

            Label ignoreDataLabel = new Label("Ignore Data Calls");
            ignoreDataLabel.setLabelFor(getIgnoreDataCallsButton());
            GridPane.setHalignment(ignoreDataLabel, HPos.LEFT);
            GridPane.setConstraints(ignoreDataLabel, 3, row);
            gridPane.getChildren().add(ignoreDataLabel);

            GridPane.setConstraints(getIgnoreCRCChecksumsButton(), 4, row);
            gridPane.getChildren().add(getIgnoreCRCChecksumsButton());

            Label ignoreCRCLabel = new Label("Ignore CRC Checksums (RAS)");
            ignoreCRCLabel.setLabelFor(getIgnoreCRCChecksumsButton());
            GridPane.setHalignment(ignoreCRCLabel, HPos.LEFT);
            GridPane.setConstraints(ignoreCRCLabel, 5, row);
            gridPane.getChildren().add(ignoreCRCLabel);

            GridPane.setConstraints(getUseCompressedTalkgroupsToggle(), 6, row);
            gridPane.getChildren().add(getUseCompressedTalkgroupsToggle());

            Label useCompressedTalkgroupsLabel = new Label("Use Compressed Talkgroups");
            useCompressedTalkgroupsLabel.setLabelFor(getUseCompressedTalkgroupsToggle());
            GridPane.setHalignment(useCompressedTalkgroupsLabel, HPos.LEFT);
            GridPane.setConstraints(useCompressedTalkgroupsLabel, 7, row);
            gridPane.getChildren().add(useCompressedTalkgroupsLabel);

            Label timeslotTableLabel = new Label("Logical Channel Number (LCN) to Frequency Map. Required for: Connect Plus and Tier-III systems that don't use absolute frequencies.  LSN = Logical Slot Number");
            GridPane.setHalignment(timeslotTableLabel, HPos.LEFT);
            GridPane.setConstraints(timeslotTableLabel, 0, ++row, 6, 1);
            gridPane.getChildren().add(timeslotTableLabel);

            GridPane.setConstraints(getTimeslotTable(), 0, ++row, 6, 3);
            gridPane.getChildren().add(getTimeslotTable());

            VBox buttonsBox = new VBox();
            buttonsBox.setAlignment(Pos.CENTER);
            buttonsBox.setSpacing(10);
            buttonsBox.getChildren().addAll(getAddTimeslotFrequencyButton(), getDeleteTimeslotFrequencyButton());

            GridPane.setConstraints(buttonsBox, 6, row, 1, 3);
            gridPane.getChildren().addAll(buttonsBox);

            row += 3;

            HBox editorBox = new HBox();
            editorBox.setAlignment(Pos.CENTER_LEFT);
            editorBox.setSpacing(5);

            Label lcnLabel = new Label("LCN");
            lcnLabel.setLabelFor(getLogicalChannelNumberField());
            editorBox.getChildren().addAll(lcnLabel, getLogicalChannelNumberField());

            Label downlinkLabel = new Label("Frequency (MHz)");
            downlinkLabel.setLabelFor(getDownlinkFrequencyField());
            downlinkLabel.setPadding(new Insets(0,0,0,5));
            editorBox.getChildren().addAll(downlinkLabel,getDownlinkFrequencyField());

            GridPane.setConstraints(editorBox, 0, row, 4, 1);
            gridPane.getChildren().add(editorBox);

            row++;
            GridPane.setConstraints(getColorCodeFilterEditor(), 0, row, 8, 1);
            gridPane.getChildren().add(getColorCodeFilterEditor());

            row++;
            addAudioControls(gridPane, row, "AMBE Audio", getJmbeNoiseGainSlider(), getJmbeAGCButton(),
                getJmbeToneGainSlider(), getLegacyToneLevelsButton());

            mDecoderPane.setContent(gridPane);
        }

        return mDecoderPane;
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

            Label notice = new Label("Note: use aliases to control call audio recording");
            notice.setPadding(new Insets(10, 10, 0, 10));

            VBox vBox = new VBox();
            vBox.getChildren().addAll(getRecordConfigurationEditor(), notice);

            mRecordPane.setContent(vBox);
        }

        return mRecordPane;
    }

    private SourceConfigurationEditor getSourceConfigurationEditor()
    {
        if(mSourceConfigurationEditor == null)
        {
            mSourceConfigurationEditor = new FrequencyEditor(mTunerManager,
                DecodeConfigDMR.CHANNEL_ROTATION_DELAY_MINIMUM_MS,
                DecodeConfigDMR.CHANNEL_ROTATION_DELAY_MAXIMUM_MS,
                DecodeConfigDMR.CHANNEL_ROTATION_DELAY_DEFAULT_MS);

            //Add a listener so that we can push change notifications up to this editor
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
            types.add(EventLogType.TRAFFIC_CALL_EVENT);
            types.add(EventLogType.TRAFFIC_DECODED_MESSAGE);

            mEventLogConfigurationEditor = new EventLogConfigurationEditor(types);
            mEventLogConfigurationEditor.setPadding(new Insets(5,5,5,5));
            mEventLogConfigurationEditor.modifiedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mEventLogConfigurationEditor;
    }

    private TableView<TimeslotFrequency> getTimeslotTable()
    {
        if(mTimeslotFrequencyTable == null)
        {
            mTimeslotFrequencyTable = new TableView<>(FXCollections.observableArrayList(TimeslotFrequency.extractor()));
            mTimeslotFrequencyTable.setAccessibleText("Logical channel number (LCN) to frequency map");
            mTimeslotFrequencyTable.setPrefHeight(100.0);

            TableColumn<TimeslotFrequency,Number> numberColumn = new TableColumn("LCN");
            numberColumn.setPrefWidth(75);
            numberColumn.setCellValueFactory(cellData -> cellData.getValue().getNumberProperty());
            mTimeslotFrequencyTable.getColumns().addAll(numberColumn);
            mTimeslotFrequencyTable.getSortOrder().add(numberColumn);

            TableColumn<TimeslotFrequency,Number> downlinkColumn = new TableColumn("Frequency (MHz)");
            downlinkColumn.setCellValueFactory(cellData -> cellData.getValue().getDownlinkMHz());
            downlinkColumn.setPrefWidth(150);
            mTimeslotFrequencyTable.getColumns().addAll(downlinkColumn);

            TableColumn<TimeslotFrequency,String> lsnColumn = new TableColumn("IDs (TS1/TS2)");
            lsnColumn.setPrefWidth(225);
            lsnColumn.setCellValueFactory(new PropertyValueFactory<>("description"));
            mTimeslotFrequencyTable.getColumns().addAll(lsnColumn);
            TableColumnWidthMonitor.monitor(mTimeslotFrequencyTable, "playlist.channel.dmr");


            mTimeslotFrequencyTable.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> setTimeslot(newValue));
        }

        return mTimeslotFrequencyTable;
    }

    /**
     * Sets the specified timeslot frequency into the editor
     */
    private void setTimeslot(TimeslotFrequency timeslot)
    {
        //Preserve the current modified flag state since setting values in the editor will change it.
        boolean modified = modifiedProperty().get();

        getLogicalChannelNumberField().setDisable(timeslot == null);
        getDownlinkFrequencyField().setDisable(timeslot == null);
//        getUplinkFrequencyField().setDisable(timeslot == null);
        getDeleteTimeslotFrequencyButton().setDisable(timeslot == null);

        if(timeslot != null)
        {
            getLogicalChannelNumberField().set(timeslot.getNumber());
            getDownlinkFrequencyField().set(timeslot.getDownlinkFrequency());
//            getUplinkFrequencyField().set(timeslot.getUplinkFrequency());
        }
        else
        {
            getLogicalChannelNumberField().set(0);
            getDownlinkFrequencyField().set(0);
//            getUplinkFrequencyField().set(0);
        }

        modifiedProperty().set(modified);
    }

    private Button getAddTimeslotFrequencyButton()
    {
        if(mAddTimeslotFrequencyButton == null)
        {
            mAddTimeslotFrequencyButton = new Button("Add");
            mAddTimeslotFrequencyButton.setAccessibleText("Add LCN frequency");
            mAddTimeslotFrequencyButton.setMaxWidth(Double.MAX_VALUE);
            mAddTimeslotFrequencyButton.setOnAction(event -> addTimeslot());
        }

        return mAddTimeslotFrequencyButton;
    }

    /**
     * Adds a new timeslot frequency value and makes a best guess of the next sequential LSN number
     */
    private void addTimeslot()
    {
        int lsn = 1;

        while(hasLSN(lsn) && lsn <= 64) //64 is an arbitrary value to keep it from going too high
        {
            lsn++;
        }

        TimeslotFrequency timeslotFrequency = new TimeslotFrequency();
        timeslotFrequency.setNumber(lsn);
        getTimeslotTable().getItems().add(timeslotFrequency);
        getTimeslotTable().scrollTo(timeslotFrequency);
        getTimeslotTable().getSelectionModel().select(timeslotFrequency);
        modifiedProperty().set(true);
    }

    /**
     * Searches the current timeslot frequency list to determine if the specified lsn is already listed
     */
    private boolean hasLSN(int lsn)
    {
        for(TimeslotFrequency timeslotFrequency: getTimeslotTable().getItems())
        {
            if(timeslotFrequency.getNumber() == lsn)
            {
                return true;
            }
        }

        return false;
    }

    private Button getDeleteTimeslotFrequencyButton()
    {
        if(mDeleteTimeslotFrequencyButton == null)
        {
            mDeleteTimeslotFrequencyButton = new Button("Delete");
            mDeleteTimeslotFrequencyButton.setAccessibleText("Delete LCN frequency");
            mDeleteTimeslotFrequencyButton.setDisable(true);
            mDeleteTimeslotFrequencyButton.setMaxWidth(Double.MAX_VALUE);
            mDeleteTimeslotFrequencyButton.setOnAction(new EventHandler<ActionEvent>()
            {
                @Override
                public void handle(ActionEvent event)
                {
                    TimeslotFrequency selected = getTimeslotTable().getSelectionModel().getSelectedItem();

                    if(selected != null)
                    {
                        getTimeslotTable().getItems().remove(selected);
                        modifiedProperty().set(true);
                    }
                }
            });
        }

        return mDeleteTimeslotFrequencyButton;
    }

    private IntegerTextField getLogicalChannelNumberField()
    {
        if(mLogicalChannelNumberField == null)
        {
            mLogicalChannelNumberField = new IntegerTextField();
            mLogicalChannelNumberField.setDisable(true);
            mLogicalChannelNumberField.setPrefWidth(65);
            mLogicalChannelNumberField.textProperty().addListener((observable, oldValue, newValue) -> {
                TimeslotFrequency selected = getTimeslotTable().getSelectionModel().getSelectedItem();

                if(selected != null)
                {
                    Integer value = mLogicalChannelNumberField.get();

                    if(value != null)
                    {
                        selected.setNumber(value);
                    }
                }

                modifiedProperty().set(true);
            });
        }

        return mLogicalChannelNumberField;
    }

    private FrequencyField getDownlinkFrequencyField()
    {
        if(mDownlinkFrequencyField == null)
        {
            mDownlinkFrequencyField = new FrequencyField();
            mDownlinkFrequencyField.setDisable(true);
            mDownlinkFrequencyField.textProperty().addListener(new ChangeListener<String>()
            {
                @Override
                public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue)
                {
                    TimeslotFrequency selected = getTimeslotTable().getSelectionModel().getSelectedItem();

                    if(selected != null)
                    {
                        selected.setDownlinkFrequency(mDownlinkFrequencyField.get());
                    }

                    modifiedProperty().set(true);
                }
            });
        }

        return mDownlinkFrequencyField;
    }

//    private FrequencyField getUplinkFrequencyField()
//    {
//        if(mUplinkFrequencyField == null)
//        {
//            mUplinkFrequencyField = new FrequencyField();
//            mUplinkFrequencyField.setDisable(true);
//            mUplinkFrequencyField.textProperty().addListener(new ChangeListener<String>()
//            {
//                @Override
//                public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue)
//                {
//                    TimeslotFrequency selected = getTimeslotTable().getSelectionModel().getSelectedItem();
//
//                    if(selected != null)
//                    {
//                        selected.setUplinkFrequency(mUplinkFrequencyField.get());
//                        int lsn = selected.getNumber();
//                        selected.setNumber(-1);
//                        selected.setNumber(lsn);
//                    }
//
//                    modifiedProperty().set(true);
//                }
//            });
//        }
//
//        return mUplinkFrequencyField;
//    }

    private AccessCodeFilterEditor getColorCodeFilterEditor()
    {
        if(mColorCodeFilterEditor == null)
        {
            mColorCodeFilterEditor = new AccessCodeFilterEditor("Color Code", DecodeConfigDMR.COLOR_CODE_MAXIMUM, 1,
                false, AccessCodeFilter.Format.DECIMAL, modifiedProperty());
        }

        return mColorCodeFilterEditor;
    }

    private ToggleSwitch getIgnoreDataCallsButton()
    {
        if(mIgnoreDataCallsButton == null)
        {
            mIgnoreDataCallsButton = new AccessibleToggleSwitch();
            mIgnoreDataCallsButton.setDisable(true);
            mIgnoreDataCallsButton.selectedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mIgnoreDataCallsButton;
    }

    private ToggleSwitch getIgnoreCRCChecksumsButton()
    {
        if(mIgnoreCRCChecksumsButton == null)
        {
            mIgnoreCRCChecksumsButton = new AccessibleToggleSwitch();
            mIgnoreCRCChecksumsButton.setDisable(true);
            mIgnoreCRCChecksumsButton.selectedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mIgnoreCRCChecksumsButton;
    }

    /**
     * Use compressed talkgroups toggle switch.  Let's the user select to turn on compressed talkgroups for Hytera
     * Tier-III systems.
     * @return toggle.
     */
    private ToggleSwitch getUseCompressedTalkgroupsToggle()
    {
        if(mUseCompressedTalkgroupsToggle == null)
        {
            mUseCompressedTalkgroupsToggle = new AccessibleToggleSwitch();
            mUseCompressedTalkgroupsToggle.setTooltip(new Tooltip("Use Compressed Talkgroups.  This is only for Hytera Tier-III Trunked Systems"));
            mUseCompressedTalkgroupsToggle.setDisable(true);
            mUseCompressedTalkgroupsToggle.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mUseCompressedTalkgroupsToggle;
    }

    private Spinner<Integer> getTrafficChannelPoolSizeSpinner()
    {
        if(mTrafficChannelPoolSizeSpinner == null)
        {
            mTrafficChannelPoolSizeSpinner = new Spinner();
            mTrafficChannelPoolSizeSpinner.setDisable(true);
            mTrafficChannelPoolSizeSpinner.setTooltip(
                new Tooltip("Maximum number of traffic channels that can be created by the decoder"));
            mTrafficChannelPoolSizeSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 50);
            mTrafficChannelPoolSizeSpinner.setValueFactory(svf);
            mTrafficChannelPoolSizeSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mTrafficChannelPoolSizeSpinner;
    }

    public ToggleSwitch getJmbeAGCButton()
    {
        if(mJmbeAGCButton == null)
        {
            mJmbeAGCButton = new AccessibleToggleSwitch();
            mJmbeAGCButton.setTooltip(new Tooltip("Automatic Gain Control to automatically adjust call audio volume"));
            mJmbeAGCButton.setDisable(true);
            mJmbeAGCButton.selectedProperty().addListener((o, old, n) -> modifiedProperty().set(true));
        }

        return mJmbeAGCButton;
    }

    private ToggleSwitch getLegacyToneLevelsButton()
    {
        if(mLegacyToneLevelsButton == null)
        {
            mLegacyToneLevelsButton = new AccessibleToggleSwitch();
            mLegacyToneLevelsButton.setTooltip(new Tooltip(
                "Restore JMBE 1.x AMBE tone levels. Requires a supporting JMBE library; " +
                "stock libraries ignore this option. Tone Volume still adjusts the selected level."));
            mLegacyToneLevelsButton.setDisable(true);
            mLegacyToneLevelsButton.selectedProperty().addListener(
                (o, oldValue, newValue) -> modifiedProperty().set(true));
        }
        return mLegacyToneLevelsButton;
    }

    public Slider getJmbeToneGainSlider()
    {
        if(mJmbeToneGainSlider == null)
        {
            mJmbeToneGainSlider = new Slider(0.0, 1.0, 1.0);
            mJmbeToneGainSlider.setTooltip(new Tooltip("Tone generation volume: 0.0 (no tones) to 1.0 (default)"));
            mJmbeToneGainSlider.setDisable(true);
            mJmbeToneGainSlider.valueProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mJmbeToneGainSlider;
    }

    public Slider getJmbeNoiseGainSlider()
    {
        if(mJmbeNoiseGainSlider == null)
        {
            mJmbeNoiseGainSlider = new Slider(0.0, 1.0, 1.0);
            mJmbeNoiseGainSlider.setTooltip(new Tooltip("Comfort noise insertion volume: 0.0 (no noise) to 1.0 (default)"));
            mJmbeNoiseGainSlider.setDisable(true);
            mJmbeNoiseGainSlider.valueProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mJmbeNoiseGainSlider;
    }

    /**
     * Channel rotation monitor delay value.  This dictates how long the decoder will remain on each frequency before
     * rotating to the next frequency in the list
     * @return spinner
     */
    private Spinner<Integer> getChannelRotationDelaySpinner()
    {
        if(mChannelRotationDelaySpinner == null)
        {
            mChannelRotationDelaySpinner = new Spinner();
            mChannelRotationDelaySpinner.setDisable(true);
            mChannelRotationDelaySpinner.setTooltip(
                new Tooltip("Delay on each frequency before rotating to next when seeking to next active channel frequency"));
            mChannelRotationDelaySpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(200, 2000, 200, 50);
            mChannelRotationDelaySpinner.setValueFactory(svf);
            mChannelRotationDelaySpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mChannelRotationDelaySpinner;
    }

    private RecordConfigurationEditor getRecordConfigurationEditor()
    {
        if(mRecordConfigurationEditor == null)
        {
            List<RecorderType> types = new ArrayList<>();
            types.add(RecorderType.BASEBAND);
            types.add(RecorderType.DEMODULATED_BIT_STREAM);
            types.add(RecorderType.MBE_CALL_SEQUENCE);
            types.add(RecorderType.TRAFFIC_BASEBAND);
            types.add(RecorderType.TRAFFIC_DEMODULATED_BIT_STREAM);
            types.add(RecorderType.TRAFFIC_MBE_CALL_SEQUENCE);
            mRecordConfigurationEditor = new RecordConfigurationEditor(types);
            mRecordConfigurationEditor.setDisable(true);
            mRecordConfigurationEditor.modifiedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mRecordConfigurationEditor;
    }

    @Override
    protected void setDecoderConfiguration(DecodeConfiguration config)
    {
        boolean disable = config == null;
        getIgnoreCRCChecksumsButton().setDisable(disable);
        getIgnoreDataCallsButton().setDisable(disable);
        getUseCompressedTalkgroupsToggle().setDisable(disable);
        getTrafficChannelPoolSizeSpinner().setDisable(disable);
        getTimeslotTable().getItems().clear();
        getTimeslotTable().setDisable(disable);
        getAddTimeslotFrequencyButton().setDisable(disable);
        getDeleteTimeslotFrequencyButton().setDisable(true);
        getLogicalChannelNumberField().set(0);
        getLogicalChannelNumberField().setDisable(true);
        getDownlinkFrequencyField().set(0);
        getDownlinkFrequencyField().setDisable(true);
        getChannelRotationDelaySpinner().setDisable(disable);
        getJmbeAGCButton().setDisable(disable);
        getJmbeNoiseGainSlider().setDisable(disable);
        getJmbeToneGainSlider().setDisable(disable);
        getLegacyToneLevelsButton().setDisable(disable);
        getColorCodeFilterEditor().setEditorDisabled(disable);

        if(config instanceof DecodeConfigDMR)
        {
            DecodeConfigDMR decodeConfig = (DecodeConfigDMR)config;
            getColorCodeFilterEditor().setFilter(decodeConfig.getColorCodeFilter());

            getIgnoreDataCallsButton().setSelected(decodeConfig.getIgnoreDataCalls());
            getIgnoreCRCChecksumsButton().setSelected(decodeConfig.getIgnoreCRCChecksums());
            getUseCompressedTalkgroupsToggle().setSelected(decodeConfig.isUseCompressedTalkgroups());
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(decodeConfig.getTrafficChannelPoolSize());

            for(TimeslotFrequency timeslotFrequency: decodeConfig.getTimeslotMap())
            {
                getTimeslotTable().getItems().add(timeslotFrequency.copy());
            }

            getJmbeAGCButton().setSelected(decodeConfig.isAGC());
            getJmbeNoiseGainSlider().setValue(decodeConfig.getComfortNoiseGain());
            getJmbeToneGainSlider().setValue(decodeConfig.getToneGain());
            getLegacyToneLevelsButton().setSelected(decodeConfig.isLegacyToneLevels());
        }
        else
        {
            getIgnoreCRCChecksumsButton().setSelected(false);
            getIgnoreDataCallsButton().setSelected(false);
            getUseCompressedTalkgroupsToggle().setSelected(false);
            getColorCodeFilterEditor().setFilter(null);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(0);
            getChannelRotationDelaySpinner().getValueFactory().setValue(200);
            getJmbeAGCButton().setSelected(false);
            getJmbeNoiseGainSlider().setValue(0);
            getJmbeToneGainSlider().setValue(0);
            getLegacyToneLevelsButton().setSelected(false);
        }
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigDMR config;

        if(getItem().getDecodeConfiguration() instanceof DecodeConfigDMR)
        {
            config = (DecodeConfigDMR)getItem().getDecodeConfiguration();
        }
        else
        {
            config = new DecodeConfigDMR();
        }

        config.setIgnoreCRCChecksums(getIgnoreCRCChecksumsButton().isSelected());
        config.setIgnoreDataCalls(getIgnoreDataCallsButton().isSelected());
        config.setTrafficChannelPoolSize(getTrafficChannelPoolSizeSpinner().getValue());
        config.setUseCompressedTalkgroups(getUseCompressedTalkgroupsToggle().isSelected());
        config.setTimeslotMap(new ArrayList<>(getTimeslotTable().getItems()));
        config.setAGC(getJmbeAGCButton().selectedProperty().getValue());
        config.setComfortNoiseGain((float)getJmbeNoiseGainSlider().getValue());
        config.setToneGain((float)getJmbeToneGainSlider().getValue());
        config.setLegacyToneLevels(getLegacyToneLevelsButton().isSelected());
        config.setColorCodeFilter(getColorCodeFilterEditor().getFilter());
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
        RecordConfiguration config = getRecordConfigurationEditor().getItem();
        getItem().setRecordConfiguration(config);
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
        SourceConfiguration sourceConfiguration = getSourceConfigurationEditor().getSourceConfiguration();
        getItem().setSourceConfiguration(sourceConfiguration);
    }
}
