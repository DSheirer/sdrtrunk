/*
 * *****************************************************************************
 * Copyright (C) 2014-2023 Dennis Sheirer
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
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.audio.TetraSpeechCodec;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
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
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.controlsfx.control.ToggleSwitch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * TETRA channel configuration editor
 */
public class TetraConfigurationEditor extends ChannelConfigurationEditor
{
    private final static Logger mLog = LoggerFactory.getLogger(TetraConfigurationEditor.class);
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private SourceConfigurationEditor mSourceConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private RecordConfigurationEditor mRecordConfigurationEditor;
    private ComboBox<TetraMode> mModeComboBox;
    private ComboBox<TetraSpeechCodec> mSpeechCodecComboBox;
    private Spinner<Integer> mTrafficChannelPoolSizeSpinner;
    private ToggleSwitch mIgnoreDataCallsToggle;
    private ToggleSwitch mIgnoreEncryptedCallsToggle;

    /**
     * Constructs an instance
     * @param playlistManager
     * @param settings
     */
    public TetraConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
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
        return DecoderType.TETRA;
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
            Label modeLabel = new Label("Mode");
            Label codecLabel = new Label("Speech Codec");
            HBox hBox = new HBox(10, modeLabel, getModeComboBox(), codecLabel, getSpeechCodecComboBox());
            hBox.setAlignment(Pos.CENTER_LEFT);

            Label poolSizeLabel = new Label("Max Traffic Channels");
            poolSizeLabel.setLabelFor(getTrafficChannelPoolSizeSpinner());
            Label ignoreLabel = new Label("Ignore:");
            HBox trafficBox = new HBox(10, poolSizeLabel, getTrafficChannelPoolSizeSpinner(), ignoreLabel,
                getIgnoreDataCallsToggle(), getIgnoreEncryptedCallsToggle());
            trafficBox.setAlignment(Pos.CENTER_LEFT);

            VBox vBox = new VBox(10, hBox, trafficBox);
            vBox.setPadding(new Insets(10));
            mDecoderPane = new TitledPane("Decoder: TETRA", vBox);
            mDecoderPane.setExpanded(true);
        }

        return mDecoderPane;
    }

    private ComboBox<TetraMode> getModeComboBox()
    {
        if(mModeComboBox == null)
        {
            mModeComboBox = new ComboBox<>();
            mModeComboBox.getItems().addAll(TetraMode.values());
            mModeComboBox.valueProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mModeComboBox;
    }

    private ComboBox<TetraSpeechCodec> getSpeechCodecComboBox()
    {
        if(mSpeechCodecComboBox == null)
        {
            mSpeechCodecComboBox = new ComboBox<>();
            mSpeechCodecComboBox.getItems().addAll(TetraSpeechCodec.values());
            mSpeechCodecComboBox.setTooltip(new Tooltip("Speech codec of the network.  TETRA ACELP is the " +
                "standard codec.  Audio requires JMBE library version 3.1.0 or later."));
            mSpeechCodecComboBox.valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mSpeechCodecComboBox;
    }

    /**
     * Maximum number of traffic carriers that a trunked channel follows at the same time
     */
    private Spinner<Integer> getTrafficChannelPoolSizeSpinner()
    {
        if(mTrafficChannelPoolSizeSpinner == null)
        {
            mTrafficChannelPoolSizeSpinner = new Spinner<>();
            mTrafficChannelPoolSizeSpinner.setDisable(true);
            mTrafficChannelPoolSizeSpinner.setTooltip(new Tooltip("Maximum number of traffic carriers that can be " +
                "followed at the same time.  Each traffic channel follows the calls on the four timeslots of a carrier."));
            mTrafficChannelPoolSizeSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            mTrafficChannelPoolSizeSpinner.setValueFactory(new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 50));
            mTrafficChannelPoolSizeSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mTrafficChannelPoolSizeSpinner;
    }

    private ToggleSwitch getIgnoreDataCallsToggle()
    {
        if(mIgnoreDataCallsToggle == null)
        {
            mIgnoreDataCallsToggle = new AccessibleToggleSwitch("Data Calls");
            mIgnoreDataCallsToggle.setAccessibleText("Ignore data calls");
            mIgnoreDataCallsToggle.setDisable(true);
            mIgnoreDataCallsToggle.selectedProperty().addListener((o, ov, nv) -> modifiedProperty().set(true));
        }

        return mIgnoreDataCallsToggle;
    }

    private ToggleSwitch getIgnoreEncryptedCallsToggle()
    {
        if(mIgnoreEncryptedCallsToggle == null)
        {
            mIgnoreEncryptedCallsToggle = new AccessibleToggleSwitch("Encrypted Calls");
            mIgnoreEncryptedCallsToggle.setAccessibleText("Ignore encrypted calls");
            mIgnoreEncryptedCallsToggle.setDisable(true);
            mIgnoreEncryptedCallsToggle.selectedProperty().addListener((o, ov, nv) -> modifiedProperty().set(true));
        }

        return mIgnoreEncryptedCallsToggle;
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

            mRecordPane.setContent(getRecordConfigurationEditor());
        }

        return mRecordPane;
    }

    private SourceConfigurationEditor getSourceConfigurationEditor()
    {
        if(mSourceConfigurationEditor == null)
        {
            mSourceConfigurationEditor = new FrequencyEditor(mTunerManager);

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
        if(config instanceof DecodeConfigTetra tetra)
        {
            getModeComboBox().setDisable(false);
            getModeComboBox().setValue(tetra.getMode());
            getSpeechCodecComboBox().setDisable(false);
            getSpeechCodecComboBox().setValue(tetra.getSpeechCodec());
            getTrafficChannelPoolSizeSpinner().setDisable(false);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(tetra.getTrafficChannelPoolSize());
            getIgnoreDataCallsToggle().setDisable(false);
            getIgnoreDataCallsToggle().setSelected(tetra.isIgnoreDataCalls());
            getIgnoreEncryptedCallsToggle().setDisable(false);
            getIgnoreEncryptedCallsToggle().setSelected(tetra.isIgnoreEncryptedCalls());
        }
        else
        {
            getModeComboBox().setDisable(true);
            getModeComboBox().setValue(TetraMode.TMO);
            getSpeechCodecComboBox().setDisable(true);
            getSpeechCodecComboBox().setValue(TetraSpeechCodec.ACELP);
            getTrafficChannelPoolSizeSpinner().setDisable(true);
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(0);
            getIgnoreDataCallsToggle().setDisable(true);
            getIgnoreDataCallsToggle().setSelected(false);
            getIgnoreEncryptedCallsToggle().setDisable(true);
            getIgnoreEncryptedCallsToggle().setSelected(false);
        }
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigTetra config = getItem().getDecodeConfiguration() instanceof DecodeConfigTetra tetra ?
            tetra : new DecodeConfigTetra();
        config.setMode(getModeComboBox().getValue());
        config.setSpeechCodec(getSpeechCodecComboBox().getValue());
        config.setTrafficChannelPoolSize(getTrafficChannelPoolSizeSpinner().getValue());
        config.setIgnoreDataCalls(getIgnoreDataCallsToggle().isSelected());
        config.setIgnoreEncryptedCalls(getIgnoreEncryptedCallsToggle().isSelected());
        getItem().setDecodeConfiguration(config);
    }

    @Override
    protected void setAuxDecoderConfiguration(AuxDecodeConfiguration config)
    {
        //Auxiliary decoders operate on demodulated audio, which TETRA doesn't produce
    }

    @Override
    protected void saveAuxDecoderConfiguration()
    {
        getItem().setAuxDecodeConfiguration(null);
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
