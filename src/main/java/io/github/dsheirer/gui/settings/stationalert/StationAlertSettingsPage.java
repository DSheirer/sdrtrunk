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

package io.github.dsheirer.gui.settings.stationalert;

import io.github.dsheirer.gui.settings.SettingsPage;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.SettingsSection;
import io.github.dsheirer.module.decode.tonealert.MinitorAlertTone;
import io.github.dsheirer.module.decode.tonealert.StationAlertLog;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.io.File;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;

/**
 * Shared station alert settings: the recordings folder, how long recordings are kept, the transmission folder size
 * limit, and the alert sound file.  Tone frequencies and the other channel options are on the NBFM channel.
 */
public class StationAlertSettingsPage extends SettingsPage
{
    private TextField mDirectoryField;
    private Spinner<Integer> mRetentionSpinner;
    private Spinner<Integer> mTransmissionSpinner;
    private TextField mSoundField;

    public StationAlertSettingsPage(Settings settings)
    {
        super(SettingsPageType.STATION_ALERT, settings);

        SettingsSection recordings = addSection("Recordings");
        recordings.addHelp("One folder is shared by every station alert channel.  A channel that is already running " +
            "keeps the folder, retention and size limit it started with.  Start the channel again to use a change.  " +
            "The defaults match the Lane Station pager.");
        recordings.addRow("Recordings folder", directoryControls())
            .help("Leave the folder blank to use " + StationAlertLog.DEFAULT_DIRECTORY + ".");
        HBox retention = new HBox(6, getRetentionSpinner(), new Label("hours"));
        retention.setAlignment(Pos.CENTER_RIGHT);
        recordings.addRow("Keep recordings", retention)
            .defaultValue(getRetentionSpinner().valueProperty(), StationAlertLog.DEFAULT_RETENTION_HOURS,
                value -> getRetentionSpinner().getValueFactory().setValue(value))
            .help("Page recordings, tone logs and transmission recordings older than this are deleted.");
        HBox cap = new HBox(6, getTransmissionSpinner(), new Label("GB"));
        cap.setAlignment(Pos.CENTER_RIGHT);
        recordings.addRow("Transmission recordings limit", cap)
            .defaultValue(getTransmissionSpinner().valueProperty(), StationAlertLog.DEFAULT_TRANSMISSION_GIGABYTES,
                value -> getTransmissionSpinner().getValueFactory().setValue(value))
            .help("Oldest transmission recordings are removed when the transmissions folder reaches this size.");

        SettingsSection sound = addSection("Alert Sound");
        sound.addRow("Alert sound file", soundControls())
            .help("A WAV file played when a page is detected.  Leave blank to use " + MinitorAlertTone.ALERT_FILE +
                " when that file exists, otherwise the built-in pager alert.");
    }

    private HBox directoryControls()
    {
        if(mDirectoryField == null)
        {
            mDirectoryField = new TextField(Setting.APPLICATION_STATION_ALERT_DIRECTORY.get(""));
            mDirectoryField.setPrefWidth(320);
            mDirectoryField.setPromptText(StationAlertLog.DEFAULT_DIRECTORY.toString());
            mDirectoryField.focusedProperty().addListener((observable, oldValue, focused) -> {
                if(!focused)
                {
                    Setting.APPLICATION_STATION_ALERT_DIRECTORY.put(mDirectoryField.getText().trim());
                }
            });
        }

        Button browse = new Button("Choose...");
        browse.setOnAction(event -> {
            DirectoryChooser chooser = new DirectoryChooser();
            chooser.setTitle("Station Alert Recordings");
            File current = new File(mDirectoryField.getText().isBlank() ?
                StationAlertLog.DEFAULT_DIRECTORY.toString() : mDirectoryField.getText());

            if(current.isDirectory())
            {
                chooser.setInitialDirectory(current);
            }

            File chosen = chooser.showDialog(getScene() != null ? getScene().getWindow() : null);

            if(chosen != null)
            {
                mDirectoryField.setText(chosen.getAbsolutePath());
                Setting.APPLICATION_STATION_ALERT_DIRECTORY.put(chosen.getAbsolutePath());
            }
        });

        Button clear = new Button("Default");
        clear.setOnAction(event -> {
            mDirectoryField.setText("");
            Setting.APPLICATION_STATION_ALERT_DIRECTORY.put("");
        });

        HBox box = new HBox(6, mDirectoryField, browse, clear);
        box.setAlignment(Pos.CENTER_RIGHT);
        return box;
    }

    private HBox soundControls()
    {
        if(mSoundField == null)
        {
            mSoundField = new TextField(Setting.APPLICATION_STATION_ALERT_SOUND.get(""));
            mSoundField.setPrefWidth(320);
            mSoundField.setPromptText(MinitorAlertTone.ALERT_FILE.toString());
            mSoundField.focusedProperty().addListener((observable, oldValue, focused) -> {
                if(!focused)
                {
                    Setting.APPLICATION_STATION_ALERT_SOUND.put(mSoundField.getText().trim());
                }
            });
        }

        Button browse = new Button("Choose...");
        browse.setOnAction(event -> {
            FileChooser chooser = new FileChooser();
            chooser.setTitle("Station Alert Sound");
            chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("WAV audio", "*.wav"));
            File chosen = chooser.showOpenDialog(getScene() != null ? getScene().getWindow() : null);

            if(chosen != null)
            {
                mSoundField.setText(chosen.getAbsolutePath());
                Setting.APPLICATION_STATION_ALERT_SOUND.put(chosen.getAbsolutePath());
            }
        });

        Button clear = new Button("Default");
        clear.setOnAction(event -> {
            mSoundField.setText("");
            Setting.APPLICATION_STATION_ALERT_SOUND.put("");
        });

        HBox box = new HBox(6, mSoundField, browse, clear);
        box.setAlignment(Pos.CENTER_RIGHT);
        return box;
    }

    private Spinner<Integer> getRetentionSpinner()
    {
        if(mRetentionSpinner == null)
        {
            mRetentionSpinner = new Spinner<>(1, 24 * 30, StationAlertLog.configuredRetentionHours(), 1);
            mRetentionSpinner.setPrefWidth(80);
            mRetentionSpinner.valueProperty().addListener((observable, oldValue, newValue) -> {
                if(newValue != null)
                {
                    Setting.APPLICATION_STATION_ALERT_RETENTION_HOURS.putInt(newValue);
                }
            });
        }

        return mRetentionSpinner;
    }

    private Spinner<Integer> getTransmissionSpinner()
    {
        if(mTransmissionSpinner == null)
        {
            int gigabytes = Setting.APPLICATION_STATION_ALERT_TRANSMISSION_GIGABYTES.getInt(
                StationAlertLog.DEFAULT_TRANSMISSION_GIGABYTES);
            mTransmissionSpinner = new Spinner<>(1, 100, gigabytes > 0 ? gigabytes :
                StationAlertLog.DEFAULT_TRANSMISSION_GIGABYTES, 1);
            mTransmissionSpinner.setPrefWidth(80);
            mTransmissionSpinner.valueProperty().addListener((observable, oldValue, newValue) -> {
                if(newValue != null)
                {
                    Setting.APPLICATION_STATION_ALERT_TRANSMISSION_GIGABYTES.putInt(newValue);
                }
            });
        }

        return mTransmissionSpinner;
    }
}
