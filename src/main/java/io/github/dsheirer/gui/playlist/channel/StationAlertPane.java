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
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25;
import io.github.dsheirer.module.decode.tonealert.StationAlertRecorder;
import io.github.dsheirer.module.decode.tonealert.StationAlertToneSet;
import io.github.dsheirer.module.decode.tonealert.TwoToneDetector;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.util.ArrayList;
import java.util.List;

/**
 * Station alert options for a P25 channel.
 */
public class StationAlertPane extends TitledPane
{
    private final Runnable mModified;
    private final AccessibleToggleSwitch mEnable = new AccessibleToggleSwitch("Enabled");
    private final TextField mToleranceField;
    private final TextField mHoldField;
    private final TextField mPreRollField;
    private final AccessibleToggleSwitch mRecordTransmissions = new AccessibleToggleSwitch("Record Transmissions");
    private final VBox mToneSetBox = new VBox(10);
    private final List<ToneSetEditor> mToneSetEditors = new ArrayList<>();

    public StationAlertPane(Runnable modified)
    {
        mModified = modified;
        setText("Station Alert");
        setExpanded(true);

        VBox box = new VBox(10);
        box.setPadding(new Insets(10, 10, 10, 10));

        mEnable.setTooltip(new Tooltip("Mute decoded call audio until a configured page is decoded, then play that " +
            "tone set's alert sound.  The paged talkgroup stays open for the hold time, including the following " +
            "dispatch call.  Other talkgroups stay muted while the toolbar Station Alert button is closed."));
        mEnable.selectedProperty().addListener((observable, oldValue, newValue) -> {
            updateFields();
            markModified();
        });
        box.getChildren().add(mEnable);

        GridPane gridPane = new GridPane();
        gridPane.setHgap(10);
        gridPane.setVgap(10);
        mToleranceField = field(String.valueOf(TwoToneDetector.DEFAULT_TOLERANCE_PERCENT),
            "Allowed tone frequency deviation in percent");
        mHoldField = field(String.valueOf(DecodeConfigP25.DEFAULT_TONE_ALERT_HOLD_SECONDS),
            "Seconds that the paged talkgroup stays open after the page tones end");
        mPreRollField = field(String.valueOf(StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000),
            "Seconds of audio kept from before the page is detected, so the recording includes the tones");
        addRow(gridPane, "Tolerance (%)", mToleranceField, 0, 0);
        addRow(gridPane, "Open After Tones (sec)", mHoldField, 2, 0);
        addRow(gridPane, "Recording Pre-roll (sec)", mPreRollField, 0, 1);
        box.getChildren().add(gridPane);

        mRecordTransmissions.setTooltip(new Tooltip("Save every call on the system, so a missed page can be checked.  " +
            "Old transmission recordings are removed when the folder reaches the size limit in Settings."));
        mRecordTransmissions.selectedProperty().addListener((observable, oldValue, newValue) -> markModified());
        box.getChildren().add(mRecordTransmissions);
        box.getChildren().add(mToneSetBox);

        Button addToneSet = new Button("Add Tone Set");
        addToneSet.setOnAction(event -> {
            addToneSetEditor(new StationAlertToneSet());
            markModified();
        });
        box.getChildren().add(addToneSet);
        setContent(box);
        setToneSets(List.of());
        updateFields();
    }

    public void load(DecodeConfigP25 config)
    {
        if(config == null)
        {
            mEnable.setSelected(false);
            mEnable.setDisable(true);
            mToleranceField.setText("");
            mHoldField.setText("");
            mPreRollField.setText("");
            mRecordTransmissions.setSelected(true);
            setToneSets(List.of());
            updateFields();
            return;
        }

        mEnable.setDisable(false);
        mEnable.setSelected(config.isToneAlertEnabled());
        mToleranceField.setText(formatNumber(config.getToneAlertTolerance()));
        mHoldField.setText(formatNumber(config.getToneAlertHoldSeconds()));
        mPreRollField.setText(formatNumber(config.getToneAlertPreRollSeconds()));
        mRecordTransmissions.setSelected(config.isToneAlertRecordTransmissions());
        List<StationAlertToneSet> toneSets = config.getToneAlertToneSets();
        setToneSets(toneSets != null && !toneSets.isEmpty() ? toneSets : config.getConfiguredToneSets());
        updateFields();
    }

    public void save(DecodeConfigP25 config)
    {
        config.setToneAlertEnabled(mEnable.isSelected());
        config.setToneAlertTolerance(parseNumber(mToleranceField, TwoToneDetector.DEFAULT_TOLERANCE_PERCENT));
        config.setToneAlertHoldSeconds((int)parseNumber(mHoldField, DecodeConfigP25.DEFAULT_TONE_ALERT_HOLD_SECONDS));
        config.setToneAlertPreRollSeconds((int)parseNumber(mPreRollField,
            StationAlertRecorder.PRE_ROLL_MILLISECONDS / 1000));
        config.setToneAlertRecordTransmissions(mRecordTransmissions.isSelected());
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
    }

    private void addToneSetEditor(StationAlertToneSet toneSet)
    {
        ToneSetEditor editor = new ToneSetEditor(toneSet);
        mToneSetEditors.add(editor);
        mToneSetBox.getChildren().add(editor);
        updateFields();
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

    private TextField field(String prompt, String tooltip)
    {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setPrefWidth(100);
        field.setTooltip(new Tooltip(tooltip));
        field.textProperty().addListener((observable, oldValue, newValue) -> markModified());
        return field;
    }

    private static void addRow(GridPane gridPane, String text, TextField field, int column, int row)
    {
        Label label = new Label(text);
        label.setLabelFor(field);
        GridPane.setHalignment(label, HPos.RIGHT);
        GridPane.setConstraints(label, column, row);
        GridPane.setConstraints(field, column + 1, row);
        gridPane.getChildren().addAll(label, field);
    }

    private void updateFields()
    {
        boolean disabled = !mEnable.isSelected();
        mToleranceField.setDisable(disabled);
        mHoldField.setDisable(disabled);
        mPreRollField.setDisable(disabled);
        mRecordTransmissions.setDisable(disabled);

        for(ToneSetEditor editor: mToneSetEditors)
        {
            editor.setDisable(disabled);
        }
    }

    private void markModified()
    {
        if(mModified != null)
        {
            mModified.run();
        }
    }

    private class ToneSetEditor extends VBox
    {
        private final TextField mLabelField = field("optional", "Name shown in the page log and Events tab");
        private final ComboBox<StationAlertToneSet.Kind> mKindCombo = new ComboBox<>();
        private final TextField mToneAField = field("e.g. 1153.4", "Tone A frequency in hertz");
        private final TextField mToneBField = field("e.g. 1357.6", "Tone B frequency in hertz");
        private final TextField mMinimumAField = field(String.valueOf(TwoToneDetector.DEFAULT_MINIMUM_A_MILLISECONDS),
            "Shortest tone A that counts as part of a page, in milliseconds");
        private final TextField mMinimumBField = field(String.valueOf(TwoToneDetector.DEFAULT_MINIMUM_B_MILLISECONDS),
            "Shortest tone B that counts as part of a page, in milliseconds");
        private final TextField mLongToneField = field("e.g. 1153.4", "Long tone frequency in hertz");
        private final TextField mMinimumLongField = field(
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
                markModified();
            });
            mSoundField.setPromptText("blank uses the Settings alert sound");
            mSoundField.setPrefWidth(260);
            mSoundField.textProperty().addListener((observable, oldValue, newValue) -> markModified());

            mTwoToneFields.setHgap(10);
            mTwoToneFields.setVgap(6);
            addRow(mTwoToneFields, "Tone A (Hz)", mToneAField, 0, 0);
            addRow(mTwoToneFields, "Tone B (Hz)", mToneBField, 2, 0);
            addRow(mTwoToneFields, "Minimum Tone A (ms)", mMinimumAField, 0, 1);
            addRow(mTwoToneFields, "Minimum Tone B (ms)", mMinimumBField, 2, 1);

            mLongToneFields.setHgap(10);
            mLongToneFields.setVgap(6);
            addRow(mLongToneFields, "Long Tone (Hz)", mLongToneField, 0, 0);
            addRow(mLongToneFields, "Minimum Long Tone (ms)", mMinimumLongField, 2, 0);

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

                markModified();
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
}
