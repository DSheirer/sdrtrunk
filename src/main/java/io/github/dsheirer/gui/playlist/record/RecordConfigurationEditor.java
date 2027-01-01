/*
 *
 *  * ******************************************************************************
 *  * Copyright (C) 2014-2020 Dennis Sheirer
 *  *
 *  * This program is free software: you can redistribute it and/or modify
 *  * it under the terms of the GNU General Public License as published by
 *  * the Free Software Foundation, either version 3 of the License, or
 *  * (at your option) any later version.
 *  *
 *  * This program is distributed in the hope that it will be useful,
 *  * but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  * GNU General Public License for more details.
 *  *
 *  * You should have received a copy of the GNU General Public License
 *  * along with this program.  If not, see <http://www.gnu.org/licenses/>
 *  * *****************************************************************************
 *
 *
 */

package io.github.dsheirer.gui.playlist.record;

import io.github.dsheirer.gui.control.AccessibleToggleSwitch;
import io.github.dsheirer.gui.control.IntegerFormatter;
import io.github.dsheirer.gui.playlist.Editor;
import io.github.dsheirer.gui.power.PowerMeter;
import io.github.dsheirer.record.BasebandRecordMode;
import io.github.dsheirer.record.RecorderType;
import io.github.dsheirer.record.config.RecordConfiguration;
import javafx.beans.binding.BooleanBinding;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import org.controlsfx.control.ToggleSwitch;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Selects channel recorders and the baseband recording mode (automatic, continuous, or manual threshold).
 */
public class RecordConfigurationEditor extends Editor<RecordConfiguration>
{
    private final IntegerFormatter mSquelch = new IntegerFormatter((int)PowerMeter.DEFAULT_MINIMUM_POWER,
        (int)PowerMeter.DEFAULT_MAXIMUM_POWER);
    private ComboBox<BasebandRecordMode> mModeComboBox;
    private TextField mSquelchField;
    private List<RecorderControl> mControls = new ArrayList<>();

    public RecordConfigurationEditor(Collection<RecorderType> types)
    {
        for(RecorderType type: types)
        {
            RecorderControl control = new RecorderControl(type);
            mControls.add(control);
            getChildren().add(control);
        }
    }

    @Override
    public void setItem(RecordConfiguration item)
    {
        if(item == null)
        {
            item = new RecordConfiguration();
        }

        super.setItem(item);

        if(mModeComboBox != null)
        {
            mModeComboBox.setValue(item.getBasebandRecordMode());
        }

        mSquelch.setValue(item.getBasebandSquelchDb());

        for(RecorderControl control: mControls)
        {
            control.getToggleSwitch().setDisable(false);
            control.getToggleSwitch().setSelected(item.getRecorders().contains(control.getRecorderType()));
        }

        modifiedProperty().set(false);
    }

    @Override
    public void save()
    {
        RecordConfiguration config = getItem();

        if(config == null)
        {
            config = new RecordConfiguration();
        }

        if(mModeComboBox != null)
        {
            BasebandRecordMode mode = mModeComboBox.getValue();

            if(mode == null)
            {
                mode = BasebandRecordMode.AUTOMATIC;
            }

            config.setBasebandRecordMode(mode);

            if(mode == BasebandRecordMode.MANUAL)
            {
                mSquelchField.commitValue();
                config.setBasebandSquelchDb(mSquelch.getValue());
            }
            else
            {
                config.setBasebandSquelchDb(null);
            }
        }

        config.clearRecorders();

        for(RecorderControl control: mControls)
        {
            if(control.getToggleSwitch().isSelected())
            {
                config.addRecorder(control.getRecorderType());
            }
        }

        setItem(config);
    }

    @Override
    public void dispose()
    {

    }

    public class RecorderControl extends GridPane
    {
        private RecorderType mRecorderType;
        private ToggleSwitch mToggleSwitch;

        public RecorderControl(RecorderType type)
        {
            mRecorderType = type;

            setPadding(new Insets(5,5,5,0));
            setHgap(10);

            GridPane.setConstraints(getToggleSwitch(), 0, 0);
            getChildren().add(getToggleSwitch());

            Label label = new Label(mRecorderType.getDisplayString());
            label.setLabelFor(getToggleSwitch());
            GridPane.setHalignment(label, HPos.LEFT);
            GridPane.setConstraints(label, 1, 0);
            getChildren().add(label);

            if(type == RecorderType.BASEBAND)
            {
                mModeComboBox = new ComboBox<>();
                mModeComboBox.getItems().addAll(BasebandRecordMode.values());
                mModeComboBox.setValue(BasebandRecordMode.AUTOMATIC);
                mModeComboBox.disableProperty().bind(getToggleSwitch().selectedProperty().not());
                mModeComboBox.valueProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));

                mSquelchField = new TextField();
                mSquelchField.setTextFormatter(mSquelch);
                mSquelchField.setPromptText("-110 to 0");
                mSquelchField.setPrefColumnCount(8);
                mSquelchField.disableProperty().bind(getToggleSwitch().selectedProperty().not());
                mSquelchField.textProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));

                Label squelchLabel = new Label("Threshold (dB)");
                squelchLabel.setLabelFor(mSquelchField);

                BooleanBinding manual = mModeComboBox.valueProperty().isEqualTo(BasebandRecordMode.MANUAL);
                squelchLabel.visibleProperty().bind(manual);
                squelchLabel.managedProperty().bind(manual);
                mSquelchField.visibleProperty().bind(manual);
                mSquelchField.managedProperty().bind(manual);

                add(mModeComboBox, 2, 0);
                add(squelchLabel, 3, 0);
                add(mSquelchField, 4, 0);
            }
        }

        private ToggleSwitch getToggleSwitch()
        {
            if(mToggleSwitch == null)
            {
                mToggleSwitch = new AccessibleToggleSwitch();
                mToggleSwitch.setDisable(true);
                mToggleSwitch.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
            }

            return mToggleSwitch;
        }

        public RecorderType getRecorderType()
        {
            return mRecorderType;
        }
    }
}
