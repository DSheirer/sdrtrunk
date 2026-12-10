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

package io.github.dsheirer.gui.settings.calibration;

import io.github.dsheirer.dsp.gpu.GpuDevice;
import io.github.dsheirer.dsp.gpu.GpuDeviceMetrics;
import io.github.dsheirer.dsp.gpu.TornadoManager;
import io.github.dsheirer.gui.settings.SettingsPage;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.SettingsSection;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.calibration.TornadoVmSettings;
import io.github.dsheirer.util.DesktopLauncher;
import io.github.dsheirer.util.ThreadPool;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.util.Duration;
import org.controlsfx.control.ToggleSwitch;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * GPU acceleration settings: optional TornadoVM GPU acceleration, its SDK folder, device selection and live device
 * statistics.
 */
public class GpuAccelerationSettingsPage extends SettingsPage
{
    private static final Logger mLog = LoggerFactory.getLogger(GpuAccelerationSettingsPage.class);
    /**
     * TornadoVM release downloads: the SDK zip for each operating system and backend
     */
    public static final String SDK_DOWNLOAD_URL = "https://github.com/beehive-lab/TornadoVM/releases";
    private static final String[] STATISTICS_HEADERS = {"Device", "Chan", "Batch/s", "Busy", "Host ms", "Kernel ms",
        "Copy ms", "MB/s", "Memory", "CPU", "Errors"};

    private final TornadoVmSettings mSettings;
    private final TornadoManager mManager = TornadoManager.getInstance();
    private final Runnable mManagerListener = () -> Platform.runLater(this::refresh);
    private final Map<String,GpuDeviceMetrics.Snapshot> mPreviousSnapshots = new HashMap<>();
    private long mPreviousSnapshotTime;
    private ToggleSwitch mEnabledSwitch;
    private Label mSdkPathLabel;
    private Label mStatusLabel;
    private Label mStatusMessageLabel;
    private VBox mDevicesBox;
    private GridPane mStatisticsGrid;
    private Label mLastErrorLabel;
    private Timeline mTimeline;

    /**
     * Constructs an instance
     * @param settings to edit
     */
    public GpuAccelerationSettingsPage(Settings settings)
    {
        super(SettingsPageType.GPU_ACCELERATION, settings);
        mSettings = settings.getTornadoVmSettings();
        SettingsSection gpu = addSection("TornadoVM");
        SettingsSection devices = addSection("Devices");
        SettingsSection statistics = addSection("Statistics");

        gpu.addHelp("Experimental.  Runs the channelizer inverse FFT on a graphics processor (GPU) through " +
            "TornadoVM, which moves most of that work off the CPU for wideband tuners.  It doesn't make channels " +
            "decode better, and it uses more CPU than it saves at low sample rates.  Download the TornadoVM 8.0 SDK " +
            "for your operating system and GPU backend (OpenCL, CUDA/PTX or SPIR-V), unzip it, then choose its " +
            "folder below.");
        Hyperlink download = new Hyperlink("Download the TornadoVM SDK");
        download.setTooltip(new Tooltip(SDK_DOWNLOAD_URL));
        download.setOnAction(event -> browse(SDK_DOWNLOAD_URL));
        gpu.addContent(download);
        gpu.addRow("Enable GPU acceleration", getEnabledSwitch())
            .defaultValue(getEnabledSwitch().selectedProperty(), TornadoVmSettings.DEFAULT_ENABLED,
                getEnabledSwitch()::setSelected)
            .help("Tuners started after enabling use the GPU.  Turning it off moves running channelizers back to " +
                "the CPU right away.");

        Button browse = new Button("Change...");
        browse.setOnAction(event -> chooseSdkFolder(browse));
        Button clear = new Button("Clear");
        clear.setOnAction(event -> {
            mSettings.setSdkPath("");
            refresh();
        });
        SimpleBooleanProperty pathSet = new SimpleBooleanProperty(!mSettings.getSdkPath().isEmpty());
        gpu.addRow("TornadoVM SDK folder", browse, clear).content(getSdkPathLabel())
            .track(pathSet, () -> {
                mSettings.setSdkPath("");
                refresh();
            });
        getSdkPathLabel().textProperty().addListener((observable, oldValue, path) ->
            pathSet.set(!mSettings.getSdkPath().isEmpty()));

        gpu.addRow("Status", getStatusLabel()).content(getStatusMessageLabel());

        devices.addHelp("Devices that TornadoVM found.  Each is tested with a small inverse FFT that is checked " +
            "against the CPU, because some drivers return zeros instead of reporting an error.  Each tuner's " +
            "channelizer uses the checked device that passed its test and has the fewest channelizers.  " +
            "Unchecking a device moves its channelizers back to the CPU.  On Linux with an AMD or Intel GPU and " +
            "the Mesa Rusticl OpenCL driver, start sdrtrunk with the RUSTICL_ENABLE environment variable set " +
            "(e.g. RUSTICL_ENABLE=radeonsi) or no devices are found.");
        devices.addContent(getDevicesBox());

        statistics.addHelp("Measured by the TornadoVM profiler and updated each second.  Chan is the count of " +
            "channelizers using the device.  Each batch is 1,024 inverse FFTs.  Busy is the share of each second that the channelizer threads spent waiting for GPU " +
            "batches, added up over the channelizers: when one channelizer nears 100% the GPU can't keep up with " +
            "its tuner.  Host ms is the channelizer thread time per batch including the copies, kernel ms the time " +
            "running on the GPU and copy ms the time moving samples to and from it.  MB/s is the data moved to and " +
            "from the GPU and memory the GPU memory in use.  CPU counts batches that a GPU channelizer ran on the " +
            "CPU instead: while disabled or unchecked, or after an error.");
        statistics.addContent(getStatisticsGrid());
        statistics.addContent(getLastErrorLabel());

        //Update only while the page is showing
        sceneProperty().addListener((observable, oldScene, scene) -> {
            if(scene != null)
            {
                start();
            }
            else
            {
                stop();
            }
        });

        if(getScene() != null)
        {
            start();
        }

        refresh();
    }

    private void start()
    {
        mManager.addListener(mManagerListener);
        getTimeline().play();
        refresh();
    }

    private void stop()
    {
        mManager.removeListener(mManagerListener);
        getTimeline().stop();
    }

    private Timeline getTimeline()
    {
        if(mTimeline == null)
        {
            mTimeline = new Timeline(new KeyFrame(Duration.seconds(1), event -> updateStatistics()));
            mTimeline.setCycleCount(Animation.INDEFINITE);
        }

        return mTimeline;
    }

    private void chooseSdkFolder(Button owner)
    {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select TornadoVM SDK Folder");
        File current = new File(mSettings.getSdkPath());

        if(current.isDirectory())
        {
            chooser.setInitialDirectory(current);
        }

        File selected = chooser.showDialog(owner.getScene().getWindow());

        if(selected != null)
        {
            mSettings.setSdkPath(selected.getAbsolutePath());
            refresh();
        }
    }

    /**
     * Updates the status, SDK folder and devices from the manager and settings.
     */
    private void refresh()
    {
        String path = mSettings.getSdkPath();
        getSdkPathLabel().setText(path.isEmpty() ? "Not set" : path);

        TornadoManager.Status status = mManager.getStatus();
        getStatusLabel().setText(status.toString());
        getStatusLabel().getStyleClass().remove("settings-error");

        if(status == TornadoManager.Status.ERROR || status == TornadoManager.Status.INVALID_SDK)
        {
            getStatusLabel().getStyleClass().add("settings-error");
        }

        String message = mManager.getStatusMessage();
        getStatusMessageLabel().setText(message);
        getStatusMessageLabel().setVisible(!message.isEmpty());

        updateDevices();
        updateStatistics();
    }

    private void updateDevices()
    {
        VBox box = getDevicesBox();
        box.getChildren().clear();
        List<TornadoManager.DeviceState> states = mManager.getDevices();

        if(states.isEmpty())
        {
            Label none = new Label(mManager.getStatus() == TornadoManager.Status.LOADING ? "Looking for devices..." :
                "Devices are listed once TornadoVM is enabled and loaded.");
            none.getStyleClass().add("settings-help");
            box.getChildren().add(none);
            return;
        }

        for(TornadoManager.DeviceState state : states)
        {
            GpuDevice device = state.device();
            CheckBox checkBox = new CheckBox(device.name());
            checkBox.setMnemonicParsing(false);
            checkBox.setSelected(mSettings.isDeviceSelected(device.id()));
            checkBox.setTooltip(new Tooltip(device.id()));
            checkBox.selectedProperty().addListener((observable, oldValue, selected) ->
                mSettings.setDeviceSelected(device.id(), selected));

            Label test = new Label(state.test().toString());
            test.getStyleClass().add("settings-value");

            if(state.test() == TornadoManager.TestResult.FAILED)
            {
                test.getStyleClass().add("settings-error");
            }

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);
            HBox line = new HBox(8, checkBox, spacer, test);
            line.setAlignment(Pos.CENTER_LEFT);

            Label summary = new Label(device.summary() + (state.message().isEmpty() ? "" : "\n" + state.message()));
            summary.getStyleClass().add("settings-help");
            summary.setWrapText(true);

            VBox entry = new VBox(2, line, summary);
            box.getChildren().add(entry);
        }
    }

    /**
     * Rebuilds the statistics grid with the rates since the previous update.
     */
    private void updateStatistics()
    {
        GridPane grid = getStatisticsGrid();
        grid.getChildren().clear();

        for(int column = 0; column < STATISTICS_HEADERS.length; column++)
        {
            Label header = new Label(STATISTICS_HEADERS[column]);
            header.getStyleClass().add("settings-results-header");
            grid.add(header, column, 0);
        }

        long now = System.nanoTime();
        double seconds = mPreviousSnapshotTime == 0 ? 0 : (now - mPreviousSnapshotTime) / 1e9;
        mPreviousSnapshotTime = now;
        int row = 1;
        String lastError = null;

        for(TornadoManager.DeviceState state : mManager.getDevices())
        {
            String id = state.device().id();
            GpuDeviceMetrics.Snapshot current = mManager.getMetrics(id).snapshot();
            GpuDeviceMetrics.Snapshot previous = mPreviousSnapshots.put(id, current);
            long batches = previous == null ? 0 : current.batches() - previous.batches();

            Label name = new Label(state.device().name());
            name.setMaxWidth(220);
            name.setTooltip(new Tooltip(state.device().name()));
            grid.add(name, 0, row);
            grid.add(value(String.valueOf(current.channelizers())), 1, row);

            if(previous != null && seconds > 0 && batches > 0)
            {
                long hostNanos = current.hostNanos() - previous.hostNanos();
                grid.add(value(String.format("%.1f", batches / seconds)), 2, row);
                grid.add(value(String.format("%.0f%%", hostNanos / (seconds * 1e9) * 100.0)), 3, row);
                grid.add(value(milliseconds(hostNanos, batches)), 4, row);
                grid.add(value(milliseconds(current.kernelNanos() - previous.kernelNanos(), batches)), 5, row);
                grid.add(value(milliseconds(current.copyInNanos() - previous.copyInNanos() +
                    current.copyOutNanos() - previous.copyOutNanos(), batches)), 6, row);
                double bytes = current.bytesIn() - previous.bytesIn() + current.bytesOut() - previous.bytesOut();
                grid.add(value(String.format("%.0f", bytes / seconds / (1024 * 1024))), 7, row);
            }
            else
            {
                for(int column = 2; column <= 7; column++)
                {
                    grid.add(value("-"), column, row);
                }
            }

            grid.add(value(GpuDevice.formatBytes(current.deviceMemory())), 8, row);
            grid.add(value(String.valueOf(current.cpuFallbackBatches())), 9, row);
            grid.add(value(String.valueOf(current.errors())), 10, row);

            if(current.lastError() != null)
            {
                lastError = state.device().name() + ": " + current.lastError();
            }

            row++;
        }

        getLastErrorLabel().setText(lastError == null ? "" : "Last error - " + lastError);
        getLastErrorLabel().setVisible(lastError != null);
    }

    /**
     * Opens the web page in the browser, or shows the address when no browser can be launched.
     */
    private void browse(String url)
    {
        ThreadPool.CACHED.submit(() -> {
            try
            {
                DesktopLauncher.browse(url);
            }
            catch(Exception e)
            {
                mLog.error("Couldn't open web browser for [" + url + "]", e);
                Platform.runLater(() -> {
                    Alert alert = new Alert(Alert.AlertType.ERROR, "Can't launch the web browser.  Please visit:\n\n" +
                        url);
                    alert.setHeaderText("Can't launch web browser");
                    alert.initOwner(getScene() != null ? getScene().getWindow() : null);
                    alert.show();
                });
            }
        });
    }

    private static String milliseconds(long nanos, long batches)
    {
        return String.format("%.2f", nanos / 1e6 / batches);
    }

    private static Label value(String text)
    {
        Label label = new Label(text);
        label.getStyleClass().add("settings-value");
        return label;
    }

    private ToggleSwitch getEnabledSwitch()
    {
        if(mEnabledSwitch == null)
        {
            mEnabledSwitch = new ToggleSwitch();
            mEnabledSwitch.setTooltip(new Tooltip("Run the channelizer inverse FFT on a GPU with TornadoVM"));
            mEnabledSwitch.setSelected(mSettings.isEnabled());
            mEnabledSwitch.selectedProperty().addListener((observable, oldValue, enabled) ->
                mSettings.setEnabled(enabled));
        }

        return mEnabledSwitch;
    }

    private Label getSdkPathLabel()
    {
        if(mSdkPathLabel == null)
        {
            mSdkPathLabel = new Label();
            mSdkPathLabel.getStyleClass().addAll("settings-help", "settings-value");
            mSdkPathLabel.setWrapText(true);
        }

        return mSdkPathLabel;
    }

    private Label getStatusLabel()
    {
        if(mStatusLabel == null)
        {
            mStatusLabel = new Label();
            mStatusLabel.getStyleClass().add("settings-value");
        }

        return mStatusLabel;
    }

    private Label getStatusMessageLabel()
    {
        if(mStatusMessageLabel == null)
        {
            mStatusMessageLabel = new Label();
            mStatusMessageLabel.getStyleClass().add("settings-help");
            mStatusMessageLabel.setWrapText(true);
            mStatusMessageLabel.managedProperty().bind(mStatusMessageLabel.visibleProperty());
        }

        return mStatusMessageLabel;
    }

    private VBox getDevicesBox()
    {
        if(mDevicesBox == null)
        {
            mDevicesBox = new VBox(10);
        }

        return mDevicesBox;
    }

    private GridPane getStatisticsGrid()
    {
        if(mStatisticsGrid == null)
        {
            mStatisticsGrid = new GridPane();
            mStatisticsGrid.setHgap(16);
            mStatisticsGrid.setVgap(4);
            mStatisticsGrid.getStyleClass().add("settings-results");

            ColumnConstraints device = new ColumnConstraints();
            device.setHgrow(Priority.SOMETIMES);
            device.setMinWidth(80);
            mStatisticsGrid.getColumnConstraints().add(device);

            for(int column = 1; column < STATISTICS_HEADERS.length; column++)
            {
                ColumnConstraints constraints = new ColumnConstraints();
                constraints.setMinWidth(Region.USE_PREF_SIZE);
                mStatisticsGrid.getColumnConstraints().add(constraints);
            }
        }

        return mStatisticsGrid;
    }

    private Label getLastErrorLabel()
    {
        if(mLastErrorLabel == null)
        {
            mLastErrorLabel = new Label();
            mLastErrorLabel.getStyleClass().addAll("settings-help", "settings-error");
            mLastErrorLabel.setWrapText(true);
            mLastErrorLabel.managedProperty().bind(mLastErrorLabel.visibleProperty());
            mLastErrorLabel.setVisible(false);
        }

        return mLastErrorLabel;
    }
}
