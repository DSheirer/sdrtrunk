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

package io.github.dsheirer.gui.playlist.streaming;

import io.github.dsheirer.audio.broadcast.BroadcastServerType;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerConfiguration;
import io.github.dsheirer.audio.broadcast.thinline.ThinlineRadioCoreConfiguration;
import io.github.dsheirer.gui.control.AccessibleToggleSwitch;
import io.github.dsheirer.playlist.PlaylistManager;
import java.util.List;
import javafx.geometry.HPos;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import org.controlsfx.control.ToggleSwitch;

/**
 * Thinline Radio Core stream configuration editor.
 *
 * The form matches the Rdio Scanner editor.  The API key field holds the Thinline Radio site key.  The site health
 * section turns on site health reporting to the Thinline Radio server and chooses which alerts it raises.
 */
public class ThinlineRadioCoreEditor extends RdioScannerEditor
{
    //Created on first use, since the base class constructor builds the editor pane before this class initializes
    private ToggleSwitch mSiteHealthSwitch;
    private CheckBox mAlertTunerCheckBox;
    private CheckBox mAlertControlCheckBox;
    private CheckBox mAlertOverflowCheckBox;
    private CheckBox mAlertOfflineCheckBox;
    private CheckBox mAlertUploaderCheckBox;
    private boolean mSiteHealthRowsAdded;

    /**
     * Constructs an instance
     * @param playlistManager for accessing the broadcast model
     */
    public ThinlineRadioCoreEditor(PlaylistManager playlistManager)
    {
        super(playlistManager);
    }

    @Override
    public BroadcastServerType getBroadcastServerType()
    {
        return BroadcastServerType.THINLINE_RADIO_CORE;
    }

    @Override
    protected String getHostLabel()
    {
        return "Thinline Radio URL";
    }

    @Override
    protected String getApiKeyLabel()
    {
        return "Site Key";
    }

    @Override
    public void setItem(RdioScannerConfiguration item)
    {
        super.setItem(item);

        getSiteHealthSwitch().setDisable(item == null);

        if(item instanceof ThinlineRadioCoreConfiguration core)
        {
            getSiteHealthSwitch().setSelected(core.isSiteHealth());
            getAlertTunerCheckBox().setSelected(core.isAlertTuner());
            getAlertControlCheckBox().setSelected(core.isAlertControl());
            getAlertOverflowCheckBox().setSelected(core.isAlertOverflow());
            getAlertOfflineCheckBox().setSelected(core.isAlertOffline());
            getAlertUploaderCheckBox().setSelected(core.isAlertUploader());
        }
        else
        {
            getSiteHealthSwitch().setSelected(false);

            for(CheckBox checkBox: getAlertCheckBoxes())
            {
                checkBox.setSelected(true);
            }
        }

        updateAlertCheckBoxes();
        modifiedProperty().set(false);
    }

    @Override
    public void save()
    {
        if(getItem() instanceof ThinlineRadioCoreConfiguration core)
        {
            core.setSiteHealth(getSiteHealthSwitch().isSelected());
            core.setAlertTuner(getAlertTunerCheckBox().isSelected());
            core.setAlertControl(getAlertControlCheckBox().isSelected());
            core.setAlertOverflow(getAlertOverflowCheckBox().isSelected());
            core.setAlertOffline(getAlertOfflineCheckBox().isSelected());
            core.setAlertUploader(getAlertUploaderCheckBox().isSelected());
        }

        super.save();
    }

    @Override
    protected GridPane getEditorPane()
    {
        GridPane editorPane = super.getEditorPane();

        if(!mSiteHealthRowsAdded)
        {
            mSiteHealthRowsAdded = true;
            int row = editorPane.getRowCount();

            Label siteHealthLabel = new Label("Site Health");
            siteHealthLabel.setLabelFor(getSiteHealthSwitch());
            GridPane.setHalignment(siteHealthLabel, HPos.RIGHT);
            GridPane.setConstraints(siteHealthLabel, 0, row);
            editorPane.getChildren().add(siteHealthLabel);

            GridPane.setConstraints(getSiteHealthSwitch(), 1, row);
            editorPane.getChildren().add(getSiteHealthSwitch());

            Label alertsLabel = new Label("Health Alerts");
            GridPane.setHalignment(alertsLabel, HPos.RIGHT);
            GridPane.setConstraints(alertsLabel, 0, ++row);
            editorPane.getChildren().add(alertsLabel);

            HBox alertsBox = new HBox(10);
            alertsBox.getChildren().addAll(getAlertCheckBoxes());
            GridPane.setConstraints(alertsBox, 1, row, 3, 1);
            editorPane.getChildren().add(alertsBox);
        }

        return editorPane;
    }

    /**
     * Enables the alert choices only while site health reporting is turned on.
     */
    private void updateAlertCheckBoxes()
    {
        boolean disable = getItem() == null || !getSiteHealthSwitch().isSelected();

        for(CheckBox checkBox: getAlertCheckBoxes())
        {
            checkBox.setDisable(disable);
        }
    }

    private ToggleSwitch getSiteHealthSwitch()
    {
        if(mSiteHealthSwitch == null)
        {
            mSiteHealthSwitch = new AccessibleToggleSwitch();
            mSiteHealthSwitch.setDisable(true);
            mSiteHealthSwitch.setTooltip(new Tooltip("Reports this site's tuners, channels and Thinline Radio " +
                "streams to the Thinline Radio server.  Streams that share a server send one report."));
            mSiteHealthSwitch.selectedProperty().addListener((observable, oldValue, newValue) -> {
                modifiedProperty().set(true);
                updateAlertCheckBoxes();
            });
        }

        return mSiteHealthSwitch;
    }

    private List<CheckBox> getAlertCheckBoxes()
    {
        return List.of(getAlertTunerCheckBox(), getAlertControlCheckBox(), getAlertOverflowCheckBox(),
            getAlertOfflineCheckBox(), getAlertUploaderCheckBox());
    }

    private CheckBox getAlertTunerCheckBox()
    {
        if(mAlertTunerCheckBox == null)
        {
            mAlertTunerCheckBox = createAlertCheckBox("Tuner error");
        }

        return mAlertTunerCheckBox;
    }

    private CheckBox getAlertControlCheckBox()
    {
        if(mAlertControlCheckBox == null)
        {
            mAlertControlCheckBox = createAlertCheckBox("Control channel lost");
        }

        return mAlertControlCheckBox;
    }

    private CheckBox getAlertOverflowCheckBox()
    {
        if(mAlertOverflowCheckBox == null)
        {
            mAlertOverflowCheckBox = createAlertCheckBox("Sample overflow");
        }

        return mAlertOverflowCheckBox;
    }

    private CheckBox getAlertOfflineCheckBox()
    {
        if(mAlertOfflineCheckBox == null)
        {
            mAlertOfflineCheckBox = createAlertCheckBox("Offline");
        }

        return mAlertOfflineCheckBox;
    }

    private CheckBox getAlertUploaderCheckBox()
    {
        if(mAlertUploaderCheckBox == null)
        {
            mAlertUploaderCheckBox = createAlertCheckBox("Upload stream error");
        }

        return mAlertUploaderCheckBox;
    }

    private CheckBox createAlertCheckBox(String text)
    {
        CheckBox checkBox = new CheckBox(text);
        checkBox.setDisable(true);
        checkBox.selectedProperty().addListener((observable, oldValue, newValue) -> modifiedProperty().set(true));
        return checkBox;
    }
}
