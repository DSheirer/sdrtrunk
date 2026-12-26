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

import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.config.DecodeConfigFMDemodulator;
import javafx.beans.property.BooleanProperty;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import org.controlsfx.control.SegmentedButton;

/**
 * Channel bandwidth (12.5 or 25 kHz) selector for the editors of the decoders that use the FM demodulator module.
 *
 * Selecting a toggle while the control is hidden in a collapsed titled pane can leave nothing selected (see the
 * direction button in the LTR editor), so the control keeps the bandwidth that was set, returns it when no toggle is
 * selected, and selects it again with reselect() when the pane is expanded.
 */
public class FMChannelBandwidthButton extends SegmentedButton
{
    private final BooleanProperty mModifiedProperty;
    private Bandwidth mBandwidth = DecodeConfigFMDemodulator.DEFAULT_BANDWIDTH;

    /**
     * Constructs an instance
     * @param modifiedProperty of the editor, set when the user changes the bandwidth
     */
    public FMChannelBandwidthButton(BooleanProperty modifiedProperty)
    {
        mModifiedProperty = modifiedProperty;
        getStyleClass().add(STYLE_CLASS_DARK);
        setDisable(true);

        for(Bandwidth bandwidth: DecodeConfigFMDemodulator.BANDWIDTHS)
        {
            ToggleButton toggleButton = new ToggleButton(bandwidth.toString());
            toggleButton.setUserData(bandwidth);
            getButtons().add(toggleButton);
        }

        getToggleGroup().selectedToggleProperty().addListener((observable, oldValue, newValue) -> {
            if(newValue != null)
            {
                mBandwidth = (Bandwidth)newValue.getUserData();
            }

            mModifiedProperty.set(true);
        });
    }

    /**
     * Shows the bandwidth.  A null bandwidth shows the default, 12.5 kHz.
     */
    public void setBandwidth(Bandwidth bandwidth)
    {
        mBandwidth = DecodeConfigFMDemodulator.BANDWIDTHS.contains(bandwidth) ? bandwidth :
            DecodeConfigFMDemodulator.DEFAULT_BANDWIDTH;
        select(mBandwidth);
    }

    /**
     * Selected bandwidth, or the one that was set if no toggle is selected.
     */
    public Bandwidth getBandwidth()
    {
        Toggle selected = getToggleGroup().getSelectedToggle();
        return selected != null ? (Bandwidth)selected.getUserData() : mBandwidth;
    }

    /**
     * Selects the bandwidth that was set again if no toggle is selected, without marking the editor as modified.
     */
    public void reselect()
    {
        if(getToggleGroup().getSelectedToggle() == null)
        {
            boolean modified = mModifiedProperty.get();
            select(mBandwidth);
            mModifiedProperty.set(modified);
        }
    }

    private void select(Bandwidth bandwidth)
    {
        for(Toggle toggle: getToggleGroup().getToggles())
        {
            toggle.setSelected(toggle.getUserData() == bandwidth);
        }
    }
}
