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

import io.github.dsheirer.gui.playlist.eventlog.EventLogConfigurationEditor;
import io.github.dsheirer.gui.playlist.record.RecordConfigurationEditor;
import io.github.dsheirer.gui.playlist.source.FrequencyEditor;
import io.github.dsheirer.gui.playlist.source.SourceConfigurationEditor;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.moto.DecodeConfigMotorolaTypeII;
import io.github.dsheirer.module.decode.moto.type.AnalogDeemphasis;
import io.github.dsheirer.module.decode.moto.type.NoiseReduction;
import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.module.log.EventLogType;
import io.github.dsheirer.module.log.config.EventLogConfiguration;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

/**
 * Motorola Type II trunking channel configuration editor
 */
public class MotorolaTypeIIConfigurationEditor extends ChannelConfigurationEditor
{
    //A decimal number that is not negative, with up to 4 digits before the decimal point and up to 6 after it
    private static final String DECIMAL_PATTERN = "(\\d{1,4}(\\.\\d{0,6})?)?";
    //A channel number, 0 to 999
    private static final String CHANNEL_NUMBER_PATTERN = "\\d{0,3}";
    //The decimal point of the root locale, which is what the pattern above and Double.parseDouble() accept
    private final DecimalFormat mDecimalFormat = new DecimalFormat("0.######",
        DecimalFormatSymbols.getInstance(Locale.ROOT));
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private SourceConfigurationEditor mSourceConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private RecordConfigurationEditor mRecordConfigurationEditor;
    private ComboBox<BandplanType> mBandplanComboBox;
    private TextField mObtBaseFrequencyField;
    private TextField mObtSpacingField;
    private TextField mObtOffsetField;
    private Label mObtBaseFrequencyLabel;
    private Label mObtSpacingLabel;
    private Label mObtOffsetLabel;
    private Label mObtHelpLabel;
    private Spinner<Integer> mTrafficChannelPoolSizeSpinner;
    private Spinner<Integer> mSiteSpinner;
    private ComboBox<AnalogDeemphasis> mAnalogDeemphasisComboBox;
    private ComboBox<NoiseReduction> mNoiseReductionComboBox;

    /**
     * Constructs an instance
     * @param playlistManager for playlists
     * @param tunerManager for tuners
     * @param settings for preferences
     * @param filterProcessor for filtering
     */
    public MotorolaTypeIIConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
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
        return DecoderType.MOTOROLA_TYPE_II;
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
            mDecoderPane.setText("Decoder: Motorola Type II");
            mDecoderPane.setExpanded(true);

            GridPane gridPane = new GridPane();
            gridPane.setPadding(new Insets(10,10,10,10));
            gridPane.setHgap(10);
            gridPane.setVgap(10);

            int row = 0;

            Label bandplanLabel = new Label("Bandplan");
            GridPane.setHalignment(bandplanLabel, HPos.RIGHT);
            GridPane.setConstraints(bandplanLabel, 0, row);
            gridPane.getChildren().add(bandplanLabel);

            GridPane.setConstraints(getBandplanComboBox(), 1, row);
            gridPane.getChildren().add(getBandplanComboBox());

            Label poolSizeLabel = new Label("Traffic Channels");
            GridPane.setHalignment(poolSizeLabel, HPos.RIGHT);
            GridPane.setConstraints(poolSizeLabel, 2, row);
            gridPane.getChildren().add(poolSizeLabel);

            GridPane.setConstraints(getTrafficChannelPoolSizeSpinner(), 3, row);
            gridPane.getChildren().add(getTrafficChannelPoolSizeSpinner());

            row++;

            Label deemphasisLabel = new Label("Analog De-emphasis");
            GridPane.setHalignment(deemphasisLabel, HPos.RIGHT);
            GridPane.setConstraints(deemphasisLabel, 0, row);
            gridPane.getChildren().add(deemphasisLabel);

            GridPane.setConstraints(getAnalogDeemphasisComboBox(), 1, row);
            gridPane.getChildren().add(getAnalogDeemphasisComboBox());

            Label siteLabel = new Label("Site (0 = any)");
            GridPane.setHalignment(siteLabel, HPos.RIGHT);
            GridPane.setConstraints(siteLabel, 2, row);
            gridPane.getChildren().add(siteLabel);

            GridPane.setConstraints(getSiteSpinner(), 3, row);
            gridPane.getChildren().add(getSiteSpinner());

            row++;

            Label noiseReductionLabel = new Label("Noise Reduction");
            GridPane.setHalignment(noiseReductionLabel, HPos.RIGHT);
            GridPane.setConstraints(noiseReductionLabel, 0, row);
            gridPane.getChildren().add(noiseReductionLabel);

            GridPane.setConstraints(getNoiseReductionComboBox(), 1, row);
            gridPane.getChildren().add(getNoiseReductionComboBox());

            row++;

            mObtBaseFrequencyLabel = new Label("Base Freq (MHz)");
            GridPane.setHalignment(mObtBaseFrequencyLabel, HPos.RIGHT);
            GridPane.setConstraints(mObtBaseFrequencyLabel, 0, row);
            gridPane.getChildren().add(mObtBaseFrequencyLabel);

            GridPane.setConstraints(getObtBaseFrequencyField(), 1, row);
            gridPane.getChildren().add(getObtBaseFrequencyField());

            mObtSpacingLabel = new Label("Spacing (kHz)");
            GridPane.setHalignment(mObtSpacingLabel, HPos.RIGHT);
            GridPane.setConstraints(mObtSpacingLabel, 2, row);
            gridPane.getChildren().add(mObtSpacingLabel);

            GridPane.setConstraints(getObtSpacingField(), 3, row);
            gridPane.getChildren().add(getObtSpacingField());

            row++;

            mObtOffsetLabel = new Label("Lowest Channel");
            GridPane.setHalignment(mObtOffsetLabel, HPos.RIGHT);
            GridPane.setConstraints(mObtOffsetLabel, 0, row);
            gridPane.getChildren().add(mObtOffsetLabel);

            GridPane.setConstraints(getObtOffsetField(), 1, row);
            gridPane.getChildren().add(getObtOffsetField());

            mObtHelpLabel = new Label("Other band trunking: the base frequency is the frequency of the lowest channel. " +
                "Calls are not followed on these systems yet.");
            GridPane.setConstraints(mObtHelpLabel, 0, row + 1, 4, 1);
            gridPane.getChildren().add(mObtHelpLabel);

            Label voiceLabel = new Label("Analog and digital voice. Digital voice uses the JMBE audio library, the " +
                "same as P25.");
            GridPane.setConstraints(voiceLabel, 0, row + 2, 4, 1);
            gridPane.getChildren().add(voiceLabel);

            updateObtFieldsVisibility();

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
                DecodeConfigMotorolaTypeII.CHANNEL_ROTATION_DELAY_MINIMUM_MS,
                DecodeConfigMotorolaTypeII.CHANNEL_ROTATION_DELAY_MAXIMUM_MS,
                DecodeConfigMotorolaTypeII.CHANNEL_ROTATION_DELAY_DEFAULT_MS);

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
            mRecordConfigurationEditor = new RecordConfigurationEditor(types);
            mRecordConfigurationEditor.setDisable(true);
            mRecordConfigurationEditor.modifiedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mRecordConfigurationEditor;
    }

    private ComboBox<BandplanType> getBandplanComboBox()
    {
        if(mBandplanComboBox == null)
        {
            mBandplanComboBox = new ComboBox<>();
            mBandplanComboBox.getItems().addAll(BandplanType.values());
            mBandplanComboBox.getSelectionModel().select(BandplanType.EIGHT_HUNDRED_REBANDED);
            mBandplanComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> {
                    modifiedProperty().set(true);
                    updateObtFieldsVisibility();
                });
        }

        return mBandplanComboBox;
    }

    private TextField getObtBaseFrequencyField()
    {
        if(mObtBaseFrequencyField == null)
        {
            mObtBaseFrequencyField = new TextField();
            mObtBaseFrequencyField.setTextFormatter(new TextFormatter<String>(createFilter(DECIMAL_PATTERN)));
            mObtBaseFrequencyField.setPromptText("e.g. 406.0625");
            mObtBaseFrequencyField.setTooltip(new Tooltip("Frequency in MHz of the lowest channel number"));
            mObtBaseFrequencyField.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mObtBaseFrequencyField;
    }

    private TextField getObtSpacingField()
    {
        if(mObtSpacingField == null)
        {
            mObtSpacingField = new TextField();
            mObtSpacingField.setTextFormatter(new TextFormatter<String>(createFilter(DECIMAL_PATTERN)));
            mObtSpacingField.setPromptText("e.g. 12.5");
            mObtSpacingField.setTooltip(new Tooltip("Channel spacing in kHz"));
            mObtSpacingField.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mObtSpacingField;
    }

    private TextField getObtOffsetField()
    {
        if(mObtOffsetField == null)
        {
            mObtOffsetField = new TextField();
            mObtOffsetField.setTextFormatter(new TextFormatter<String>(createFilter(CHANNEL_NUMBER_PATTERN)));
            mObtOffsetField.setPromptText("e.g. 380");
            mObtOffsetField.setTooltip(new Tooltip("Lowest channel number, which is the channel at the base frequency"));
            mObtOffsetField.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mObtOffsetField;
    }

    /**
     * Sets the text of a filtered field.  A value that the filter refuses, which only a playlist edited by hand can
     * hold, leaves the field empty and not with the value of the channel that was shown before.
     */
    private static void setText(TextField field, String text)
    {
        field.setText("");
        field.setText(text);
    }

    /**
     * Creates a filter that only allows text that matches the pattern, so that the text of the field can always be
     * parsed.
     * @param pattern that the whole text has to match
     * @return filter for a text formatter
     */
    private static UnaryOperator<TextFormatter.Change> createFilter(String pattern)
    {
        return change -> change.getControlNewText().matches(pattern) ? change : null;
    }

    private Spinner<Integer> getSiteSpinner()
    {
        if(mSiteSpinner == null)
        {
            mSiteSpinner = new Spinner();
            mSiteSpinner.setTooltip(new Tooltip("Site number of the site that this channel is for.  When it is set " +
                "and the control channel announces another site, the calls of that site are not followed.  " +
                "0 follows the calls of any site"));
            mSiteSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(
                DecodeConfigMotorolaTypeII.SITE_ANY, DecodeConfigMotorolaTypeII.SITE_MAXIMUM,
                DecodeConfigMotorolaTypeII.SITE_ANY);
            mSiteSpinner.setValueFactory(svf);
            mSiteSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mSiteSpinner;
    }

    private Spinner<Integer> getTrafficChannelPoolSizeSpinner()
    {
        if(mTrafficChannelPoolSizeSpinner == null)
        {
            mTrafficChannelPoolSizeSpinner = new Spinner();
            mTrafficChannelPoolSizeSpinner.setTooltip(
                new Tooltip("Maximum number of traffic channels that can be created by the decoder"));
            mTrafficChannelPoolSizeSpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(
                DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_MINIMUM,
                DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_MAXIMUM,
                DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT);
            mTrafficChannelPoolSizeSpinner.setValueFactory(svf);
            mTrafficChannelPoolSizeSpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mTrafficChannelPoolSizeSpinner;
    }

    private ComboBox<AnalogDeemphasis> getAnalogDeemphasisComboBox()
    {
        if(mAnalogDeemphasisComboBox == null)
        {
            mAnalogDeemphasisComboBox = new ComboBox<>();
            mAnalogDeemphasisComboBox.getItems().addAll(AnalogDeemphasis.values());
            mAnalogDeemphasisComboBox.getSelectionModel().select(DecodeConfigMotorolaTypeII.ANALOG_DEEMPHASIS_DEFAULT);
            mAnalogDeemphasisComboBox.setTooltip(new Tooltip("De-emphasis for analog voice.  More hides more of " +
                "the noise from simulcast fades and dulls the voice more.  Settings other than None also remove " +
                "audio above 3 kHz.  Takes effect on the next call."));
            mAnalogDeemphasisComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mAnalogDeemphasisComboBox;
    }

    private ComboBox<NoiseReduction> getNoiseReductionComboBox()
    {
        if(mNoiseReductionComboBox == null)
        {
            mNoiseReductionComboBox = new ComboBox<>();
            mNoiseReductionComboBox.getItems().addAll(NoiseReduction.values());
            mNoiseReductionComboBox.getSelectionModel().select(DecodeConfigMotorolaTypeII.NOISE_REDUCTION_DEFAULT);
            mNoiseReductionComboBox.setTooltip(new Tooltip("Turns down the steady background sound of analog " +
                "voice.  The background is learned from the first few calls after the channel starts.  Takes " +
                "effect on the next call."));
            mNoiseReductionComboBox.getSelectionModel().selectedItemProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mNoiseReductionComboBox;
    }

    private void updateObtFieldsVisibility()
    {
        boolean obtSelected = mBandplanComboBox != null &&
            mBandplanComboBox.getSelectionModel().getSelectedItem() == BandplanType.OBT;

        if(mObtBaseFrequencyField != null)
        {
            mObtBaseFrequencyField.setVisible(obtSelected);
            mObtBaseFrequencyField.setManaged(obtSelected);
        }
        if(mObtSpacingField != null)
        {
            mObtSpacingField.setVisible(obtSelected);
            mObtSpacingField.setManaged(obtSelected);
        }
        if(mObtOffsetField != null)
        {
            mObtOffsetField.setVisible(obtSelected);
            mObtOffsetField.setManaged(obtSelected);
        }
        if(mObtBaseFrequencyLabel != null)
        {
            mObtBaseFrequencyLabel.setVisible(obtSelected);
            mObtBaseFrequencyLabel.setManaged(obtSelected);
        }
        if(mObtSpacingLabel != null)
        {
            mObtSpacingLabel.setVisible(obtSelected);
            mObtSpacingLabel.setManaged(obtSelected);
        }
        if(mObtOffsetLabel != null)
        {
            mObtOffsetLabel.setVisible(obtSelected);
            mObtOffsetLabel.setManaged(obtSelected);
        }
        if(mObtHelpLabel != null)
        {
            mObtHelpLabel.setVisible(obtSelected);
            mObtHelpLabel.setManaged(obtSelected);
        }
    }

    @Override
    protected void setDecoderConfiguration(DecodeConfiguration config)
    {
        getTrafficChannelPoolSizeSpinner().setDisable(config == null);
        getSiteSpinner().setDisable(config == null);
        getBandplanComboBox().setDisable(config == null);
        getAnalogDeemphasisComboBox().setDisable(config == null);
        getNoiseReductionComboBox().setDisable(config == null);

        if(config instanceof DecodeConfigMotorolaTypeII decodeConfig)
        {
            getBandplanComboBox().getSelectionModel().select(decodeConfig.getBandplanType());
            setText(getObtBaseFrequencyField(), mDecimalFormat.format(decodeConfig.getObtBaseFrequency()));
            setText(getObtSpacingField(), mDecimalFormat.format(decodeConfig.getObtSpacing()));
            setText(getObtOffsetField(), String.valueOf(decodeConfig.getObtOffset()));
            getTrafficChannelPoolSizeSpinner().getValueFactory().setValue(decodeConfig.getTrafficChannelPoolSize());
            getAnalogDeemphasisComboBox().getSelectionModel().select(decodeConfig.getAnalogDeemphasis());
            getSiteSpinner().getValueFactory().setValue(decodeConfig.getSite());
            getNoiseReductionComboBox().getSelectionModel().select(decodeConfig.getNoiseReduction());
        }
        else
        {
            getBandplanComboBox().getSelectionModel().select(BandplanType.EIGHT_HUNDRED_REBANDED);
            getObtBaseFrequencyField().setText("");
            getObtSpacingField().setText("");
            getObtOffsetField().setText("");
            getTrafficChannelPoolSizeSpinner().getValueFactory()
                .setValue(DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT);
            getAnalogDeemphasisComboBox().getSelectionModel().select(DecodeConfigMotorolaTypeII.ANALOG_DEEMPHASIS_DEFAULT);
            getSiteSpinner().getValueFactory().setValue(DecodeConfigMotorolaTypeII.SITE_ANY);
            getNoiseReductionComboBox().getSelectionModel().select(DecodeConfigMotorolaTypeII.NOISE_REDUCTION_DEFAULT);
        }

        updateObtFieldsVisibility();
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigMotorolaTypeII config;

        if(getItem().getDecodeConfiguration() instanceof DecodeConfigMotorolaTypeII existing)
        {
            config = existing;
        }
        else
        {
            config = new DecodeConfigMotorolaTypeII();
        }

        config.setBandplanType(getBandplanComboBox().getSelectionModel().getSelectedItem());

        //The text formatter of each field only allows text that parses.  An empty field is zero.
        String baseFrequency = getObtBaseFrequencyField().getText();
        config.setObtBaseFrequency(baseFrequency.isEmpty() ? 0.0 : Double.parseDouble(baseFrequency));
        String spacing = getObtSpacingField().getText();
        config.setObtSpacing(spacing.isEmpty() ? 0.0 : Double.parseDouble(spacing));
        String offset = getObtOffsetField().getText();
        config.setObtOffset(offset.isEmpty() ? 0 : Integer.parseInt(offset));

        config.setTrafficChannelPoolSize(getTrafficChannelPoolSizeSpinner().getValue());
        config.setAnalogDeemphasis(getAnalogDeemphasisComboBox().getSelectionModel().getSelectedItem());
        config.setSite(getSiteSpinner().getValue());
        config.setNoiseReduction(getNoiseReductionComboBox().getSelectionModel().getSelectedItem());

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
        //The control channel has no audio for an auxiliary decoder.  The channel ignores a null configuration, so
        //one that was saved before is replaced with an empty one.
        getItem().setAuxDecodeConfiguration(new AuxDecodeConfiguration());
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
