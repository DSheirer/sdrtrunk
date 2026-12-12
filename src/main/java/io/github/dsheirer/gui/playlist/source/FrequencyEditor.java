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

package io.github.dsheirer.gui.playlist.source;

import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfigTunerMultipleFrequency;
import io.github.dsheirer.source.config.SourceConfiguration;
import io.github.dsheirer.source.tuner.channel.rotation.ChannelRotationMonitor;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Frequency editor that supports editing single or multiple frequencies and selecting one or more preferred tuners.
 */
public class FrequencyEditor extends SourceConfigurationEditor<SourceConfiguration>
{
    private final static Logger mLog = LoggerFactory.getLogger(FrequencyEditor.class);
    private static final String STRICT_PREFIX = "STRICT:";
    private TunerManager mTunerManager;
    private FrequencyBox mPrimaryFrequencyBox;
    private ObservableList<FrequencyBox> mFrequencyBoxes = FXCollections.observableArrayList();
    private VBox mTunerCheckBoxContainer;
    private ScrollPane mTunerScrollPane;
    private List<CheckBox> mTunerCheckBoxes = new ArrayList<>();
    private CheckBox mStrictTunerCheckBox;
    private VBox mFrequencyBoxContainer;
    private Spinner<Integer> mChannelRotationDelaySpinner;
    private boolean mAllowMultipleFrequencies = false;
    private int mFrequencyRotationDefault = ChannelRotationMonitor.CHANNEL_ROTATION_DELAY_DEFAULT;
    private int mFrequencyRotationMinimum = ChannelRotationMonitor.CHANNEL_ROTATION_DELAY_MINIMUM;
    private int mFrequencyRotationMaximum = ChannelRotationMonitor.CHANNEL_ROTATION_DELAY_MAXIMUM;

    public FrequencyEditor(TunerManager tunerManager, int minRotationDelay, int maxRotationDelay, int defaultRotationDelay)
    {
        mTunerManager = tunerManager;
        mAllowMultipleFrequencies = true;
        mFrequencyRotationMinimum = minRotationDelay;
        mFrequencyRotationMaximum = maxRotationDelay;
        mFrequencyRotationDefault = defaultRotationDelay;
        init();
    }

    public FrequencyEditor(TunerManager tunerManager)
    {
        mTunerManager = tunerManager;
        init();
    }

    private void init()
    {
        HBox hBox = new HBox();
        hBox.setPadding(new Insets(10,10,10,10));
        hBox.setSpacing(10);
        hBox.setAlignment(Pos.TOP_LEFT);

        Label label = new Label(mAllowMultipleFrequencies ? "Frequencies (MHz)" : "Frequency (MHz)");
        label.setLabelFor(getPrimaryFrequencyBox().getFrequencyField());
        label.setAlignment(Pos.BASELINE_RIGHT);
        hBox.getChildren().addAll(label, getFrequencyBoxContainer());

        Label preferredTunerLabel = new Label("Preferred Tuners\n(leave all unchecked\nfor any tuner)");
        preferredTunerLabel.setAlignment(Pos.TOP_LEFT);

        VBox tunerControlsBox = new VBox();
        tunerControlsBox.setSpacing(6);
        tunerControlsBox.getChildren().addAll(getTunerScrollPane(), getStrictTunerCheckBox());

        HBox tunerBox = new HBox();
        tunerBox.setAlignment(Pos.TOP_LEFT);
        tunerBox.setSpacing(10);
        tunerBox.getChildren().addAll(preferredTunerLabel, tunerControlsBox);

        VBox vbox = new VBox();
        vbox.setSpacing(10);
        vbox.setPadding(new Insets(0,0,0,20));

        if(mAllowMultipleFrequencies)
        {
            Label frequencyRotationLabel = new Label("Frequency Rotation Delay (ms)");
            frequencyRotationLabel.setLabelFor(getFrequencyRotationDelaySpinner());
            HBox frequencyBox = new HBox();
            frequencyBox.setAlignment(Pos.CENTER_LEFT);
            frequencyBox.setSpacing(10);
            frequencyBox.getChildren().addAll(frequencyRotationLabel, getFrequencyRotationDelaySpinner());
            getFrequencyRotationDelaySpinner().disableProperty().bind(Bindings.greaterThan(2, Bindings.size(mFrequencyBoxes)));

            vbox.getChildren().addAll(tunerBox, frequencyBox);
        }
        else
        {
            vbox.getChildren().addAll(tunerBox);
        }

        hBox.getChildren().add(vbox);

        setAlignment(Pos.TOP_LEFT);
        getChildren().add(hBox);
    }

    @Override
    public void disable(boolean disable)
    {
        for(FrequencyBox frequencyBox: mFrequencyBoxes)
        {
            frequencyBox.disable(disable);
        }

        getTunerScrollPane().setDisable(disable);
        for(CheckBox cb : mTunerCheckBoxes)
        {
            cb.setDisable(disable);
        }
        getStrictTunerCheckBox().setDisable(disable);
    }

    private String buildPreferredTunerString()
    {
        List<String> selected = new ArrayList<>();
        for(CheckBox cb : mTunerCheckBoxes)
        {
            if(cb.isSelected())
            {
                selected.add(cb.getText());
            }
        }

        if(selected.isEmpty())
        {
            return null;
        }

        String joined = String.join(",", selected);
        if(getStrictTunerCheckBox().isSelected())
        {
            return STRICT_PREFIX + joined;
        }
        return joined;
    }

    @Override
    public void save()
    {
        String preferredTuner = buildPreferredTunerString();
        List<Long> frequencies = getFrequencies();

        if(frequencies.size() <= 1)
        {
            SourceConfigTuner sourceConfigTuner = null;

            if(getSourceConfiguration() instanceof SourceConfigTuner)
            {
                sourceConfigTuner = (SourceConfigTuner)getSourceConfiguration();
            }
            else
            {
                sourceConfigTuner = new SourceConfigTuner();
            }

            if(frequencies.size() == 1)
            {
                sourceConfigTuner.setFrequency(frequencies.get(0));
            }
            else
            {
                sourceConfigTuner.setFrequency(0);
            }

            sourceConfigTuner.setPreferredTuner(preferredTuner);
            setSourceConfiguration(sourceConfigTuner);
        }
        else
        {
            SourceConfigTunerMultipleFrequency sourceConfigMulti = null;

            if(getSourceConfiguration() instanceof SourceConfigTunerMultipleFrequency)
            {
                sourceConfigMulti = (SourceConfigTunerMultipleFrequency)getSourceConfiguration();
            }
            else
            {
                sourceConfigMulti = new SourceConfigTunerMultipleFrequency();
            }

            sourceConfigMulti.setFrequencies(frequencies);
            sourceConfigMulti.setPreferredTuner(preferredTuner);
            sourceConfigMulti.setFrequencyRotationDelay(getFrequencyRotationDelaySpinner().getValue());
            setSourceConfiguration(sourceConfigMulti);
        }
    }

    @Override
    public void setSourceConfiguration(SourceConfiguration sourceConfiguration)
    {
        super.setSourceConfiguration(sourceConfiguration);

        String preferredTuner = null;

        disable(sourceConfiguration == null);

        getFrequencyRotationDelaySpinner().getValueFactory()
            .setValue(ChannelRotationMonitor.CHANNEL_ROTATION_DELAY_MINIMUM);

        if(sourceConfiguration == null)
        {
            setFrequencies(Collections.emptyList());
        }
        else if(sourceConfiguration instanceof SourceConfigTuner)
        {
            SourceConfigTuner sourceConfigTuner = (SourceConfigTuner)sourceConfiguration;
            setFrequency(sourceConfigTuner.getFrequency());
            preferredTuner = sourceConfigTuner.getPreferredTuner();
        }
        else if(sourceConfiguration instanceof SourceConfigTunerMultipleFrequency)
        {
            SourceConfigTunerMultipleFrequency sourceMulti = (SourceConfigTunerMultipleFrequency)sourceConfiguration;
            setFrequencies(sourceMulti.getFrequencies());
            preferredTuner = sourceMulti.getPreferredTuner();

            int rotationDelay = sourceMulti.getFrequencyRotationDelay();

            if(rotationDelay < mFrequencyRotationMinimum)
            {
                rotationDelay = mFrequencyRotationMinimum;
                sourceMulti.setFrequencyRotationDelay(rotationDelay);
            }
            if(rotationDelay > mFrequencyRotationMaximum)
            {
                rotationDelay = mFrequencyRotationMaximum;
                sourceMulti.setFrequencyRotationDelay(rotationDelay);
            }

            getFrequencyRotationDelaySpinner().getValueFactory().setValue(rotationDelay);
        }
        else
        {
            setFrequencies(Collections.emptyList());
        }

        boolean strict = false;
        Set<String> selectedNames = new LinkedHashSet<>();

        if(preferredTuner != null && !preferredTuner.isBlank())
        {
            String raw = preferredTuner;
            if(raw.startsWith(STRICT_PREFIX))
            {
                strict = true;
                raw = raw.substring(STRICT_PREFIX.length());
            }

            for(String part : raw.split(","))
            {
                String trimmed = part.trim();
                if(!trimmed.isEmpty())
                {
                    selectedNames.add(trimmed);
                }
            }
        }

        updatePreferredTuners(selectedNames);
        getStrictTunerCheckBox().setSelected(strict);
        getStrictTunerCheckBox().setDisable(sourceConfiguration == null);

        modifiedProperty().set(false);
    }

    private Spinner<Integer> getFrequencyRotationDelaySpinner()
    {
        if(mChannelRotationDelaySpinner == null)
        {
            mChannelRotationDelaySpinner = new Spinner();
            mChannelRotationDelaySpinner.setTooltip(
                new Tooltip("Delay on each frequency before rotating to next when seeking to next active channel frequency"));
            mChannelRotationDelaySpinner.getStyleClass().add(Spinner.STYLE_CLASS_SPLIT_ARROWS_HORIZONTAL);
            SpinnerValueFactory<Integer> svf = new SpinnerValueFactory.IntegerSpinnerValueFactory(mFrequencyRotationMinimum,
                mFrequencyRotationMaximum, mFrequencyRotationMinimum, 50);
            mChannelRotationDelaySpinner.setValueFactory(svf);
            mChannelRotationDelaySpinner.getValueFactory().valueProperty()
                .addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        }

        return mChannelRotationDelaySpinner;
    }

    private void updatePreferredTuners(Set<String> selectedNames)
    {
        getTunerCheckBoxContainer().getChildren().clear();
        mTunerCheckBoxes.clear();

        Set<String> allNames = new LinkedHashSet<>();
        if(mTunerManager != null)
        {
            allNames.addAll(mTunerManager.getPreferredTunerNames());
        }
        allNames.addAll(selectedNames);

        if(allNames.isEmpty())
        {
            Label emptyLabel = new Label("(No tuners detected)");
            emptyLabel.setDisable(true);
            getTunerCheckBoxContainer().getChildren().add(emptyLabel);
            return;
        }

        for(String tunerName : allNames)
        {
            CheckBox cb = new CheckBox(tunerName);
            cb.setSelected(selectedNames.contains(tunerName));
            cb.selectedProperty().addListener((obs, oldVal, newVal) -> modifiedProperty().set(true));
            mTunerCheckBoxes.add(cb);
            getTunerCheckBoxContainer().getChildren().add(cb);
        }
    }

    private VBox getTunerCheckBoxContainer()
    {
        if(mTunerCheckBoxContainer == null)
        {
            mTunerCheckBoxContainer = new VBox();
            mTunerCheckBoxContainer.setSpacing(4);
            mTunerCheckBoxContainer.setPadding(new Insets(4));
        }
        return mTunerCheckBoxContainer;
    }

    private ScrollPane getTunerScrollPane()
    {
        if(mTunerScrollPane == null)
        {
            mTunerScrollPane = new ScrollPane(getTunerCheckBoxContainer());
            mTunerScrollPane.setPrefWidth(280);
            mTunerScrollPane.setPrefHeight(135);
            mTunerScrollPane.setFitToWidth(true);
            mTunerScrollPane.setDisable(true);
        }
        return mTunerScrollPane;
    }

    private CheckBox getStrictTunerCheckBox()
    {
        if(mStrictTunerCheckBox == null)
        {
            mStrictTunerCheckBox = new CheckBox("Strict lock (only use checked tuners)");
            mStrictTunerCheckBox.setTooltip(new Tooltip(
                "When checked, this channel and its traffic channels will NEVER use unchecked tuners even if checked tuners are busy."));
            mStrictTunerCheckBox.setDisable(true);
            mStrictTunerCheckBox.selectedProperty().addListener((obs, oldVal, newVal) -> modifiedProperty().set(true));
        }
        return mStrictTunerCheckBox;
    }

    private FrequencyBox getPrimaryFrequencyBox()
    {
        if(mPrimaryFrequencyBox == null)
        {
            mPrimaryFrequencyBox = new FrequencyBox(mAllowMultipleFrequencies ? Buttons.ADD : Buttons.NONE);
            mFrequencyBoxes.add(mPrimaryFrequencyBox);
        }

        return mPrimaryFrequencyBox;
    }

    private VBox getFrequencyBoxContainer()
    {
        if(mFrequencyBoxContainer == null)
        {
            mFrequencyBoxContainer = new VBox();
            mFrequencyBoxContainer.setSpacing(5);
            mFrequencyBoxContainer.getChildren().addAll(getPrimaryFrequencyBox());
        }

        return mFrequencyBoxContainer;
    }

    public void setFrequencies(List<Long> frequencies)
    {
        resetFrequencyBoxes();

        for(int x = 0; x < frequencies.size(); x++)
        {
            if(x == 0)
            {
                getPrimaryFrequencyBox().getFrequencyField().set(frequencies.get(0));
            }
            else
            {
                FrequencyBox frequencyBox = addFrequencyBox();
                frequencyBox.getFrequencyField().set(frequencies.get(x));
            }
        }
    }

    public void setFrequency(Long frequency)
    {
        resetFrequencyBoxes();
        getPrimaryFrequencyBox().getFrequencyField().set(frequency);
    }

    public List<Long> getFrequencies()
    {
        List<Long> frequencies = new ArrayList<>();
        for(FrequencyBox frequencyBox: mFrequencyBoxes)
        {
            long frequency = frequencyBox.getFrequencyField().get();

            if(frequency > 0)
            {
                frequencies.add(frequency);
            }
        }

        return frequencies;
    }

    private void resetFrequencyBoxes()
    {
        getFrequencyBoxContainer().getChildren().clear();
        mFrequencyBoxes.clear();
        getFrequencyBoxContainer().getChildren().add(getPrimaryFrequencyBox());
        mFrequencyBoxes.add(getPrimaryFrequencyBox());
        getPrimaryFrequencyBox().getFrequencyField().set(0);
    }

    private FrequencyBox addFrequencyBox()
    {
        FrequencyBox frequencyBox = new FrequencyBox(Buttons.REMOVE);
        frequencyBox.disable(false);
        mFrequencyBoxes.add(frequencyBox);
        getFrequencyBoxContainer().getChildren().add(frequencyBox);
        return frequencyBox;
    }

    private void removeFrequencyBox(FrequencyBox toRemove)
    {
        getFrequencyBoxContainer().getChildren().remove(toRemove);
        mFrequencyBoxes.remove(toRemove);
        modifiedProperty().set(true);
    }

    public enum Buttons {ADD, REMOVE, NONE }

    public class FrequencyBox extends HBox
    {
        private FrequencyField mFrequencyField;
        private Button mAddButton;
        private Button mRemoveButton;

        public FrequencyBox(Buttons buttons)
        {
            setSpacing(10);
            getChildren().add(getFrequencyField());

            switch(buttons)
            {
                case ADD:
                    getChildren().add(getAddButton());
                    break;
                case REMOVE:
                    getChildren().add(getRemoveButton());
                    break;
            }
        }

        public void disable(boolean disable)
        {
            getFrequencyField().setDisable(disable);
            getAddButton().setDisable(disable);
            getRemoveButton().setDisable(disable);
        }

        public FrequencyField getFrequencyField()
        {
            if(mFrequencyField == null)
            {
                mFrequencyField = new FrequencyField();
                mFrequencyField.setDisable(true);
                mFrequencyField.textProperty().addListener(new ChangeListener<String>()
                {
                    @Override
                    public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue)
                    {
                        modifiedProperty().set(true);
                    }
                });
            }

            return mFrequencyField;
        }

        private Button getAddButton()
        {
            if(mAddButton == null)
            {
                mAddButton = new Button("Add");
                mAddButton.setAccessibleText("Add frequency");
                mAddButton.setDisable(true);
                mAddButton.setOnAction(event -> addFrequencyBox());
            }

            return mAddButton;
        }

        private Button getRemoveButton()
        {
            if(mRemoveButton == null)
            {
                mRemoveButton = new Button("Remove");
                mRemoveButton.setAccessibleText("Remove frequency");
                mRemoveButton.setDisable(true);
                mRemoveButton.setOnAction(event -> {
                    Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                        "Do you want to remove this frequency?", ButtonType.YES, ButtonType.NO);
                    confirm.setTitle("Remove Frequency");
                    confirm.setHeaderText("Remove frequency?");
                    confirm.initOwner(((Node)event.getTarget()).getScene().getWindow());
                    confirm.showAndWait().ifPresent(buttonType -> {
                        if(buttonType == ButtonType.YES)
                        {
                            removeFrequencyBox(FrequencyBox.this);
                        }
                    });
                });
            }

            return mRemoveButton;
        }
    }
}