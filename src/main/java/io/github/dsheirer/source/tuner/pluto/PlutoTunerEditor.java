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
import io.github.dsheirer.source.tuner.manager.DiscoveredTuner;
import io.github.dsheirer.source.tuner.manager.TunerManager;
import io.github.dsheirer.source.tuner.ui.GainSlider;
import io.github.dsheirer.source.tuner.ui.TunerEditor;
import io.github.dsheirer.source.tuner.ui.TunerSection;
import io.github.dsheirer.util.ThreadPool;
import java.util.List;
import java.util.function.Function;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tooltip;
import javafx.util.StringConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * PlutoSDR tuner editor: sample rate, receive ports, gain, the USB stream view and the AD9363's advanced settings.
 * With both ports in use, this is port 1, and port 2 has its own editor ({@link PlutoPort2TunerEditor}).
 */
public class PlutoTunerEditor extends TunerEditor<PlutoTuner, PlutoTunerConfiguration>
{
    private static final String SAMPLE_RATE_TOOLTIP = "Sample rate of both ports.  Rates above 6 MHz (3 MHz with " +
            "both ports) may drop samples, depending on the computer and USB controller: watch the USB Stream section.";
    private static final String REFERENCE_TOOLTIP = "Corrects the Pluto's crystal in the Pluto itself (xo_correction), " +
            "so the sample rate is corrected too.  Positive when the crystal runs fast.  This Pluto accepts %.2f to " +
            "%.2f PPM.  The Pluto only moves about 0.5 PPM at a time, so a larger change is made in steps while the " +
            "stream pauses for a moment.  Use this or the PPM under Frequency Correction, not both.  To keep a correction in the Pluto itself across power cycles: " +
            "ssh root@192.168.2.1, fw_setenv xo_correction <Hz>, reboot.";
    private static final String GAIN_TOOLTIP = "Manual receive gain.  Select the Manual gain mode to use it.";
    private static final String SINGLE_RECEIVER_NOTE = "This Pluto has one receiver.  To use port 2, set it to " +
            "AD9361 two-receiver mode once (ssh root@192.168.2.1, password analog):  fw_setenv attr_name compatible;  " +
            "fw_setenv attr_val ad9361;  fw_setenv compatible ad9361;  fw_setenv mode 2r2t;  reboot.  Check with " +
            "fw_printenv mode.  A Rev B Pluto has no second receive connector.";
    private ComboBox<PlutoSampleRate> mSampleRateCombo;
    private ComboBox<PlutoPortMode> mPortModeCombo;
    private Label mPortNote;
    private ComboBox<PlutoGainMode> mGainModeCombo;
    private GainSlider mGainSlider;
    private PlutoStreamView mStreamView;
    private CheckBox mBandwidthAutoCheckBox;
    private Spinner<Double> mBandwidthSpinner;
    private ComboBox<String> mRfPortCombo;
    private CheckBox mQuadratureCheckBox;
    private CheckBox mRfDcCheckBox;
    private CheckBox mBasebandDcCheckBox;
    private Spinner<Double> mReferenceSpinner;
    private static final Logger LOG = LoggerFactory.getLogger(PlutoTunerEditor.class);
    private Label mAdvancedStatusLabel;
    private boolean mApplyingAdvanced;
    private ComboBox<Integer> mBufferSizeCombo;
    private ComboBox<Integer> mKernelBuffersCombo;

    /**
     * Constructs an instance
     * @param settings for wide-band recordings
     * @param tunerManager for saving tuner configuration
     * @param discoveredTuner for the optionally usable PlutoSDR tuner and controller
     */
    public PlutoTunerEditor(Settings settings, TunerManager tunerManager, DiscoveredTuner discoveredTuner)
    {
        super(settings, tunerManager, discoveredTuner);
        init();
        refresh();
    }

    @Override
    public long getMinimumTunableFrequency()
    {
        return hasTuner() ? getTuner().getController().getMinimumTunableFrequency() :
                PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ;
    }

    @Override
    public long getMaximumTunableFrequency()
    {
        return hasTuner() ? getTuner().getController().getMaximumTunableFrequency() :
                PlutoTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ;
    }

    private void init()
    {
        getTuningSection().addRow("Sample Rate", getSampleRateCombo());
        getTuningSection().addRow("Ports", getPortModeCombo());
        getTuningSection().addFullRow(getPortNote());

        TunerSection gain = addSection("Gain");
        gain.addRow("Mode", getGainModeCombo());
        gain.addRow("Gain", getGainSlider());
        gain.addRow("Now", getStreamView().getGainLabel());
        addOptimizeGainRow(gain);

        TunerSection usb = addSection("USB Stream");
        usb.addRow("USB Load", getStreamView().getLoadRow());
        usb.addRow("Sample Rate", getStreamView().getRateLabel());
        usb.addRow("Drops", getStreamView().getDropsLabel());
        usb.addRow("Buffer", getBufferSizeCombo());
        usb.addRow("Queued Buffers", getKernelBuffersCombo());

        TunerSection advanced = addSection("Advanced (AD9363)");
        advanced.addRow("RF Bandwidth", getBandwidthSpinner(), getBandwidthAutoCheckBox());
        advanced.addRow("RF Input", getRfPortCombo());
        advanced.addRow("Tracking", getQuadratureCheckBox());
        advanced.addRow("", getRfDcCheckBox());
        advanced.addRow("", getBasebandDcCheckBox());
        advanced.addRow("Crystal PPM", getReferenceSpinner());
        advanced.addRow("", getAdvancedStatusLabel());
    }

    /**
     * Shows why an advanced setting was refused.  A label instead of a dialog: a dialog takes the mouse release
     * from a spinner arrow, which then keeps stepping (and failing) on its own.
     */
    private Label getAdvancedStatusLabel()
    {
        if(mAdvancedStatusLabel == null)
        {
            mAdvancedStatusLabel = new Label();
            mAdvancedStatusLabel.setWrapText(true);
            mAdvancedStatusLabel.setMaxWidth(420);
            mAdvancedStatusLabel.setStyle("-fx-text-fill: #e05050;");
            mAdvancedStatusLabel.setVisible(false);
        }

        return mAdvancedStatusLabel;
    }

    private void setAdvancedStatus(String text)
    {
        boolean show = text != null && !text.isBlank();
        getAdvancedStatusLabel().setText(show ? text : "");
        getAdvancedStatusLabel().setVisible(show);
    }

    private PlutoStreamView getStreamView()
    {
        if(mStreamView == null)
        {
            mStreamView = new PlutoStreamView(() -> hasTuner() ? getTuner().getController().getStreamStatistics() :
                    null, this::getCurrentGainText);
        }

        return mStreamView;
    }

    /**
     * Gain that the AD9363 is using now, which the AGC modes change, for the receiver(s) of this tuner.
     */
    private String getCurrentGainText()
    {
        if(!hasStartedTuner())
        {
            return null;
        }

        PlutoTunerController controller = getTuner().getController();
        PlutoPortMode mode = controller.getPortMode();
        StringBuilder sb = new StringBuilder();

        if(mode.usesRx1())
        {
            sb.append(String.format("RX1 %.0f dB", controller.readCurrentGain(0)));
        }

        if(mode.usesRx2())
        {
            sb.append(sb.isEmpty() ? "" : "   ").append(String.format("RX2 %.0f dB", controller.readCurrentGain(1)));
        }

        return sb.toString();
    }

    @Override
    protected void tunerStatusUpdated()
    {
        if(hasStartedTuner())
        {
            PlutoTunerController controller = getTuner().getController();
            getSampleRateCombo().getItems().setAll(controller.getSampleRates());
            getSampleRateCombo().setValue(controller.getPlutoSampleRate());
            updateSharedControls();
            getPortModeCombo().getItems().setAll(controller.getPortModes());
            getPortModeCombo().setValue(controller.getPortMode());
            getPortNote().setText(controller.hasSecondReceiver() ? getPortModeText(controller.getPortMode()) :
                    SINGLE_RECEIVER_NOTE);
            getGainModeCombo().getItems().setAll(controller.getGainModes());
            getGainModeCombo().setValue(controller.getGainMode());
            getGainModeCombo().setDisable(false);
            getGainSlider().setValue(controller.getGain());
            updateGainSlider();

            long bandwidth = controller.getRfBandwidth();
            getBandwidthAutoCheckBox().setSelected(bandwidth == 0);
            getBandwidthAutoCheckBox().setDisable(false);
            getBandwidthSpinner().getValueFactory().setValue((bandwidth > 0 ? bandwidth :
                    controller.getCurrentSampleRate()) / 1e6);
            getBandwidthSpinner().setDisable(bandwidth == 0);
            getRfPortCombo().getItems().setAll(controller.getRfPorts());
            getRfPortCombo().setDisable(controller.getRfPorts().isEmpty());
            getQuadratureCheckBox().setDisable(false);
            getRfDcCheckBox().setDisable(false);
            getBasebandDcCheckBox().setDisable(false);
            double[] range = controller.getReferencePpmRange();

            if(range != null && getReferenceSpinner().getValueFactory() instanceof
                    SpinnerValueFactory.DoubleSpinnerValueFactory factory)
            {
                factory.setMin(range[0]);
                factory.setMax(range[1]);
                getReferenceSpinner().setTooltip(new Tooltip(String.format(REFERENCE_TOOLTIP, range[0], range[1])));
            }

            getReferenceSpinner().setDisable(range == null);
            showAdvancedSettings(controller);
            getBufferSizeCombo().setValue(controller.getBufferSampleCount());
            getBufferSizeCombo().setDisable(false);
            getKernelBuffersCombo().setValue(controller.getKernelBufferCount());
            getKernelBuffersCombo().setDisable(false);
        }
        else
        {
            getSampleRateCombo().getItems().clear();
            getSampleRateCombo().setDisable(true);
            getPortModeCombo().getItems().clear();
            getPortModeCombo().setDisable(true);
            getPortNote().setText("");
            getGainModeCombo().getItems().clear();
            getGainModeCombo().setDisable(true);
            getGainSlider().setDisable(true);
            getBandwidthAutoCheckBox().setDisable(true);
            getBandwidthSpinner().setDisable(true);
            getRfPortCombo().setDisable(true);
            getQuadratureCheckBox().setDisable(true);
            getRfDcCheckBox().setDisable(true);
            getBasebandDcCheckBox().setDisable(true);
            getReferenceSpinner().setDisable(true);
            getBufferSizeCombo().setDisable(true);
            getKernelBuffersCombo().setDisable(true);
        }

        getStreamView().update();
    }

    /**
     * Shows the advanced settings that the Pluto reports, without applying them again.
     */
    private void showAdvancedSettings(PlutoTunerController controller)
    {
        boolean loading = isLoading();
        setLoading(true);

        try
        {
            getRfPortCombo().setValue(controller.getRfPort());
            getQuadratureCheckBox().setSelected(controller.isQuadratureTracking());
            getRfDcCheckBox().setSelected(controller.isRfDcTracking());
            getBasebandDcCheckBox().setSelected(controller.isBasebandDcTracking());
            getReferenceSpinner().getValueFactory().setValue(controller.getReferencePpm());
        }
        finally
        {
            setLoading(loading);
        }
    }

    /**
     * Applies an advanced setting, then shows what the Pluto reports, so that a refused setting snaps back.
     * @return true if it was applied
     */
    private boolean applyAdvanced(String description, TunerAction action)
    {
        if(!hasStartedTuner() || isLoading() || mApplyingAdvanced)
        {
            return false;
        }

        mApplyingAdvanced = true;
        boolean applied = false;

        try
        {
            action.run();
            applied = true;
            setAdvancedStatus(null);
        }
        catch(Exception e)
        {
            LOG.warn("PlutoSDR - couldn't apply the " + description + " setting - " + e.getMessage());
            setAdvancedStatus("Couldn't apply the " + description + " setting - " + e.getMessage());
        }
        finally
        {
            PlutoTunerController controller = getTuner().getController();
            controller.readAdvancedSettings();
            showAdvancedSettings(controller);
            mApplyingAdvanced = false;
        }

        if(applied)
        {
            save();
        }

        return applied;
    }

    private static String getPortModeText(PlutoPortMode mode)
    {
        return switch(mode)
        {
            case RX1 -> "Receiving on port 1 (RX1).";
            case RX2 -> "Receiving on port 2 (RX2).  The gain below is RX2's.";
            case BOTH -> "Port 2 is a second tuner (PlutoSDR ... RX2) with its own gain.  Both ports share this " +
                    "tuner's frequency, PPM and sample rate: a port can only retune while the other has no channels.";
        };
    }

    /**
     * Indicates if the tuner is started, which is when the controller knows the gain mode.
     */
    private boolean hasStartedTuner()
    {
        return hasTuner() && getTuner().getController().getGainMode() != null;
    }

    /**
     * Enables the gain slider only in manual gain mode, since the AGC modes set the gain themselves.
     */
    private void updateGainSlider()
    {
        getGainSlider().setDisable(!hasStartedTuner() || getGainModeCombo().getValue() != PlutoGainMode.MANUAL);
    }

    private ComboBox<PlutoSampleRate> getSampleRateCombo()
    {
        if(mSampleRateCombo == null)
        {
            mSampleRateCombo = new ComboBox<>();
            mSampleRateCombo.setMaxWidth(Double.MAX_VALUE);
            mSampleRateCombo.setDisable(true);
            mSampleRateCombo.setTooltip(new Tooltip(SAMPLE_RATE_TOOLTIP));
            mSampleRateCombo.setOnAction(e -> {
                PlutoSampleRate rate = mSampleRateCombo.getValue();

                if(hasTuner() && !isLoading() && rate != null &&
                    applyToTuner("sample rate [" + rate + "]", () -> getTuner().getController().setSampleRate(rate)))
                {
                    adjustForSampleRate(rate.getRate());
                    save();
                }
                else
                {
                    showControllerValue(mSampleRateCombo, PlutoTunerController::getPlutoSampleRate);
                }
            });
        }

        return mSampleRateCombo;
    }

    private ComboBox<PlutoPortMode> getPortModeCombo()
    {
        if(mPortModeCombo == null)
        {
            mPortModeCombo = new ComboBox<>();
            mPortModeCombo.setMaxWidth(Double.MAX_VALUE);
            mPortModeCombo.setDisable(true);
            mPortModeCombo.setTooltip(new Tooltip("Receive on port 1, port 2, or both.  With both, port 2 is a second " +
                    "tuner on the same frequency range, for a second antenna.  The tuner restarts to change ports."));
            mPortModeCombo.setOnAction(e -> {
                PlutoPortMode mode = mPortModeCombo.getValue();

                if(hasStartedTuner() && !isLoading() && mode != null && mode != getTuner().getController().getPortMode())
                {
                    //Port 2's channels would be stopped as well.  The controls follow its lock, but it can change
                    //just before the choice is made.
                    if(getTuner().getController().isInUse())
                    {
                        showControllerValue(mPortModeCombo, PlutoTunerController::getPortMode);
                        updateSharedControls();
                        showError("Can't change the ports while either port has channels or is reserved");
                        return;
                    }

                    //Port 2's tuner is added and removed when the tuner starts, so save the mode and restart the tuner
                    getConfiguration().setPortMode(mode);
                    save();
                    DiscoveredTuner discoveredTuner = getDiscoveredTuner();
                    mPortModeCombo.setDisable(true);
                    ThreadPool.CACHED.submit(() -> {
                        try
                        {
                            discoveredTuner.setEnabled(false);
                            discoveredTuner.setEnabled(true);
                        }
                        catch(Throwable t)
                        {
                            LOG.error("PlutoSDR - error restarting the tuner to change ports", t);
                        }
                    });
                }
            });
        }

        return mPortModeCombo;
    }

    private Label getPortNote()
    {
        if(mPortNote == null)
        {
            mPortNote = new Label();
            mPortNote.setWrapText(true);
        }

        return mPortNote;
    }

    private ComboBox<PlutoGainMode> getGainModeCombo()
    {
        if(mGainModeCombo == null)
        {
            mGainModeCombo = new ComboBox<>();
            mGainModeCombo.setMaxWidth(Double.MAX_VALUE);
            mGainModeCombo.setDisable(true);
            mGainModeCombo.setTooltip(new Tooltip("Gain control: manual, or automatic gain control (AGC) with a slow " +
                    "attack for steady signals (default), a fast attack for bursty signals, or hybrid"));
            mGainModeCombo.setOnAction(e -> {
                PlutoGainMode mode = mGainModeCombo.getValue();

                if(hasTuner() && !isLoading() && mode != null &&
                    applyToTuner("gain mode [" + mode + "]", () -> getTuner().getController().setGainMode(mode)))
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
            mGainSlider.setTooltip(GAIN_TOOLTIP + "  The AD9363 limits it to 73 dB below 1.3 GHz, 71 dB to 4 GHz " +
                    "and 62 dB above 4 GHz.");
            mGainSlider.setFormatter(value -> value + " dB");
            mGainSlider.setOnChange(gain -> {
                if(hasTuner() && !isLoading() &&
                    applyToTuner("gain", () -> getTuner().getController().setGain(gain)))
                {
                    saveGain();
                }
            });
        }

        return mGainSlider;
    }

    private CheckBox getBandwidthAutoCheckBox()
    {
        if(mBandwidthAutoCheckBox == null)
        {
            mBandwidthAutoCheckBox = new CheckBox("Follow sample rate");
            mBandwidthAutoCheckBox.setDisable(true);
            mBandwidthAutoCheckBox.setTooltip(new Tooltip("Set the analog filter to the sample rate (recommended)"));
            mBandwidthAutoCheckBox.setOnAction(e -> {
                boolean auto = mBandwidthAutoCheckBox.isSelected();
                getBandwidthSpinner().setDisable(auto);

                if(hasTuner() && !isLoading())
                {
                    long bandwidth = auto ? 0 : Math.round(getBandwidthSpinner().getValue() * 1e6);

                    if(applyToTuner("RF bandwidth", () -> getTuner().getController().setRfBandwidth(bandwidth)))
                    {
                        save();
                    }
                }
            });
        }

        return mBandwidthAutoCheckBox;
    }

    private Spinner<Double> getBandwidthSpinner()
    {
        if(mBandwidthSpinner == null)
        {
            mBandwidthSpinner = createSpinner(0.2, 56.0, 5.0, 0.1, "%.2f MHz");
            mBandwidthSpinner.setTooltip(new Tooltip("Analog low-pass filter bandwidth of the receivers (0.2 to 56 " +
                    "MHz).  Narrower than the sample rate rejects strong signals just outside it."));
            mBandwidthSpinner.valueProperty().addListener((observable, oldValue, value) -> {
                if(hasTuner() && !isLoading() && value != null && !getBandwidthAutoCheckBox().isSelected())
                {
                    applyAdvanced("RF bandwidth", () -> getTuner().getController()
                        .setRfBandwidth(Math.round(value * 1e6)));
                }
            });
        }

        return mBandwidthSpinner;
    }

    private ComboBox<String> getRfPortCombo()
    {
        if(mRfPortCombo == null)
        {
            mRfPortCombo = new ComboBox<>();
            mRfPortCombo.setMaxWidth(Double.MAX_VALUE);
            mRfPortCombo.setDisable(true);
            mRfPortCombo.setTooltip(new Tooltip("AD9363 RF input, for both receivers.  The Pluto's receive " +
                    "connectors are wired to A_BALANCED: the other inputs are only for boards with those pins wired."));
            mRfPortCombo.setConverter(new StringConverter<>()
            {
                @Override
                public String toString(String port)
                {
                    return port == null ? "" : port + "  -  " + getRfPortHint(port);
                }

                @Override
                public String fromString(String text)
                {
                    return text == null ? null : text.split("\\s+")[0];
                }
            });
            mRfPortCombo.setOnAction(e -> {
                String port = mRfPortCombo.getValue();

                if(hasStartedTuner() && !isLoading() && port != null &&
                    !port.equals(getTuner().getController().getRfPort()))
                {
                    applyAdvanced("RF input [" + port + "]", () -> getTuner().getController().setRfPort(port));
                }
            });
        }

        return mRfPortCombo;
    }

    /**
     * When an AD9363 RF input can be used.
     */
    static String getRfPortHint(String port)
    {
        return switch(port)
        {
            case "A_BALANCED" -> "Pluto RX connectors (use this)";
            case "B_BALANCED", "C_BALANCED" -> "not wired on a Pluto; modified boards only";
            case "A_N", "A_P", "B_N", "B_P", "C_N", "C_P" -> "one side of a balanced input; modified boards only";
            case "TX_MONITOR1", "TX_MONITOR2", "TX_MONITOR1_2" -> "only while transmitting in TX monitor mode";
            default -> "see the AD9361 documentation";
        };
    }

    private CheckBox getQuadratureCheckBox()
    {
        if(mQuadratureCheckBox == null)
        {
            mQuadratureCheckBox = createTrackingCheckBox("IQ imbalance (quadrature)", "Removes the image of strong " +
                    "signals mirrored across the center frequency");
            mQuadratureCheckBox.setOnAction(e -> {
                applyAdvanced("quadrature tracking",
                    () -> getTuner().getController().setQuadratureTracking(mQuadratureCheckBox.isSelected()));
            });
        }

        return mQuadratureCheckBox;
    }

    private CheckBox getRfDcCheckBox()
    {
        if(mRfDcCheckBox == null)
        {
            mRfDcCheckBox = createTrackingCheckBox("RF DC offset", "Removes the DC spike at the center frequency " +
                    "(RF stage)");
            mRfDcCheckBox.setOnAction(e -> {
                applyAdvanced("RF DC offset tracking",
                    () -> getTuner().getController().setRfDcTracking(mRfDcCheckBox.isSelected()));
            });
        }

        return mRfDcCheckBox;
    }

    private CheckBox getBasebandDcCheckBox()
    {
        if(mBasebandDcCheckBox == null)
        {
            mBasebandDcCheckBox = createTrackingCheckBox("Baseband DC offset", "Removes the DC spike at the center " +
                    "frequency (baseband stage)");
            mBasebandDcCheckBox.setOnAction(e -> {
                applyAdvanced("baseband DC offset tracking",
                    () -> getTuner().getController().setBasebandDcTracking(mBasebandDcCheckBox.isSelected()));
            });
        }

        return mBasebandDcCheckBox;
    }

    private static CheckBox createTrackingCheckBox(String text, String tooltip)
    {
        CheckBox checkBox = new CheckBox(text);
        checkBox.setDisable(true);
        checkBox.setTooltip(new Tooltip(tooltip + ".  On by default."));
        return checkBox;
    }

    private Spinner<Double> getReferenceSpinner()
    {
        if(mReferenceSpinner == null)
        {
            mReferenceSpinner = createSpinner(-PlutoTunerController.REFERENCE_PPM_LIMIT,
                    PlutoTunerController.REFERENCE_PPM_LIMIT, 0.0, 0.1, "%.2f");
            mReferenceSpinner.setTooltip(new Tooltip(String.format(REFERENCE_TOOLTIP, 0.0, 0.0)));
            mReferenceSpinner.valueProperty().addListener((observable, oldValue, value) -> {
                if(value != null && !isLoading() && hasStartedTuner() &&
                        Math.abs(value - getTuner().getController().getReferencePpm()) >= 0.005)
                {
                    applyAdvanced("crystal correction", () -> getTuner().getController().setReferencePpm(value));
                }
            });
        }

        return mReferenceSpinner;
    }

    private ComboBox<Integer> getBufferSizeCombo()
    {
        if(mBufferSizeCombo == null)
        {
            mBufferSizeCombo = createIntegerCombo(PlutoTunerController.BUFFER_SIZES, value ->
                    String.format("%,d samples", value));
            mBufferSizeCombo.setTooltip(new Tooltip("Samples per USB buffer.  Larger buffers ride out busy moments " +
                    "of the computer; smaller buffers update the spectrum sooner.  Default 131,072."));
            mBufferSizeCombo.setOnAction(e -> {
                Integer size = mBufferSizeCombo.getValue();

                if(hasTuner() && !isLoading() && size != null &&
                    applyToTuner("buffer size", () -> getTuner().getController().setBufferSampleCount(size)))
                {
                    save();
                }
                else
                {
                    showControllerValue(mBufferSizeCombo, PlutoTunerController::getBufferSampleCount);
                }
            });
        }

        return mBufferSizeCombo;
    }

    private ComboBox<Integer> getKernelBuffersCombo()
    {
        if(mKernelBuffersCombo == null)
        {
            mKernelBuffersCombo = createIntegerCombo(PlutoTunerController.KERNEL_BUFFER_COUNTS, String::valueOf);
            mKernelBuffersCombo.setTooltip(new Tooltip("Buffers that the Pluto queues for the USB link.  More " +
                    "buffers ride out longer pauses before samples are dropped.  Default 4."));
            mKernelBuffersCombo.setOnAction(e -> {
                Integer count = mKernelBuffersCombo.getValue();

                if(hasTuner() && !isLoading() && count != null &&
                    applyToTuner("queued buffers", () -> getTuner().getController().setKernelBufferCount(count)))
                {
                    save();
                }
                else
                {
                    showControllerValue(mKernelBuffersCombo, PlutoTunerController::getKernelBufferCount);
                }
            });
        }

        return mKernelBuffersCombo;
    }

    private static ComboBox<Integer> createIntegerCombo(List<Integer> values,
                                                       java.util.function.Function<Integer, String> format)
    {
        ComboBox<Integer> combo = new ComboBox<>();
        combo.getItems().setAll(values);
        combo.setMaxWidth(Double.MAX_VALUE);
        combo.setDisable(true);
        combo.setConverter(new StringConverter<>()
        {
            @Override
            public String toString(Integer value)
            {
                return value == null ? "" : format.apply(value);
            }

            @Override
            public Integer fromString(String text)
            {
                return null;
            }
        });
        return combo;
    }

    private static Spinner<Double> createSpinner(double minimum, double maximum, double value, double step,
                                                 String format)
    {
        SpinnerValueFactory.DoubleSpinnerValueFactory factory =
                new SpinnerValueFactory.DoubleSpinnerValueFactory(minimum, maximum, value, step);
        factory.setConverter(new StringConverter<>()
        {
            @Override
            public String toString(Double number)
            {
                return number == null ? "" : String.format(format, number);
            }

            @Override
            public Double fromString(String text)
            {
                try
                {
                    return Double.parseDouble(text.replaceAll("[^0-9.,+-]", "").replace(',', '.'));
                }
                catch(Exception e)
                {
                    return factory.getValue();
                }
            }
        });
        Spinner<Double> spinner = new Spinner<>(factory);
        spinner.setEditable(true);
        spinner.setPrefWidth(130);
        spinner.setDisable(true);
        //Commit typed values when focus leaves the editor
        spinner.focusedProperty().addListener((observable, wasFocused, focused) -> {
            if(!focused)
            {
                spinner.increment(0);
            }
        });
        return spinner;
    }

    /**
     * Saves the receiver's gain settings.  Only the gain controls and a finished gain optimization do this, and not
     * {@link #save()}, so that saving another setting doesn't save a gain that the optimizer is only trying out.
     */
    private void saveGain()
    {
        if(hasStartedTuner() && hasConfiguration())
        {
            PlutoTunerController controller = getTuner().getController();
            PlutoTunerConfiguration config = getConfiguration();
            int receiver = controller.getPrimaryReceiver();
            config.setGainMode(receiver, controller.getGainMode(receiver));
            config.setGain(receiver, controller.getGain(receiver));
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
            PlutoTunerConfiguration config = getConfiguration();
            saveCommonSettings(config);

            if(hasStartedTuner())
            {
                PlutoTunerController controller = getTuner().getController();

                if(controller.getPlutoSampleRate() != null)
                {
                    config.setSampleRate(controller.getPlutoSampleRate().getRate());
                }

                config.setRfBandwidth(controller.getRfBandwidth());
                config.setRfPort(controller.getRfPort());
                config.setQuadratureTracking(controller.isQuadratureTracking());
                config.setRfDcTracking(controller.isRfDcTracking());
                config.setBasebandDcTracking(controller.isBasebandDcTracking());
                //Saved only once it's been set here, so that the Pluto's own (fw_setenv) correction isn't overwritten
                if(controller.isReferencePpmSet())
                {
                    config.setReferencePpm(controller.getReferencePpm());
                }
                config.setBufferSampleCount(controller.getBufferSampleCount());
                config.setKernelBufferCount(controller.getKernelBufferCount());
            }

            saveConfiguration();
        }
    }

    @Override
    protected void tunerLockStateUpdated(boolean locked)
    {
        updateSharedControls();
    }

    /**
     * Enables the sample rate and ports controls, which change both ports, while neither port is in use.  Port 2's
     * tuner sends its lock and reservation changes to this editor as well.
     */
    private void updateSharedControls()
    {
        boolean started = hasStartedTuner();
        boolean inUse = started && getTuner().getController().isInUse();
        getSampleRateCombo().setDisable(!started || inUse);
        getSampleRateCombo().setTooltip(new Tooltip(inUse ? "Sample rate is locked.  Disable decoding channels " +
                "on both ports to unlock." : SAMPLE_RATE_TOOLTIP));
        getPortModeCombo().setDisable(!started || inUse || getTuner().getController().getPortModes().size() < 2);
    }

    /**
     * Shows the controller's value in a control, without applying it, after a change was refused.
     */
    private <V> void showControllerValue(ComboBox<V> combo, Function<PlutoTunerController,V> value)
    {
        if(hasStartedTuner() && !isLoading())
        {
            setLoading(true);

            try
            {
                combo.setValue(value.apply(getTuner().getController()));
            }
            finally
            {
                setLoading(false);
            }
        }
    }

    @Override
    protected String getTunerInfo()
    {
        if(!hasStartedTuner())
        {
            return null;
        }

        PlutoDeviceInformation info = getTuner().getController().getDeviceInfo();
        StringBuilder sb = new StringBuilder();
        sb.append("<html><h3>PlutoSDR Tuner</h3>");
        sb.append("<b>Model: </b>").append(info.model()).append("<br>");
        sb.append("<b>Serial: </b>").append(info.serial()).append("<br>");
        sb.append("<b>Transceiver: </b>").append(info.chip()).append("<br>");
        sb.append("<b>Receivers: </b>").append(info.secondReceiver() ? "2 (2r2t)" : "1").append("<br>");
        sb.append("<b>Firmware: </b>").append(info.firmware()).append("<br>");
        sb.append("<b>Connection: </b>").append(info.uri()).append("<br>");
        sb.append("<b>libiio: </b>").append(info.library()).append("<br>");
        return sb.toString();
    }
}
