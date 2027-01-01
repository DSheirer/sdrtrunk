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

import io.github.dsheirer.gui.control.AccessibilityUtil;
import io.github.dsheirer.gui.control.AccessibleToggleSwitch;
import io.github.dsheirer.gui.control.HexFormatter;
import io.github.dsheirer.gui.control.IntegerFormatter;
import io.github.dsheirer.gui.playlist.decoder.AuxDecoderConfigurationEditor;
import io.github.dsheirer.gui.playlist.eventlog.EventLogConfigurationEditor;
import io.github.dsheirer.gui.playlist.source.FrequencyEditor;
import io.github.dsheirer.gui.playlist.source.SourceConfigurationEditor;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.AuxDecodeConfiguration;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.squelch.SquelchDecoderConfig;
import io.github.dsheirer.module.decode.squelch.ctcss.CTCSSCode;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.DeemphasisMode;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.module.decode.tonealert.TwoToneDetector;
import io.github.dsheirer.module.log.EventLogType;
import io.github.dsheirer.module.log.config.EventLogConfiguration;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.identifier.IntegerFormat;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import java.util.ArrayList;
import java.util.List;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.ListChangeListener;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.control.skin.ComboBoxListViewSkin;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.scene.text.TextAlignment;
import org.controlsfx.control.SegmentedButton;
import org.controlsfx.control.ToggleSwitch;

/**
 * Narrow-Band FM channel configuration editor
 */
public class NBFMConfigurationEditor extends ChannelConfigurationEditor
{
    private TitledPane mAuxDecoderPane;
    private TitledPane mDecoderPane;
    private TitledPane mEventLogPane;
    private TitledPane mRecordPane;
    private TitledPane mSourcePane;
    private TitledPane mToneAlertPane;
    private TextField mTalkgroupField;
    private ToggleSwitch mAudioFilterEnable;
    private ToggleSwitch mALCEnable;
    private ToggleSwitch mNoiseReductionEnable;
    private ToggleSwitch mCtcssFineResolutionEnable;
    private TextFormatter<Integer> mTalkgroupTextFormatter;
    private ToggleSwitch mBasebandRecordSwitch;
    private SegmentedButton mBandwidthButton;

    private SourceConfigurationEditor mSourceConfigurationEditor;
    private AuxDecoderConfigurationEditor mAuxDecoderConfigurationEditor;
    private EventLogConfigurationEditor mEventLogConfigurationEditor;
    private final TalkgroupValueChangeListener mTalkgroupValueChangeListener = new TalkgroupValueChangeListener();
    private final IntegerFormatter mDecimalFormatter = new IntegerFormatter(1, 65535);
    private final HexFormatter mHexFormatter = new HexFormatter(1, 65535);

    private ComboBox<DeemphasisMode> mDeemphasisCombo;
    private ComboBox<SquelchDecoderConfig.SquelchType> mSquelchTypeCombo;
    private ComboBox<CTCSSCode> mCtcssCodeCombo;
    private ComboBox<DCSCode> mDcsCodeCombo;
    private ToggleSwitch mToneAlertEnable;
    private TextField mToneToleranceField;
    private TextField mToneHoldField;
    private TextField mTonePreRollField;
    private ToggleSwitch mToneRecordTransmissions;
    private VBox mToneSetBox;
    private final List<ToneSetEditor> mToneSetEditors = new ArrayList<>();

    /**
     * Constructs an instance
     * @param playlistManager for playlists
     * @param tunerManager for tuners
     * @param settings for preferences
     */
    public NBFMConfigurationEditor(PlaylistManager playlistManager, TunerManager tunerManager,
                                   Settings settings, IFilterProcessor filterProcessor)
    {
        super(playlistManager, tunerManager, settings, filterProcessor);
        getTitledPanesBox().getChildren().add(getSourcePane());
        getTitledPanesBox().getChildren().add(getDecoderPane());
        getTitledPanesBox().getChildren().add(getToneAlertPane());
        getTitledPanesBox().getChildren().add(getAuxDecoderPane());
        getTitledPanesBox().getChildren().add(getEventLogPane());
        getTitledPanesBox().getChildren().add(getRecordPane());
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.NBFM;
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
            mDecoderPane.setText("Decoder: NBFM");
            mDecoderPane.setExpanded(true);

            GridPane gridPane = new GridPane();
            gridPane.setPadding(new Insets(10,10,10,10));
            gridPane.setHgap(10);
            gridPane.setVgap(10);

            // channel bandwidth
            Label bandwidthLabel = new Label("Channel Bandwidth");
            AccessibilityUtil.labelGroup(bandwidthLabel, getBandwidthButton());
            GridPane.setHalignment(bandwidthLabel, HPos.RIGHT);
            GridPane.setConstraints(bandwidthLabel, 0, 0);
            gridPane.getChildren().add(bandwidthLabel);

            GridPane.setConstraints(getBandwidthButton(), 1, 0);
            gridPane.getChildren().add(getBandwidthButton());

            //De-emphasis
            Label deemphasisLabel = new Label("De-emphasis");
            deemphasisLabel.setLabelFor(getDeemphasisCombo());
            GridPane.setHalignment(deemphasisLabel, HPos.RIGHT);
            GridPane.setConstraints(deemphasisLabel, 0, 1);
            gridPane.getChildren().add(deemphasisLabel);
            GridPane.setConstraints(getDeemphasisCombo(), 1, 1, 2, 1);
            gridPane.getChildren().add(getDeemphasisCombo());

            // High pass audio filter
            // Note: normally the label and its toggle switch are one cell.  They were split to make the next row
            //  look better. The label is manually created and placed here.  Might want to create a new grid pane instead.
            Label HPFLabel = new Label("High-pass Audio Filter (300 Hz)");
            HPFLabel.setLabelFor(getAudioFilterEnable());
            GridPane.setHalignment(HPFLabel, HPos.RIGHT);
            GridPane.setConstraints(HPFLabel, 2, 1);
            gridPane.getChildren().add(HPFLabel);
            GridPane.setConstraints(getAudioFilterEnable(), 3, 1);
            gridPane.getChildren().add(getAudioFilterEnable());

            // ALC (Automatic Level Control)
            GridPane.setConstraints(getALCEnable(), 4, 1);
            gridPane.getChildren().add(getALCEnable());

            GridPane.setConstraints(getNoiseReductionEnable(), 5, 1);
            gridPane.getChildren().add(getNoiseReductionEnable());

            /*
             * The intention here is to have talkgroup and squelch decoder settings on a single line at the bottom
             * of the pane. In the future a button can be added to add additional talkgroups and filter lines to
             * allow for multiple decoders on a single NBFM channel. For the time being, a user can "clone" the
             * channel and setup another decoder at the expense of another channel processing thread.
             */
            // talkgroup
            Label talkgroupLabel = new Label("Talkgroup To Assign");
            talkgroupLabel.setLabelFor(getTalkgroupField());
            GridPane.setHalignment(talkgroupLabel, HPos.RIGHT);
            GridPane.setConstraints(talkgroupLabel, 0, 2);
            gridPane.getChildren().add(talkgroupLabel);

            GridPane.setConstraints(getTalkgroupField(), 1, 2);
            gridPane.getChildren().add(getTalkgroupField());

            // Squelch Decoder type
            Label typeLabel = new Label("Squelch Decoder Type");
            GridPane.setHalignment(typeLabel, HPos.RIGHT);
            GridPane.setConstraints(typeLabel, 2, 2);
            gridPane.getChildren().add(typeLabel);

            mSquelchTypeCombo = new ComboBox<>();
            mSquelchTypeCombo.getItems().addAll(SquelchDecoderConfig.SquelchType.SQUELCH_TYPE);
            mSquelchTypeCombo.setValue(SquelchDecoderConfig.SquelchType.NONE);
            mSquelchTypeCombo.valueProperty().addListener((obs, ov, nv) -> {
                updateSquelchCodeVisibility();
                mCtcssCodeCombo.setValue(null);
                mDcsCodeCombo.setValue(null);
                // this hack solves the problem of the promptText going away after using the comboBox first time (Java 25):
                mCtcssCodeCombo.setSkin(new ComboBoxListViewSkin<>(mCtcssCodeCombo));
                mDcsCodeCombo.setSkin(new ComboBoxListViewSkin<>(mDcsCodeCombo));
                modifiedProperty().set(true);
            });
            GridPane.setConstraints(mSquelchTypeCombo, 3, 2);
            typeLabel.setLabelFor(mSquelchTypeCombo);
            gridPane.getChildren().add(mSquelchTypeCombo);

            // CTCSS code selector
            mCtcssCodeCombo = new ComboBox<>();
            mCtcssCodeCombo.getItems().addAll(CTCSSCode.STANDARD_CODES);    // excludes unknown/dummy codes
            mCtcssCodeCombo.setValue(null);
            mCtcssCodeCombo.setPromptText("Select CTCSS tone");
            mCtcssCodeCombo.setPrefWidth(200);
            mCtcssCodeCombo.setVisible(false);
            mCtcssCodeCombo.valueProperty().addListener((obs, ov, nv) -> modifiedProperty().set(true));
            GridPane.setConstraints(mCtcssCodeCombo, 4, 2);
            gridPane.getChildren().add(mCtcssCodeCombo);

            GridPane.setConstraints(getCtcssFineResolutionEnable(), 5, 2);
            gridPane.getChildren().add(getCtcssFineResolutionEnable());

            // DCS code selector
            mDcsCodeCombo = new ComboBox<>();
            mDcsCodeCombo.getItems().addAll(DCSCode.STANDARD_CODES);
            mDcsCodeCombo.getItems().addAll(DCSCode.INVERTED_CODES);
            mDcsCodeCombo.setValue(null);
            mDcsCodeCombo.setPromptText("Select DCS code");
            mDcsCodeCombo.setPrefWidth(200);
            mDcsCodeCombo.setVisible(false);
            mDcsCodeCombo.valueProperty().addListener((obs, ov, nv) -> modifiedProperty().set(true));
            GridPane.setConstraints(mDcsCodeCombo, 4, 2);
            gridPane.getChildren().add(mDcsCodeCombo);

            mDecoderPane.setContent(gridPane);

            //Special handling - the pill button doesn't like to set a selected state if the pane is not expanded,
            //so detect when the pane is expanded and refresh the config view
            mDecoderPane.expandedProperty().addListener((observable, oldValue, newValue) -> {
                if(newValue)
                {
                    //Reset the config so the editor gets updated
                    setDecoderConfiguration(getItem().getDecodeConfiguration());
                }
            });
        }

        return mDecoderPane;
    }

    private TitledPane getToneAlertPane()
    {
        if(mToneAlertPane == null)
        {
            mToneAlertPane = new TitledPane();
            mToneAlertPane.setText("Station Alert");
            mToneAlertPane.setExpanded(true);

            VBox box = new VBox(10);
            box.setPadding(new Insets(10,10,10,10));

            mToneAlertEnable = new AccessibleToggleSwitch("Enabled");
            mToneAlertEnable.setTooltip(new Tooltip("Mute the channel until a configured page is decoded, then play " +
                "that tone set's alert sound and open the audio.  The toolbar Station Alert button selects open " +
                "(monitor) or closed (alert only).  CTCSS and DCS filtering is ignored while this is on."));
            mToneAlertEnable.selectedProperty().addListener((observable, oldValue, newValue) -> {
                updateToneAlertFields();
                modifiedProperty().set(true);
            });
            box.getChildren().add(mToneAlertEnable);

            GridPane gridPane = new GridPane();
            gridPane.setHgap(10);
            gridPane.setVgap(10);
            mToneToleranceField = toneAlertField(String.valueOf(TwoToneDetector.DEFAULT_TOLERANCE_PERCENT),
                "Allowed tone frequency deviation in percent");
            mToneHoldField = toneAlertField(String.valueOf(DecodeConfigNBFM.DEFAULT_TONE_ALERT_HOLD_SECONDS),
                "Seconds that the audio stays open after the page tones end");
            mTonePreRollField = toneAlertField(String.valueOf(io.github.dsheirer.module.decode.tonealert.StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000),
                "Seconds of audio kept from before the page is detected, so the recording includes the tones");
            addToneAlertRow(gridPane, "Tolerance (%)", mToneToleranceField, 0, 0);
            addToneAlertRow(gridPane, "Open After Tones (sec)", mToneHoldField, 2, 0);
            addToneAlertRow(gridPane, "Recording Pre-roll (sec)", mTonePreRollField, 0, 1);
            box.getChildren().add(gridPane);

            mToneRecordTransmissions = new AccessibleToggleSwitch("Record Transmissions");
            mToneRecordTransmissions.setTooltip(new Tooltip("Save every transmission on the channel, so a missed page " +
                "can be checked.  Old transmission recordings are removed when the folder reaches the size limit " +
                "in Settings."));
            mToneRecordTransmissions.selectedProperty().addListener((observable, oldValue, newValue) ->
                modifiedProperty().set(true));
            box.getChildren().add(mToneRecordTransmissions);

            mToneSetBox = new VBox(10);
            box.getChildren().add(mToneSetBox);

            Button addToneSet = new Button("Add Tone Set");
            addToneSet.setOnAction(event -> {
                addToneSetEditor(new StationAlertToneSet());
                modifiedProperty().set(true);
            });
            box.getChildren().add(addToneSet);

            mToneAlertPane.setContent(box);
            updateToneAlertFields();
        }

        return mToneAlertPane;
    }

    private void addToneSetEditor(StationAlertToneSet toneSet)
    {
        ToneSetEditor editor = new ToneSetEditor(toneSet);
        mToneSetEditors.add(editor);
        mToneSetBox.getChildren().add(editor);
        updateToneAlertFields();
    }

    private void setToneSets(List<StationAlertToneSet> toneSets)
    {
        mToneSetEditors.clear();
        mToneSetBox.getChildren().clear();

        if(toneSets == null || toneSets.isEmpty())
        {
            addToneSetEditor(new StationAlertToneSet());
        }
        else
        {
            for(StationAlertToneSet toneSet: toneSets)
            {
                addToneSetEditor(toneSet != null ? toneSet.copy() : new StationAlertToneSet());
            }
        }
    }

    private List<StationAlertToneSet> readToneSets()
    {
        List<StationAlertToneSet> toneSets = new ArrayList<>();

        for(ToneSetEditor editor: mToneSetEditors)
        {
            toneSets.add(editor.read());
        }

        return toneSets;
    }

    private TextField toneAlertField(String prompt, String tooltip)
    {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setPrefWidth(100);
        field.setTooltip(new Tooltip(tooltip));
        field.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        return field;
    }

    private static void addToneAlertRow(GridPane gridPane, String text, TextField field, int column, int row)
    {
        Label label = new Label(text);
        label.setLabelFor(field);
        GridPane.setHalignment(label, HPos.RIGHT);
        GridPane.setConstraints(label, column, row);
        GridPane.setConstraints(field, column + 1, row);
        gridPane.getChildren().addAll(label, field);
    }

    private void updateToneAlertFields()
    {
        boolean disabled = mToneAlertEnable == null || !mToneAlertEnable.isSelected();

        if(mToneToleranceField != null)
        {
            mToneToleranceField.setDisable(disabled);
            mToneHoldField.setDisable(disabled);
            mTonePreRollField.setDisable(disabled);
            mToneRecordTransmissions.setDisable(disabled);
        }

        for(ToneSetEditor editor: mToneSetEditors)
        {
            editor.setDisable(disabled);
        }
    }

    /**
     * Editor for one station alert tone set.
     */
    private class ToneSetEditor extends VBox
    {
        private final TextField mLabelField = toneAlertField("optional", "Name shown in the page log and Events tab");
        private final ComboBox<StationAlertToneSet.Kind> mKindCombo = new ComboBox<>();
        private final TextField mToneAField = toneAlertField("e.g. 1153.4", "Tone A frequency in hertz");
        private final TextField mToneBField = toneAlertField("e.g. 1357.6", "Tone B frequency in hertz");
        private final TextField mMinimumAField = toneAlertField(String.valueOf(TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS),
            "Shortest tone A that counts as part of a page, in milliseconds");
        private final TextField mMinimumBField = toneAlertField(String.valueOf(TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS),
            "Shortest tone B that counts as part of a page, in milliseconds");
        private final TextField mLongToneField = toneAlertField("e.g. 1153.4", "Long tone frequency in hertz");
        private final TextField mMinimumLongField = toneAlertField(
            String.valueOf(StationAlertToneSet.DEFAULT_MINIMUM_LONG_MILLISECONDS),
            "Shortest long tone that counts as a page, in milliseconds");
        private final TextField mSoundField = new TextField();
        private final GridPane mTwoToneFields = new GridPane();
        private final GridPane mLongToneFields = new GridPane();

        private ToneSetEditor(StationAlertToneSet toneSet)
        {
            setSpacing(6);
            mKindCombo.getItems().addAll(StationAlertToneSet.Kind.values());
            mKindCombo.setValue(toneSet.getKind());
            mKindCombo.valueProperty().addListener((observable, oldValue, newValue) -> {
                updateKind();
                modifiedProperty().set(true);
            });
            mSoundField.setPromptText("blank uses the Settings alert sound");
            mSoundField.setPrefWidth(260);
            mSoundField.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));

            mTwoToneFields.setHgap(10);
            mTwoToneFields.setVgap(6);
            addToneAlertRow(mTwoToneFields, "Tone A (Hz)", mToneAField, 0, 0);
            addToneAlertRow(mTwoToneFields, "Tone B (Hz)", mToneBField, 2, 0);
            addToneAlertRow(mTwoToneFields, "Minimum Tone A (ms)", mMinimumAField, 0, 1);
            addToneAlertRow(mTwoToneFields, "Minimum Tone B (ms)", mMinimumBField, 2, 1);

            mLongToneFields.setHgap(10);
            mLongToneFields.setVgap(6);
            addToneAlertRow(mLongToneFields, "Long Tone (Hz)", mLongToneField, 0, 0);
            addToneAlertRow(mLongToneFields, "Minimum Long Tone (ms)", mMinimumLongField, 2, 0);

            Button chooseSound = new Button("Choose...");
            chooseSound.setOnAction(event -> {
                FileChooser chooser = new FileChooser();
                chooser.setTitle("Tone Set Alert Sound");
                chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("WAV audio", "*.wav"));
                java.io.File chosen = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);

                if(chosen != null)
                {
                    mSoundField.setText(chosen.getAbsolutePath());
                }
            });
            Button clearSound = new Button("Default");
            clearSound.setOnAction(event -> mSoundField.setText(""));
            Button remove = new Button("Remove");
            remove.setOnAction(event -> {
                mToneSetEditors.remove(this);
                mToneSetBox.getChildren().remove(this);

                if(mToneSetEditors.isEmpty())
                {
                    addToneSetEditor(new StationAlertToneSet());
                }

                modifiedProperty().set(true);
            });

            getChildren().addAll(new HBox(10, new Label("Tone Set"), mLabelField, mKindCombo, remove),
                mTwoToneFields, mLongToneFields,
                new HBox(6, new Label("Alert Sound"), mSoundField, chooseSound, clearSound));

            mLabelField.setText(toneSet.getLabel());
            mToneAField.setText(formatNumber(toneSet.getToneA()));
            mToneBField.setText(formatNumber(toneSet.getToneB()));
            mMinimumAField.setText(formatNumber(toneSet.getMinimumAMilliseconds()));
            mMinimumBField.setText(formatNumber(toneSet.getMinimumBMilliseconds()));
            mLongToneField.setText(formatNumber(toneSet.getLongTone()));
            mMinimumLongField.setText(formatNumber(toneSet.getMinimumLongMilliseconds()));
            mSoundField.setText(toneSet.getAlertSound());
            updateKind();
        }

        private void updateKind()
        {
            boolean longTone = mKindCombo.getValue() == StationAlertToneSet.Kind.LONG_TONE;
            mTwoToneFields.setVisible(!longTone);
            mTwoToneFields.setManaged(!longTone);
            mLongToneFields.setVisible(longTone);
            mLongToneFields.setManaged(longTone);
        }

        private StationAlertToneSet read()
        {
            StationAlertToneSet toneSet = new StationAlertToneSet();
            toneSet.setLabel(mLabelField.getText());
            toneSet.setKind(mKindCombo.getValue());
            toneSet.setToneA(parseNumber(mToneAField, 0));
            toneSet.setToneB(parseNumber(mToneBField, 0));
            toneSet.setMinimumAMilliseconds((int)parseNumber(mMinimumAField,
                TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS));
            toneSet.setMinimumBMilliseconds((int)parseNumber(mMinimumBField,
                TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS));
            toneSet.setLongTone(parseNumber(mLongToneField, 0));
            toneSet.setMinimumLongMilliseconds((int)parseNumber(mMinimumLongField,
                StationAlertToneSet.DEFAULT_MINIMUM_LONG_MILLISECONDS));
            toneSet.setAlertSound(mSoundField.getText());
            return toneSet;
        }
    }

    private static String formatNumber(double value)
    {
        if(value <= 0)
        {
            return "";
        }

        return value == Math.rint(value) ? String.valueOf((long)value) : String.valueOf(value);
    }

    private static double parseNumber(TextField field, double defaultValue)
    {
        try
        {
            return Double.parseDouble(field.getText().trim());
        }
        catch(NumberFormatException e)
        {
            return defaultValue;
        }
    }

    private ComboBox<DeemphasisMode> getDeemphasisCombo()
    {
        if(mDeemphasisCombo == null)
        {
            mDeemphasisCombo = new ComboBox<>();
            mDeemphasisCombo.getItems().addAll(DeemphasisMode.values());
            mDeemphasisCombo.setValue(DeemphasisMode.NBFM_300);
            mDeemphasisCombo.setTooltip(new Tooltip("FM de-emphasis restores flat audio from pre-emphasized FM signal"));
            mDeemphasisCombo.valueProperty().addListener((obs, ov, nv) -> modifiedProperty().set(true));
        }
        return mDeemphasisCombo;
    }

    private void updateSquelchCodeVisibility()
    {
        switch(mSquelchTypeCombo.getValue())
        {
            case SquelchDecoderConfig.SquelchType.NONE:
                mCtcssCodeCombo.setVisible(false);
                mDcsCodeCombo.setVisible(false);
                getCtcssFineResolutionEnable().setVisible(false);
                break;
            case SquelchDecoderConfig.SquelchType.CTCSS:
                mCtcssCodeCombo.setVisible(true);
                mDcsCodeCombo.setVisible(false);
                getCtcssFineResolutionEnable().setVisible(true);
                break;
            case SquelchDecoderConfig.SquelchType.DCS:
                mCtcssCodeCombo.setVisible(false);
                mDcsCodeCombo.setVisible(true);
                getCtcssFineResolutionEnable().setVisible(false);
                break;
        }
    }

    private void resetSquelchCodes()
    {
        mSquelchTypeCombo.setValue(SquelchDecoderConfig.SquelchType.NONE);
        mCtcssCodeCombo.setValue(null);
        mDcsCodeCombo.setValue(null);
        updateSquelchCodeVisibility();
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

    private TitledPane getAuxDecoderPane()
    {
        if(mAuxDecoderPane == null)
        {
            mAuxDecoderPane = new TitledPane("Additional Decoders", getAuxDecoderConfigurationEditor());
            mAuxDecoderPane.setExpanded(false);
        }

        return mAuxDecoderPane;
    }

    private TitledPane getRecordPane()
    {
        if(mRecordPane == null)
        {
            mRecordPane = new TitledPane();
            mRecordPane.setText("Recording");
            mRecordPane.setExpanded(false);

            GridPane gridPane = new GridPane();
            gridPane.setPadding(new Insets(10,10,10,10));
            gridPane.setHgap(10);
            gridPane.setVgap(10);

            GridPane.setConstraints(getBasebandRecordSwitch(), 0, 0);
            gridPane.getChildren().add(getBasebandRecordSwitch());

            Label recordBasebandLabel = new Label("Channel (Baseband I&Q)");
            recordBasebandLabel.setLabelFor(getBasebandRecordSwitch());
            GridPane.setHalignment(recordBasebandLabel, HPos.LEFT);
            GridPane.setConstraints(recordBasebandLabel, 1, 0);
            gridPane.getChildren().add(recordBasebandLabel);

            mRecordPane.setContent(gridPane);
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

    private AuxDecoderConfigurationEditor getAuxDecoderConfigurationEditor()
    {
        if(mAuxDecoderConfigurationEditor == null)
        {
            mAuxDecoderConfigurationEditor = new AuxDecoderConfigurationEditor(DecoderType.AUX_DECODERS);
            mAuxDecoderConfigurationEditor.setPadding(new Insets(5,5,5,5));
            mAuxDecoderConfigurationEditor.modifiedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mAuxDecoderConfigurationEditor;
    }

    /**
     * Toggle switch for enable/disable the audio filtering in the audio module.
     * @return toggle switch.
     */
    private ToggleSwitch getAudioFilterEnable()
    {
        if(mAudioFilterEnable == null)
        {
            // removed label from toggle switch so that the label and the switch can be in different columns
            //  to make things look better on the next line. Perhaps make a new grid pane instead.
            //mAudioFilterEnable = new ToggleSwitch("High-Pass Audio Filter (300 Hz)");
            mAudioFilterEnable = new AccessibleToggleSwitch("");
            mAudioFilterEnable.setTooltip(new Tooltip("High-pass filter to remove DC offset and sub-audible signalling"));
            mAudioFilterEnable.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mAudioFilterEnable;
    }
    /**
     * Toggle switch for enable/disable the Automatic Level Control (ALC) in the audio module.
     * @return toggle switch.
     */
    private ToggleSwitch getALCEnable()
    {
        if(mALCEnable == null)
        {
            mALCEnable = new AccessibleToggleSwitch("Automatic Level Control");
            mALCEnable.setTooltip(new Tooltip("Automatic Level Control (ALC). Tries to make the volume of each received transmission the same."));
            mALCEnable.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mALCEnable;
    }

    private ToggleSwitch getNoiseReductionEnable()
    {
        if(mNoiseReductionEnable == null)
        {
            mNoiseReductionEnable = new AccessibleToggleSwitch("Noise Reduction");
            mNoiseReductionEnable.setTooltip(new Tooltip("Reduces background hiss in the audio that plays and is " +
                "recorded.  Station alert tone detection uses the audio before noise reduction."));
            mNoiseReductionEnable.selectedProperty().addListener((observable, oldValue, newValue) ->
                modifiedProperty().set(true));
        }

        return mNoiseReductionEnable;
    }

    private ToggleSwitch getCtcssFineResolutionEnable()
    {
        if(mCtcssFineResolutionEnable == null)
        {
            mCtcssFineResolutionEnable = new AccessibleToggleSwitch("Fine Tone Resolution");
            mCtcssFineResolutionEnable.setTooltip(new Tooltip("Confirms the CTCSS tone against its neighbors over a " +
                "longer window.  Use when the detected tone flips between adjacent tones (e.g. 91.5 / 94.8 / 97.4) " +
                "and audio is choppy."));
            mCtcssFineResolutionEnable.setVisible(false);
            mCtcssFineResolutionEnable.selectedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mCtcssFineResolutionEnable;
    }

    private SegmentedButton getBandwidthButton()
    {
        if(mBandwidthButton == null)
        {
            mBandwidthButton = new SegmentedButton();
            mBandwidthButton.getStyleClass().add(SegmentedButton.STYLE_CLASS_DARK);
            mBandwidthButton.setDisable(true);

            for(DecodeConfigNBFM.Bandwidth bandwidth : DecodeConfigNBFM.Bandwidth.FM_BANDWIDTHS)
            {
                ToggleButton toggleButton = new ToggleButton(bandwidth.toString());
                toggleButton.setUserData(bandwidth);
                mBandwidthButton.getButtons().add(toggleButton);
            }

            mBandwidthButton.getToggleGroup().selectedToggleProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));

            //Note: there is a weird timing bug with the segmented button where the toggles are not added to
            //the toggle group until well after the control is rendered.  We attempt to setItem() on the
            //decode configuration and we're unable to correctly set the bandwidth setting.  As a work
            //around, we'll listen for the toggles to be added and update them here.  This normally only
            //happens when we first instantiate the editor and load an item for editing the first time.
            mBandwidthButton.getToggleGroup().getToggles().addListener((ListChangeListener<Toggle>)c ->
            {
                //This change event happens when the toggles are added -- we don't need to inspect the change event
                if(getItem() != null && getItem().getDecodeConfiguration() instanceof DecodeConfigNBFM)
                {
                    //Capture current modified state so that we can reapply after adjusting control states
                    boolean modified = modifiedProperty().get();

                    DecodeConfigNBFM config = (DecodeConfigNBFM)getItem().getDecodeConfiguration();
                    DecodeConfigNBFM.Bandwidth bandwidth = config.getBandwidth();
                    if(bandwidth == null)
                    {
                        bandwidth = DecodeConfigNBFM.Bandwidth.BW_12_5;
                    }

                    for(Toggle toggle: getBandwidthButton().getToggleGroup().getToggles())
                    {
                        toggle.setSelected(toggle.getUserData() == bandwidth);
                    }

                    modifiedProperty().set(modified);
                }
            });
        }

        return mBandwidthButton;
    }

    private TextField getTalkgroupField()
    {
        if(mTalkgroupField == null)
        {
            mTalkgroupField = new TextField();
            mTalkgroupField.setTextFormatter(mTalkgroupTextFormatter);
            mTalkgroupField.setPrefWidth(100);
        }

        return mTalkgroupField;
    }

    /**
     * Updates the talkgroup editor's text formatter.
     * @param value to set in the control.
     */
    private void updateTextFormatter(int value)
    {
        if(mTalkgroupTextFormatter != null)
        {
            mTalkgroupTextFormatter.valueProperty().removeListener(mTalkgroupValueChangeListener);
        }

        IntegerFormat format = mSettings.getTalkgroupFormatSettings().getTalkgroupFormat(Protocol.NBFM);

        if(format == null)
        {
            format = IntegerFormat.DECIMAL;
        }

        if(format == IntegerFormat.DECIMAL)
        {
            mTalkgroupTextFormatter = mDecimalFormatter;
            getTalkgroupField().setTooltip(new Tooltip("1 - 65,535"));
        }
        else
        {
            mTalkgroupTextFormatter = mDecimalFormatter;
            getTalkgroupField().setTooltip(new Tooltip("1 - FFFF"));
        }

        mTalkgroupTextFormatter.setValue(value);

        getTalkgroupField().setTextFormatter(mTalkgroupTextFormatter);
        mTalkgroupTextFormatter.valueProperty().addListener(mTalkgroupValueChangeListener);
    }

    /**
     * Change listener to detect when talkgroup value has changed and set modified property to true.
     */
    public class TalkgroupValueChangeListener implements ChangeListener<Integer>
    {
        @Override
        public void changed(ObservableValue<? extends Integer> observable, Integer oldValue, Integer newValue)
        {
            modifiedProperty().set(true);
        }
    }


    private ToggleSwitch getBasebandRecordSwitch()
    {
        if(mBasebandRecordSwitch == null)
        {
            mBasebandRecordSwitch = new AccessibleToggleSwitch();
            mBasebandRecordSwitch.setDisable(true);
            mBasebandRecordSwitch.setTextAlignment(TextAlignment.RIGHT);
            mBasebandRecordSwitch.selectedProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mBasebandRecordSwitch;
    }

    @Override
    protected void setDecoderConfiguration(DecodeConfiguration config)
    {
        if(config instanceof DecodeConfigNBFM)
        {
            getBandwidthButton().setDisable(false);
            DecodeConfigNBFM decodeConfigNBFM = (DecodeConfigNBFM)config;
            final DecodeConfigNBFM.Bandwidth bandwidth = (decodeConfigNBFM.getBandwidth() != null ?
                    decodeConfigNBFM.getBandwidth() : DecodeConfigNBFM.Bandwidth.BW_12_5);

            for(Toggle toggle: getBandwidthButton().getToggleGroup().getToggles())
            {
                toggle.setSelected(toggle.getUserData() == bandwidth);
            }

            updateTextFormatter(decodeConfigNBFM.getTalkgroup());
            getAudioFilterEnable().setDisable(false);
            getAudioFilterEnable().setSelected(decodeConfigNBFM.isAudioFilter());

            getALCEnable().setDisable(false);
            getALCEnable().setSelected(decodeConfigNBFM.isAudioALC());
            getNoiseReductionEnable().setDisable(false);
            getNoiseReductionEnable().setSelected(decodeConfigNBFM.isAudioNoiseReduction());
            getCtcssFineResolutionEnable().setDisable(false);
            getCtcssFineResolutionEnable().setSelected(decodeConfigNBFM.isCtcssFineResolution());

            getDeemphasisCombo().setValue(decodeConfigNBFM.getDeemphasis());

            getToneAlertPane();
            mToneAlertEnable.setDisable(false);
            mToneAlertEnable.setSelected(decodeConfigNBFM.isToneAlertEnabled());
            mToneToleranceField.setText(formatNumber(decodeConfigNBFM.getToneAlertTolerance()));
            mToneHoldField.setText(formatNumber(decodeConfigNBFM.getToneAlertHoldSeconds()));
            mTonePreRollField.setText(formatNumber(decodeConfigNBFM.getToneAlertPreRollSeconds()));
            mToneRecordTransmissions.setSelected(decodeConfigNBFM.isToneAlertRecordTransmissions());
            List<StationAlertToneSet> toneSets = decodeConfigNBFM.getToneAlertToneSets();
            setToneSets(toneSets != null && !toneSets.isEmpty() ? toneSets : decodeConfigNBFM.getConfiguredToneSets());
            updateToneAlertFields();

            List<SquelchDecoderConfig> savedSquelchDecoders = decodeConfigNBFM.getSquelchDecoders();
            if(savedSquelchDecoders != null && !savedSquelchDecoders.isEmpty())
            {

                // At present time, only one decoder per channel is used
                SquelchDecoderConfig filter = savedSquelchDecoders.get(0);
                mSquelchTypeCombo.setValue(filter.getSquelchType());
                updateSquelchCodeVisibility();
                if(filter.getSquelchType() == SquelchDecoderConfig.SquelchType.NONE)
                {
                    mSquelchTypeCombo.setValue(SquelchDecoderConfig.SquelchType.NONE);
                    resetSquelchCodes();
                }
                if(filter.getSquelchType() == SquelchDecoderConfig.SquelchType.CTCSS)
                {
                    CTCSSCode code = filter.getCTCSSCode();
                    if(code != null && code != CTCSSCode.UNKNOWNH && code != CTCSSCode.UNKNOWNL)
                    {
                        mCtcssCodeCombo.setValue(code);
                    }
                }
                if(filter.getSquelchType() == SquelchDecoderConfig.SquelchType.DCS)
                {
                    DCSCode code = filter.getDCSCode();
                    if(code != null)
                    {
                        mDcsCodeCombo.setValue(code);
                    }
                }
            }
            else
            {
               resetSquelchCodes();
            }
        }
        else
        {
            getBandwidthButton().setDisable(true);

            for(Toggle toggle: getBandwidthButton().getToggleGroup().getToggles())
            {
                toggle.setSelected(false);
            }

            updateTextFormatter(0);
            getTalkgroupField().setDisable(true);
            getAudioFilterEnable().setDisable(true);
            getAudioFilterEnable().setSelected(false);
            getALCEnable().setDisable(true);
            getALCEnable().setSelected(false);
            getNoiseReductionEnable().setDisable(true);
            getNoiseReductionEnable().setSelected(false);
            getCtcssFineResolutionEnable().setDisable(true);
            getCtcssFineResolutionEnable().setSelected(false);

            getDeemphasisCombo().setValue(DeemphasisMode.NONE);
            resetSquelchCodes();

            getToneAlertPane();
            mToneAlertEnable.setSelected(false);
            mToneAlertEnable.setDisable(true);
            mToneToleranceField.setText("");
            mToneHoldField.setText("");
            mTonePreRollField.setText("");
            mToneRecordTransmissions.setSelected(true);
            setToneSets(List.of());
            updateToneAlertFields();
        }
    }

    @Override
    protected void saveDecoderConfiguration()
    {
        DecodeConfigNBFM config;

        if(getItem().getDecodeConfiguration() instanceof DecodeConfigNBFM)
        {
            config = (DecodeConfigNBFM)getItem().getDecodeConfiguration();
        }
        else
        {
            config = new DecodeConfigNBFM();
        }

        DecodeConfigNBFM.Bandwidth bandwidth = DecodeConfigNBFM.Bandwidth.BW_12_5;

        if(getBandwidthButton().getToggleGroup().getSelectedToggle() != null)
        {
            bandwidth = (DecodeConfigNBFM.Bandwidth)getBandwidthButton().getToggleGroup().getSelectedToggle().getUserData();
        }

        config.setBandwidth(bandwidth);

        Integer talkgroup = mTalkgroupTextFormatter.getValue();

        if(talkgroup == null)
        {
            talkgroup = 1;
        }

        config.setTalkgroup(talkgroup);
        config.setAudioFilter(getAudioFilterEnable().isSelected());
        config.setAudioALC(getALCEnable().isSelected());
        config.setAudioNoiseReduction(getNoiseReductionEnable().isSelected());
        config.setCtcssFineResolution(getCtcssFineResolutionEnable().isSelected());

        config.setDeemphasis(getDeemphasisCombo().getValue());

        config.setToneAlertEnabled(mToneAlertEnable.isSelected());
        config.setToneAlertTolerance(parseNumber(mToneToleranceField, TwoToneDetector.DEFAULT_TOLERANCE_PERCENT));
        config.setToneAlertHoldSeconds((int)parseNumber(mToneHoldField,
            DecodeConfigNBFM.DEFAULT_TONE_ALERT_HOLD_SECONDS));
        config.setToneAlertPreRollSeconds((int)parseNumber(mTonePreRollField,
            io.github.dsheirer.module.decode.tonealert.StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000));
        config.setToneAlertRecordTransmissions(mToneRecordTransmissions.isSelected());
        List<StationAlertToneSet> toneSets = readToneSets();
        config.setToneAlertToneSets(toneSets);
        StationAlertToneSet firstTwoTone = toneSets.stream()
            .filter(toneSet -> toneSet.getKind() == StationAlertToneSet.Kind.TWO_TONE)
            .findFirst().orElse(null);

        if(firstTwoTone != null)
        {
            config.setToneAlertToneA(firstTwoTone.getToneA());
            config.setToneAlertToneB(firstTwoTone.getToneB());
            config.setToneAlertMinimumAMilliseconds(firstTwoTone.getMinimumAMilliseconds());
            config.setToneAlertMinimumBMilliseconds(firstTwoTone.getMinimumBMilliseconds());
        }
        else if(!toneSets.isEmpty() && toneSets.getFirst().getKind() == StationAlertToneSet.Kind.LONG_TONE)
        {
            config.setToneAlertToneA(toneSets.getFirst().getLongTone());
            config.setToneAlertToneB(toneSets.getFirst().getLongTone());
        }

        List<SquelchDecoderConfig> squelchDecoders = new ArrayList<>();
        SquelchDecoderConfig.SquelchType selectedType = mSquelchTypeCombo.getValue();
        if(selectedType == SquelchDecoderConfig.SquelchType.CTCSS)
        {
            CTCSSCode code = mCtcssCodeCombo.getValue();
            if(code != null)
            {
                squelchDecoders.add(new SquelchDecoderConfig(selectedType, code.name()));
            }
        }
        if(selectedType == SquelchDecoderConfig.SquelchType.DCS)
        {
            DCSCode code = mDcsCodeCombo.getValue();
            if(code != null)
            {
                squelchDecoders.add(new SquelchDecoderConfig(selectedType, code.name()));
            }
        }
        if(selectedType == SquelchDecoderConfig.SquelchType.NONE)
        {
            squelchDecoders.add((new SquelchDecoderConfig(selectedType, null)));
        }
        config.setSquelchDecoders(squelchDecoders);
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
        getAuxDecoderConfigurationEditor().setItem(config);
    }

    @Override
    protected void saveAuxDecoderConfiguration()
    {
        getAuxDecoderConfigurationEditor().save();

        if(getAuxDecoderConfigurationEditor().getItem().getAuxDecoders().isEmpty())
        {
            getItem().setAuxDecodeConfiguration(null);
        }
        else
        {
            getItem().setAuxDecodeConfiguration(getAuxDecoderConfigurationEditor().getItem());
        }
    }

    @Override
    protected void setRecordConfiguration(RecordConfiguration config)
    {
        if(config != null)
        {
            getBasebandRecordSwitch().setDisable(false);
            getBasebandRecordSwitch().selectedProperty().set(config.contains(RecorderType.BASEBAND));
        }
        else
        {
            getBasebandRecordSwitch().selectedProperty().set(false);
            getBasebandRecordSwitch().setDisable(true);
        }
    }

    @Override
    protected void saveRecordConfiguration()
    {
        RecordConfiguration config = new RecordConfiguration();

        if(getBasebandRecordSwitch().selectedProperty().get())
        {
            config.addRecorder(RecorderType.BASEBAND);
        }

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
