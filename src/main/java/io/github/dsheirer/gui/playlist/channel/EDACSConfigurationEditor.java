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
import io.github.dsheirer.gui.playlist.eventlog.EventLogConfigurationEditor;
import io.github.dsheirer.gui.playlist.record.RecordConfigurationEditor;
import io.github.dsheirer.gui.playlist.source.FrequencyEditor;
import io.github.dsheirer.gui.playlist.source.SourceConfigurationEditor;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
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
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import org.controlsfx.control.ToggleSwitch;

/**
 * EDACS channel configuration editor
 */
public class EDACSConfigurationEditor extends ChannelConfigurationEditor
{
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private SourceConfigurationEditor mSourceConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private RecordConfigurationEditor mRecordConfigurationEditor;
    private TextArea mLcnFrequencyEditor;
    private Label mLcnFrequencyProblemLabel;
    private ComboBox<VoiceMode> mVoiceModeComboBox;
    private ComboBox<Addressing> mAddressingComboBox;
    private ComboBox<SignalRate> mSignalRateComboBox;
    private Spinner<Integer> mTrafficChannelPoolSizeSpinner;
    private TextField mVoiceMarkerTextField;
    private ToggleSwitch mEskButton;

    public EDACSConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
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
        return DecoderType.EDACS;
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
            mDecoderPane.setText("Decoder: EDACS");
            mDecoderPane.setExpanded(false);

            VBox vbox = new VBox(5);
            vbox.setPadding(new Insets(10, 10, 10, 10));

            Label label = new Label("LCN Frequencies (one per line, LCN 1 first, in Hz or as MHz with a decimal " +
                "point; an empty line is an LCN that is not used):");
            label.setWrapText(true);
            vbox.getChildren().add(label);

            mLcnFrequencyProblemLabel = new Label();
            mLcnFrequencyProblemLabel.setWrapText(true);
            mLcnFrequencyProblemLabel.setStyle("-fx-text-fill: red;");
            mLcnFrequencyProblemLabel.setVisible(false);
            mLcnFrequencyProblemLabel.setManaged(false);

            mLcnFrequencyEditor = new TextArea();
            mLcnFrequencyEditor.setPrefRowCount(12);
            mLcnFrequencyEditor.setPrefColumnCount(20);
            mLcnFrequencyEditor.setPromptText("851175000\n851225000\n851425000\n...");
            mLcnFrequencyEditor.textProperty().addListener((obs, old, val) ->
            {
                modifiedProperty().set(true);
                updateLcnFrequencyProblems();
            });
            vbox.getChildren().add(mLcnFrequencyEditor);
            vbox.getChildren().add(mLcnFrequencyProblemLabel);

            GridPane voiceGrid = new GridPane();
            voiceGrid.setHgap(10);
            voiceGrid.setVgap(5);
            voiceGrid.setPadding(new Insets(8, 0, 0, 0));

            Label voiceModeLabel = new Label("Voice Mode");
            GridPane.setHalignment(voiceModeLabel, HPos.RIGHT);
            GridPane.setConstraints(voiceModeLabel, 0, 0);
            voiceGrid.getChildren().add(voiceModeLabel);

            GridPane.setConstraints(getVoiceModeComboBox(), 1, 0);
            voiceGrid.getChildren().add(getVoiceModeComboBox());

            Label poolSizeLabel = new Label("Traffic Channels");
            GridPane.setHalignment(poolSizeLabel, HPos.RIGHT);
            GridPane.setConstraints(poolSizeLabel, 0, 1);
            voiceGrid.getChildren().add(poolSizeLabel);

            GridPane.setConstraints(getTrafficChannelPoolSizeSpinner(), 1, 1);
            voiceGrid.getChildren().add(getTrafficChannelPoolSizeSpinner());

            Label voiceMarkerLabel = new Label("ProVoice Voice Marker (hex)");
            GridPane.setHalignment(voiceMarkerLabel, HPos.RIGHT);
            GridPane.setConstraints(voiceMarkerLabel, 0, 2);
            voiceGrid.getChildren().add(voiceMarkerLabel);

            GridPane.setConstraints(getVoiceMarkerTextField(), 1, 2);
            voiceGrid.getChildren().add(getVoiceMarkerTextField());

            Label eskLabel = new Label("ESK");
            GridPane.setHalignment(eskLabel, HPos.RIGHT);
            GridPane.setConstraints(eskLabel, 0, 3);
            voiceGrid.getChildren().add(eskLabel);

            GridPane.setConstraints(getEskButton(), 1, 3);
            voiceGrid.getChildren().add(getEskButton());

            Label addressingLabel = new Label("Addressing");
            GridPane.setHalignment(addressingLabel, HPos.RIGHT);
            GridPane.setConstraints(addressingLabel, 0, 4);
            voiceGrid.getChildren().add(addressingLabel);

            GridPane.setConstraints(getAddressingComboBox(), 1, 4);
            voiceGrid.getChildren().add(getAddressingComboBox());

            Label signalRateLabel = new Label("Control Channel");
            GridPane.setHalignment(signalRateLabel, HPos.RIGHT);
            GridPane.setConstraints(signalRateLabel, 0, 5);
            voiceGrid.getChildren().add(signalRateLabel);

            GridPane.setConstraints(getSignalRateComboBox(), 1, 5);
            voiceGrid.getChildren().add(getSignalRateComboBox());

            vbox.getChildren().add(voiceGrid);

            Label scopeLabel = new Label("Addressing and control channel rate can't be detected, so set them for the " +
                "system. EDACS SCAT systems are not supported.");
            scopeLabel.setWrapText(true);
            scopeLabel.setPadding(new Insets(8, 0, 0, 0));
            vbox.getChildren().add(scopeLabel);

            mDecoderPane.setContent(vbox);
        }

        return mDecoderPane;
    }

    /**
     * The LCN frequency list as it is stored: each line is one LCN, and an empty line is an LCN without a frequency.
     */
    private String getLcnFrequencies()
    {
        return mLcnFrequencyEditor.getText().stripTrailing().replaceAll("\\r?\\n", ",").replaceAll("\\s", "");
    }

    /**
     * Shows which lines of the LCN frequency list are not a frequency, if any.
     */
    private void updateLcnFrequencyProblems()
    {
        List<String> problems = DecodeConfigEDACS.getLcnFrequencyProblems(getLcnFrequencies());
        mLcnFrequencyProblemLabel.setText(String.join("\n", problems));
        mLcnFrequencyProblemLabel.setVisible(!problems.isEmpty());
        mLcnFrequencyProblemLabel.setManaged(!problems.isEmpty());
    }

    private ComboBox<VoiceMode> getVoiceModeComboBox()
    {
        if(mVoiceModeComboBox == null)
        {
            mVoiceModeComboBox = new ComboBox<>();
            mVoiceModeComboBox.getItems().addAll(VoiceMode.values());
            mVoiceModeComboBox.getSelectionModel().select(DecodeConfigEDACS.VOICE_MODE_DEFAULT);
            mVoiceModeComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mVoiceModeComboBox;
    }

    private ComboBox<Addressing> getAddressingComboBox()
    {
        if(mAddressingComboBox == null)
        {
            mAddressingComboBox = new ComboBox<>();
            mAddressingComboBox.getItems().addAll(Addressing.values());
            mAddressingComboBox.getSelectionModel().select(Addressing.EXTENDED);
            mAddressingComboBox.setTooltip(new Tooltip("Standard and Networked systems use agency-fleet-subfleet (AFS) talkgroups"));
            mAddressingComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mAddressingComboBox;
    }

    private ComboBox<SignalRate> getSignalRateComboBox()
    {
        if(mSignalRateComboBox == null)
        {
            mSignalRateComboBox = new ComboBox<>();
            mSignalRateComboBox.getItems().addAll(SignalRate.values());
            mSignalRateComboBox.getSelectionModel().select(SignalRate.WIDEBAND);
            mSignalRateComboBox.setTooltip(new Tooltip("Data rate of the control channel"));
            mSignalRateComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mSignalRateComboBox;
    }

    private TextField getVoiceMarkerTextField()
    {
        if(mVoiceMarkerTextField == null)
        {
            mVoiceMarkerTextField = new TextField();
            mVoiceMarkerTextField.setPrefColumnCount(4);
            mVoiceMarkerTextField.setPromptText("none");
            mVoiceMarkerTextField.setTooltip(new Tooltip("Marker value (4 hex digits) of this system's ProVoice voice " +
                "frames. Frames without it are not played. Leave empty to play every frame."));
            mVoiceMarkerTextField.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().matches("[0-9a-fA-F]{0,4}") ? change : null));
            mVoiceMarkerTextField.textProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mVoiceMarkerTextField;
    }

    private ToggleSwitch getEskButton()
    {
        if(mEskButton == null)
        {
            mEskButton = new AccessibleToggleSwitch();
            mEskButton.setTooltip(new Tooltip("Turn on for a system that uses EDACS Security Key (ESK)"));
            mEskButton.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mEskButton;
    }

    private Spinner<Integer> getTrafficChannelPoolSizeSpinner()
    {
        if(mTrafficChannelPoolSizeSpinner == null)
        {
            mTrafficChannelPoolSizeSpinner = new Spinner<>();
            mTrafficChannelPoolSizeSpinner.setTooltip(new Tooltip("Maximum number of traffic channels that can be created by the decoder"));
            mTrafficChannelPoolSizeSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(0,
                    DecodeConfigEDACS.TRAFFIC_CHANNEL_LIMIT_DEFAULT, DecodeConfigEDACS.TRAFFIC_CHANNEL_LIMIT_DEFAULT_EDACS);
            mTrafficChannelPoolSizeSpinner.setValueFactory(svf);
            mTrafficChannelPoolSizeSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mTrafficChannelPoolSizeSpinner;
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
                DecodeConfigEDACS.CHANNEL_ROTATION_DELAY_MINIMUM_MS,
                DecodeConfigEDACS.CHANNEL_ROTATION_DELAY_MAXIMUM_MS,
                DecodeConfigEDACS.CHANNEL_ROTATION_DELAY_DEFAULT_MS);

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

    private RecordConfigurationEditor getRecordConfigurationEditor()
    {
        if(mRecordConfigurationEditor == null)
        {
            List<RecorderType> types = new ArrayList<>();
            types.add(RecorderType.BASEBAND);
            types.add(RecorderType.DEMODULATED_BIT_STREAM);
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
        mLcnFrequencyEditor.setDisable(config == null);
        getVoiceModeComboBox().setDisable(config == null);
        getTrafficChannelPoolSizeSpinner().setDisable(config == null);
        getVoiceMarkerTextField().setDisable(config == null);
        getEskButton().setDisable(config == null);
        getAddressingComboBox().setDisable(config == null);
        getSignalRateComboBox().setDisable(config == null);

        if(config instanceof DecodeConfigEDACS decodeConfigEDACS)
        {
            getVoiceMarkerTextField().setText(decodeConfigEDACS.getProVoiceVoiceMarker());
            String freqs = decodeConfigEDACS.getLcnFrequencies();
            mLcnFrequencyEditor.setText(freqs != null ? freqs.replace(",", "\n") : "");
            getVoiceModeComboBox().getSelectionModel().select(decodeConfigEDACS.getVoiceMode());
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(decodeConfigEDACS.getTrafficChannelPoolSize());
            getEskButton().setSelected(decodeConfigEDACS.isEsk());
            getAddressingComboBox().getSelectionModel().select(decodeConfigEDACS.getAddressing());
            getSignalRateComboBox().getSelectionModel().select(decodeConfigEDACS.getSignalRate());
        }
        else
        {
            mLcnFrequencyEditor.setText("");
            getVoiceMarkerTextField().setText(DecodeConfigEDACS.PROVOICE_VOICE_MARKER_DEFAULT);
            getVoiceModeComboBox().getSelectionModel().select(DecodeConfigEDACS.VOICE_MODE_DEFAULT);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(DecodeConfigEDACS.TRAFFIC_CHANNEL_LIMIT_DEFAULT_EDACS);
            getEskButton().setSelected(false);
            getAddressingComboBox().getSelectionModel().select(Addressing.EXTENDED);
            getSignalRateComboBox().getSelectionModel().select(SignalRate.WIDEBAND);
        }
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigEDACS config;

        if(getItem().getDecodeConfiguration() instanceof DecodeConfigEDACS)
        {
            config = (DecodeConfigEDACS)getItem().getDecodeConfiguration();
        }
        else
        {
            config = new DecodeConfigEDACS();
        }

        config.setLcnFrequencies(getLcnFrequencies());
        config.setVoiceMode(getVoiceModeComboBox().getSelectionModel().getSelectedItem());
        config.setTrafficChannelPoolSize(getTrafficChannelPoolSizeSpinner().getValue());
        config.setProVoiceVoiceMarker(getVoiceMarkerTextField().getText());
        config.setEsk(getEskButton().isSelected());
        config.setAddressing(getAddressingComboBox().getSelectionModel().getSelectedItem());
        config.setSignalRate(getSignalRateComboBox().getSelectionModel().getSelectedItem());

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
