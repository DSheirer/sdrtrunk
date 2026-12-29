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

package io.github.dsheirer.source.tuner.pluto;

import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import io.github.dsheirer.source.tuner.ui.GainSlider;
import io.github.dsheirer.source.tuner.ui.TunerEditor;
import io.github.dsheirer.source.tuner.ui.TunerSection;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;

/**
 * Editor for port 2 (RX2) of a PlutoSDR that uses both receive ports: receiver 2's gain.  The frequency, PPM and sample
 * rate are shared with port 1.
 */
public class PlutoPort2TunerEditor extends TunerEditor<PlutoPort2Tuner, PlutoPort2TunerConfiguration>
{
    private ComboBox<PlutoGainMode> mGainModeCombo;
    private GainSlider mGainSlider;
    private PlutoStreamView mStreamView;

    /**
     * Constructs an instance
     * @param settings for wide-band recordings
     * @param tunerManager for saving tuner configuration
     * @param discoveredTuner for port 2
     */
    public PlutoPort2TunerEditor(Settings settings, TunerManager tunerManager, DiscoveredTuner discoveredTuner)
    {
        super(settings, tunerManager, discoveredTuner);
        init();
        refresh();
    }

    @Override
    public long getMinimumTunableFrequency()
    {
        return hasTuner() ? getTuner().getController().getPort1().getMinimumTunableFrequency() :
                PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ;
    }

    @Override
    public long getMaximumTunableFrequency()
    {
        return hasTuner() ? getTuner().getController().getPort1().getMaximumTunableFrequency() :
                PlutoTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ;
    }

    private void init()
    {
        Label note = new Label("Port 2 of the PlutoSDR.  It shares port 1's frequency, PPM and sample rate (set " +
                "the sample rate on port 1): a port can only retune while the other has no channels.");
        note.setWrapText(true);
        getTuningSection().addFullRow(note);

        TunerSection gain = addSection("Gain (RX2)");
        gain.addRow("Mode", getGainModeCombo());
        gain.addRow("Gain", getGainSlider());
        gain.addRow("Now", getStreamView().getGainLabel());
        addOptimizeGainRow(gain);

        TunerSection usb = addSection("USB Stream (both ports)");
        usb.addRow("USB Load", getStreamView().getLoadRow());
        usb.addRow("Sample Rate", getStreamView().getRateLabel());
        usb.addRow("Drops", getStreamView().getDropsLabel());
    }

    private PlutoStreamView getStreamView()
    {
        if(mStreamView == null)
        {
            mStreamView = new PlutoStreamView(() -> hasTuner() ?
                    getTuner().getController().getPort1().getStreamStatistics() : null, () -> hasStartedTuner() ?
                    String.format("RX2 %.0f dB", getTuner().getController().getPort1().readCurrentGain(1)) : null);
        }

        return mStreamView;
    }

    private boolean hasStartedTuner()
    {
        return hasTuner() && getTuner().getController().getGainMode() != null;
    }

    /**
     * Configuration of the PlutoSDR (port 1), which holds receiver 2's gain settings.
     */
    private PlutoTunerConfiguration getPort1Configuration()
    {
        if(getDiscoveredTuner() instanceof DiscoveredPlutoPort2Tuner port2)
        {
            TunerConfiguration configuration = port2.getPort1().getTunerConfiguration();

            if(configuration instanceof PlutoTunerConfiguration plutoConfiguration)
            {
                return plutoConfiguration;
            }
        }

        return null;
    }

    /**
     * Auto-PPM runs on port 1 only: both ports share one frequency correction, and decoders on both ports adjusting
     * it would fight each other.
     */
    @Override
    protected void updateTuningControls()
    {
        super.updateTuningControls();
        getAutoPPMCheckBox().setSelected(false);
        getAutoPPMCheckBox().setDisable(true);
        getAutoPPMCheckBox().setTooltip(new Tooltip("Both ports share one PPM correction, so auto-PPM runs on port " +
                "1 only.  Its correction applies to both ports."));
    }

    @Override
    protected void tunerStatusUpdated()
    {
        if(hasStartedTuner())
        {
            PlutoPort2TunerController controller = getTuner().getController();
            getGainModeCombo().getItems().setAll(controller.getPort1().getGainModes());
            getGainModeCombo().setValue(controller.getGainMode());
            getGainModeCombo().setDisable(false);
            getGainSlider().setValue(controller.getGain());
            updateGainSlider();
        }
        else
        {
            getGainModeCombo().getItems().clear();
            getGainModeCombo().setDisable(true);
            getGainSlider().setDisable(true);
        }

        getStreamView().update();
    }

    private void updateGainSlider()
    {
        getGainSlider().setDisable(!hasStartedTuner() || getGainModeCombo().getValue() != PlutoGainMode.MANUAL);
    }

    private ComboBox<PlutoGainMode> getGainModeCombo()
    {
        if(mGainModeCombo == null)
        {
            mGainModeCombo = new ComboBox<>();
            mGainModeCombo.setMaxWidth(Double.MAX_VALUE);
            mGainModeCombo.setDisable(true);
            mGainModeCombo.setTooltip(new Tooltip("Gain control of receiver 2: manual, or automatic gain control"));
            mGainModeCombo.setOnAction(e -> {
                PlutoGainMode mode = mGainModeCombo.getValue();

                if(hasTuner() && !isLoading() && mode != null &&
                    applyToTuner("RX2 gain mode [" + mode + "]", () -> getTuner().getController().setGainMode(mode)))
                {
                    saveGain();
                }

                updateGainSlider();
            });
        }

        return mGainModeCombo;
    }

    private GainSlider getGainSlider()
    {
        if(mGainSlider == null)
        {
            mGainSlider = new GainSlider(PlutoTunerController.GAIN_MINIMUM, PlutoTunerController.GAIN_MAXIMUM,
                    PlutoTunerController.GAIN_DEFAULT);
            mGainSlider.setDisable(true);
            mGainSlider.setTooltip("Manual gain of receiver 2.  Select the Manual gain mode to use it.");
            mGainSlider.setFormatter(value -> value + " dB");
            mGainSlider.setOnChange(gain -> {
                if(hasTuner() && !isLoading() &&
                    applyToTuner("RX2 gain", () -> getTuner().getController().setGain(gain)))
                {
                    saveGain();
                }
            });
        }

        return mGainSlider;
    }

    /**
     * Saves receiver 2's gain settings.  Only the gain controls and a finished gain optimization do this, and not
     * {@link #save()}, so that saving another setting doesn't save a gain that the optimizer is only trying out.
     */
    private void saveGain()
    {
        PlutoTunerConfiguration port1 = getPort1Configuration();

        if(port1 != null && hasStartedTuner())
        {
            port1.setRx2GainMode(getTuner().getController().getGainMode());
            port1.setRx2Gain(getTuner().getController().getGain());
            //Saves every tuner configuration, including port 1's
            saveConfiguration();
        }
    }

    @Override
    protected void saveOptimizedGain()
    {
        saveGain();
    }

    @Override
    public void save()
    {
        if(hasConfiguration() && !isLoading())
        {
            saveCommonSettings(getConfiguration());
            PlutoTunerConfiguration port1 = getPort1Configuration();

            if(port1 != null && hasStartedTuner())
            {
                //Port 1 sets the shared frequency and PPM at startup
                PlutoTunerController controller = getTuner().getController().getPort1();
                port1.setFrequency(controller.getFrequency());
                port1.setFrequencyCorrection(controller.getFrequencyCorrection());
            }

            //Saves every tuner configuration, including port 1's
            saveConfiguration();
        }
    }
}
