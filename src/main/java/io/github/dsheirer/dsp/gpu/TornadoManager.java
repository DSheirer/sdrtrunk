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

package io.github.dsheirer.dsp.gpu;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.dsp.fft.ComplexFFT;
import io.github.dsheirer.dsp.fft.MixedRadixComplexFFT;
import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.settings.SettingsType;
import io.github.dsheirer.settings.calibration.TornadoVmSettings;
import io.github.dsheirer.util.ThreadPool;
import java.io.IOException;
import java.net.URL;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Optional GPU acceleration through a TornadoVM SDK that the user installs.
 *
 * Nothing TornadoVM related loads until the user enables it.  Then the manager loads the SDK jars into an isolated
 * {@link TornadoClassLoader}, discovers the devices and tests each one with a small inverse FFT checked against the
 * CPU, since some drivers return zeros instead of an error.  Channelizers created while a selected device passed its
 * test get a {@link TornadoComplexFFT} that runs on the device with the fewest channelizers.
 *
 * The SDK loads once per run: changing the SDK folder after it loads needs a restart.  Disabling TornadoVM or
 * deselecting a device moves its channelizers to the CPU at their next batch.
 */
public class TornadoManager
{
    private static final Logger mLog = LoggerFactory.getLogger(TornadoManager.class);
    private static final String BRIDGE_CLASS = TornadoClassLoader.BRIDGE_PACKAGE + "TornadoBridgeImpl";
    private static final String SDK_JAR_FOLDER = "share/java/tornado";
    private static final String SUPPORTED_VERSION = "8.0";
    private static final int TEST_SIZE = 400;
    private static final int TEST_BLOCKS = 16;
    private static TornadoManager sInstance;

    /**
     * State of the TornadoVM runtime.
     */
    public enum Status
    {
        DISABLED("Disabled"),
        NO_SDK("TornadoVM SDK folder not set"),
        INVALID_SDK("Invalid TornadoVM SDK folder"),
        LOADING("Loading TornadoVM and testing devices"),
        READY("Ready"),
        ERROR("Error");

        private final String mLabel;

        Status(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * Result of the start up test for a device.
     */
    public enum TestResult
    {
        TESTING("Testing"),
        PASSED("Passed"),
        FAILED("Failed");

        private final String mLabel;

        TestResult(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    /**
     * Device and its test result.
     * @param device description
     * @param test result
     * @param message with the test duration, or why the test failed
     */
    public record DeviceState(GpuDevice device, TestResult test, String message)
    {
    }

    private final List<Runnable> mListeners = new CopyOnWriteArrayList<>();
    private final Map<String,DeviceState> mDevices = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String,GpuDeviceMetrics> mMetrics = Collections.synchronizedMap(new LinkedHashMap<>());
    private TornadoVmSettings mSettings;
    private volatile Status mStatus = Status.DISABLED;
    private volatile String mStatusMessage = "";
    private volatile String mLoadedSdkPath;
    private volatile boolean mLoadAttempted;
    private GpuBridge mBridge;
    private ClassLoader mLoader;

    private TornadoManager()
    {
    }

    /**
     * Singleton instance.
     */
    public static synchronized TornadoManager getInstance()
    {
        if(sInstance == null)
        {
            sInstance = new TornadoManager();
        }

        return sInstance;
    }

    /**
     * Connects the manager to the settings and loads TornadoVM in the background when it's enabled.  Call once at
     * start up, before any tuner starts.
     */
    public synchronized void initialize(TornadoVmSettings settings)
    {
        if(mSettings != null)
        {
            return;
        }

        mSettings = settings;
        MyEventBus.getGlobalEventBus().register(this);
        update();
    }

    /**
     * Applies setting changes.
     */
    @Subscribe
    public void settingsUpdated(SettingsType settingsType)
    {
        if(settingsType == SettingsType.TORNADOVM)
        {
            update();
        }
    }

    /**
     * Loads TornadoVM when it's enabled and hasn't loaded, and updates the status.
     */
    private synchronized void update()
    {
        if(mSettings == null)
        {
            return;
        }

        if(!mSettings.isEnabled())
        {
            //A loaded runtime stays loaded, so enabling again doesn't need a restart
            setStatus(Status.DISABLED, "");
            return;
        }

        if(mBridge != null)
        {
            if(mDevices.isEmpty())
            {
                setStatus(Status.ERROR, "TornadoVM found no devices.  Check that an OpenCL, CUDA or Level Zero " +
                    "driver is installed for your GPU, then restart sdrtrunk.");
            }
            else if(!mSettings.getSdkPath().equals(mLoadedSdkPath))
            {
                setStatus(Status.READY, "Restart sdrtrunk to use the new SDK folder.  Using the SDK loaded from " +
                    mLoadedSdkPath);
            }
            else
            {
                setStatus(Status.READY, "");
            }

            return;
        }

        if(mStatus == Status.LOADING)
        {
            return;
        }

        String sdkPath = mSettings.getSdkPath();

        if(sdkPath.isEmpty())
        {
            setStatus(Status.NO_SDK, "Choose the folder where the TornadoVM SDK is installed.");
            return;
        }

        if(mLoadAttempted)
        {
            //The SDK classes can only be loaded once: a failed load leaves native drivers in an unknown state
            if(mStatus != Status.ERROR && mStatus != Status.INVALID_SDK)
            {
                setStatus(Status.ERROR, "Restart sdrtrunk to try loading TornadoVM again.");
            }
            else if(!sdkPath.equals(mLoadedSdkPath))
            {
                String message = validateSdk(Path.of(sdkPath));

                if(message != null)
                {
                    setStatus(Status.INVALID_SDK, message);
                }
                else
                {
                    setStatus(Status.ERROR, "Restart sdrtrunk to load TornadoVM from the new SDK folder.");
                }
            }

            return;
        }

        String invalid = validateSdk(Path.of(sdkPath));

        if(invalid != null)
        {
            setStatus(Status.INVALID_SDK, invalid);
            return;
        }

        mLoadAttempted = true;
        mLoadedSdkPath = sdkPath;
        setStatus(Status.LOADING, "");
        ThreadPool.CACHED.submit(() -> load(Path.of(sdkPath)));
    }

    /**
     * Checks that the folder holds a supported TornadoVM SDK.
     * @return null when it does, or what's wrong
     */
    public static String validateSdk(Path sdk)
    {
        if(!Files.isDirectory(sdk))
        {
            return "Folder doesn't exist: " + sdk;
        }

        Path jars = sdk.resolve(SDK_JAR_FOLDER);

        if(!Files.isDirectory(jars))
        {
            return "Not a TornadoVM SDK folder: there is no " + SDK_JAR_FOLDER + " folder in " + sdk;
        }

        String apiVersion = null;
        boolean runtime = false;
        boolean driver = false;

        try(DirectoryStream<Path> stream = Files.newDirectoryStream(jars, "*.jar"))
        {
            for(Path jar : stream)
            {
                String name = jar.getFileName().toString();

                if(name.startsWith("tornado-api-"))
                {
                    apiVersion = name.substring("tornado-api-".length(), name.length() - ".jar".length());
                }
                else if(name.startsWith("tornado-runtime-"))
                {
                    runtime = true;
                }
                else if(name.startsWith("tornado-drivers-opencl-") || name.startsWith("tornado-drivers-ptx-") ||
                    name.startsWith("tornado-drivers-spirv-"))
                {
                    driver = true;
                }
            }
        }
        catch(IOException e)
        {
            return "Can't read " + jars + ": " + e.getMessage();
        }

        if(apiVersion == null || !runtime)
        {
            return "The TornadoVM API or runtime jar is missing from " + jars;
        }

        if(!driver)
        {
            return "No TornadoVM backend (OpenCL, PTX or SPIR-V) jar in " + jars;
        }

        if(!apiVersion.startsWith(SUPPORTED_VERSION))
        {
            return "TornadoVM " + apiVersion + " isn't supported.  Install TornadoVM " + SUPPORTED_VERSION + ".x";
        }

        return null;
    }

    /**
     * Loads the SDK, discovers the devices and tests them.  Runs on a background thread.
     */
    private void load(Path sdk)
    {
        long start = System.currentTimeMillis();

        try
        {
            List<URL> urls = new ArrayList<>();
            urls.add(TornadoManager.class.getProtectionDomain().getCodeSource().getLocation());

            try(DirectoryStream<Path> stream = Files.newDirectoryStream(sdk.resolve(SDK_JAR_FOLDER), "*.jar"))
            {
                for(Path jar : stream)
                {
                    urls.add(jar.toUri().toURL());
                }
            }

            //TornadoVM finds its runtime through these properties.  Its own launcher sets them on the command line.
            System.setProperty("tornado.load.api.implementation",
                "uk.ac.manchester.tornado.runtime.tasks.TornadoTaskGraph");
            System.setProperty("tornado.load.runtime.implementation",
                "uk.ac.manchester.tornado.runtime.TornadoCoreRuntime");
            System.setProperty("tornado.load.tornado.implementation",
                "uk.ac.manchester.tornado.runtime.common.Tornado");

            ClassLoader loader = new TornadoClassLoader(urls.toArray(URL[]::new), TornadoManager.class.getClassLoader());
            GpuBridge bridge = withLoader(loader, () -> (GpuBridge)Class.forName(BRIDGE_CLASS, true, loader)
                .getDeclaredConstructor().newInstance());
            List<GpuDevice> devices = withLoader(loader, bridge::getDevices);

            synchronized(this)
            {
                mLoader = loader;
                mBridge = bridge;

                for(GpuDevice device : devices)
                {
                    mDevices.put(device.id(), new DeviceState(device, TestResult.TESTING, ""));
                    mMetrics.computeIfAbsent(device.id(), id -> new GpuDeviceMetrics());
                }
            }

            mLog.info("TornadoVM loaded from [" + sdk + "] in " + (System.currentTimeMillis() - start) + " ms with " +
                devices.size() + " device(s)");
            notifyListeners();

            for(GpuDevice device : devices)
            {
                testDevice(device);
                notifyListeners();
            }

            synchronized(this)
            {
                mStatus = Status.LOADING;
                update();
            }
        }
        catch(Throwable t)
        {
            mLog.error("Unable to load TornadoVM from [" + sdk + "]", t);
            Throwable cause = t;

            while(cause.getCause() != null)
            {
                cause = cause.getCause();
            }

            synchronized(this)
            {
                mBridge = null;
                //TornadoVM colors its exception messages for a terminal
                String reason = String.valueOf(cause.getMessage() != null ? cause.getMessage() : cause)
                    .replaceAll("\u001B\\[[0-9;]*m", "").trim();
                String hint = reason.contains("CL error") || reason.contains("clGetPlatformIDs") ?
                    "  This usually means there's no working OpenCL driver for your GPU.  On Linux with an AMD or " +
                    "Intel GPU and the Mesa Rusticl driver, start sdrtrunk with RUSTICL_ENABLE set (e.g. " +
                    "RUSTICL_ENABLE=radeonsi)." : "";
                setStatus(Status.ERROR, "Unable to load TornadoVM: " + reason + "." + hint +
                    "  Restart sdrtrunk to try again.");
            }
        }
    }

    /**
     * Runs a small inverse FFT on the device and compares it to the CPU.
     */
    private void testDevice(GpuDevice device)
    {
        long start = System.currentTimeMillis();
        TestResult result;
        String message;

        try
        {
            Random random = new Random(1);
            float[] samples = new float[TEST_SIZE * TEST_BLOCKS * 2];

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] = random.nextFloat() * 2.0f - 1.0f;
            }

            float[] expected = samples.clone();
            new MixedRadixComplexFFT(TEST_SIZE).inverse(expected, 0, TEST_BLOCKS, true);

            withLoader(mLoader, () -> {
                try(GpuBatchInverseFFT fft = mBridge.createInverseFFT(device.id(), TEST_SIZE, TEST_BLOCKS))
                {
                    fft.inverse(samples, 0, true, null);
                }
                return null;
            });

            float peak = 0.0f;
            float error = 0.0f;
            boolean nonZero = false;

            for(int x = 0; x < samples.length; x++)
            {
                if(!Float.isFinite(samples[x]))
                {
                    error = Float.POSITIVE_INFINITY;
                }

                nonZero |= samples[x] != 0.0f;
                peak = Math.max(peak, Math.abs(expected[x]));
                error = Math.max(error, Math.abs(samples[x] - expected[x]));
            }

            long elapsed = System.currentTimeMillis() - start;

            if(!nonZero)
            {
                result = TestResult.FAILED;
                message = "The device returned zeros";
            }
            else if(error > 1e-4f * peak)
            {
                result = TestResult.FAILED;
                message = String.format("Output differs from the CPU by %.1e relative to the peak", error / peak);
            }
            else
            {
                result = TestResult.PASSED;
                message = "Compiled and checked in " + elapsed + " ms";
            }
        }
        catch(Throwable t)
        {
            mLog.error("TornadoVM test failed for device [" + device.id() + "]", t);
            result = TestResult.FAILED;
            message = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
        }

        mLog.info("TornadoVM device [" + device.id() + "] test " + result + " - " + message);
        mDevices.put(device.id(), new DeviceState(device, result, message));
    }

    /**
     * Runs the call with the TornadoVM class loader as the thread context class loader.
     */
    private static <T> T withLoader(ClassLoader loader, Callable<T> callable) throws Exception
    {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        thread.setContextClassLoader(loader);

        try
        {
            return callable.call();
        }
        finally
        {
            thread.setContextClassLoader(previous);
        }
    }

    private void setStatus(Status status, String message)
    {
        boolean changed = mStatus != status || !mStatusMessage.equals(message);
        mStatus = status;
        mStatusMessage = message;

        if(changed)
        {
            notifyListeners();
        }
    }

    /**
     * Current status.
     */
    public Status getStatus()
    {
        return mStatus;
    }

    /**
     * Details for the current status, or an empty string.
     */
    public String getStatusMessage()
    {
        return mStatusMessage;
    }

    /**
     * Devices found and their test results, empty until TornadoVM loads.
     */
    public List<DeviceState> getDevices()
    {
        synchronized(mDevices)
        {
            return new ArrayList<>(mDevices.values());
        }
    }

    /**
     * Metrics for the device, created when needed.
     */
    public GpuDeviceMetrics getMetrics(String deviceId)
    {
        return mMetrics.computeIfAbsent(deviceId, id -> new GpuDeviceMetrics());
    }

    /**
     * Indicates if TornadoVM is enabled and loaded.
     */
    public boolean isActive()
    {
        return mStatus == Status.READY && mBridge != null && mSettings != null && mSettings.isEnabled();
    }

    /**
     * Indicates if the device can run work now: TornadoVM is active and the device is selected and passed its test.
     */
    public boolean isDeviceUsable(String deviceId)
    {
        if(!isActive() || !mSettings.isDeviceSelected(deviceId))
        {
            return false;
        }

        DeviceState state = mDevices.get(deviceId);
        return state != null && state.test() == TestResult.PASSED;
    }

    /**
     * Wraps the CPU FFT with one that runs batched inverse transforms on a selected device, when TornadoVM is active.
     * Close the returned FFT, if it's AutoCloseable, to release the device.
     *
     * @param cpuFFT used for everything that doesn't run on the device
     * @param blocks in each batch that runs on the device
     * @return the GPU FFT, or the CPU FFT when no device is usable
     */
    public ComplexFFT getInverseFFT(ComplexFFT cpuFFT, int blocks)
    {
        String deviceId = selectDevice();

        if(deviceId == null)
        {
            return cpuFFT;
        }

        mLog.info("Channelizer inverse FFT size [" + cpuFFT.getSize() + "] assigned to TornadoVM device [" +
            deviceId + "]");
        return new TornadoComplexFFT(cpuFFT, this, deviceId, blocks);
    }

    /**
     * Usable device with the fewest channelizers, or null.
     */
    private synchronized String selectDevice()
    {
        String selected = null;
        int fewest = Integer.MAX_VALUE;

        for(DeviceState state : getDevices())
        {
            String id = state.device().id();

            if(isDeviceUsable(id))
            {
                int channelizers = getMetrics(id).getChannelizers();

                if(channelizers < fewest)
                {
                    fewest = channelizers;
                    selected = id;
                }
            }
        }

        return selected;
    }

    /**
     * Creates the device FFT for a {@link TornadoComplexFFT}.
     */
    GpuBatchInverseFFT createInverseFFT(String deviceId, int size, int blocks) throws Exception
    {
        GpuBridge bridge = mBridge;

        if(bridge == null)
        {
            throw new IllegalStateException("TornadoVM isn't loaded");
        }

        return withLoader(mLoader, () -> bridge.createInverseFFT(deviceId, size, blocks));
    }

    /**
     * Adds a listener for status and device test changes.  Called on a background thread.
     */
    public void addListener(Runnable listener)
    {
        mListeners.add(listener);
    }

    /**
     * Removes a listener.
     */
    public void removeListener(Runnable listener)
    {
        mListeners.remove(listener);
    }

    private void notifyListeners()
    {
        for(Runnable listener : mListeners)
        {
            try
            {
                listener.run();
            }
            catch(Exception e)
            {
                mLog.error("Error notifying TornadoVM listener", e);
            }
        }
    }
}
