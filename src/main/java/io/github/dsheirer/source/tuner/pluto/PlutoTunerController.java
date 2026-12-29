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

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.libusb.LibUsb;
import io.github.dsheirer.libusb.UsbContext;
import io.github.dsheirer.libusb.UsbDeviceHandle;
import io.github.dsheirer.libusb.UsbDeviceInfo;
import io.github.dsheirer.libusb.UsbException;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import io.github.dsheirer.source.tuner.manager.UsbDeviceLookup;
import io.github.dsheirer.source.tuner.pluto.libiio.IioBuffer;
import io.github.dsheirer.source.tuner.pluto.libiio.IioChannel;
import io.github.dsheirer.source.tuner.pluto.libiio.IioContext;
import io.github.dsheirer.source.tuner.pluto.libiio.IioContextInfo;
import io.github.dsheirer.source.tuner.pluto.libiio.IioDevice;
import io.github.dsheirer.source.tuner.pluto.libiio.IioException;
import io.github.dsheirer.source.tuner.pluto.libiio.LibIio;
import io.github.dsheirer.util.ThreadPool;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Analog Devices ADALM-PLUTO (PlutoSDR) tuner controller, implemented with the libiio library.
 *
 * The tuner is discovered with LibUsb at a USB bus and port, like all other USB tuners, however libiio owns the USB
 * device and its transfers.  The libiio USB context is found by the USB serial number of the device at the bus and
 * port.  When the serial number can't be read, the context is used when it is the only PlutoSDR that libiio can see.
 *
 * The receive chain is controlled through the ad9361-phy device: the RX local oscillator (altvoltage0 frequency), the
 * sample rate and analog filter bandwidth (sampling_frequency and rf_bandwidth), the tracking loops, the RF port and the
 * per-receiver gain (voltage0 for RX1 and voltage1 for RX2: gain_control_mode and hardwaregain).  Samples stream from
 * the cf-ad9361-lpc device as interleaved 16-bit I and Q values (voltage0/1 for RX1, voltage2/3 for RX2), which hold
 * the 12-bit ADC samples.
 *
 * Plutos in two-receiver (2r2t) mode, and the AD9361 boards, can receive on both ports.  The two receivers share one
 * local oscillator and sample clock.  In {@link PlutoPortMode#BOTH} mode this controller is port 1, and a
 * {@link PlutoPort2TunerController} is port 2: both stream from this controller's sample buffer and share its
 * frequency, frequency correction, sample rate and lock.  Either port can move the shared frequency while the other
 * port has no channels.
 *
 * The stream is monitored ({@link PlutoStreamMonitor}): throughput, delivered sample rate, and the overflows that the
 * Pluto's DMA reports when samples are lost because the computer or USB link doesn't keep up.
 */
public class PlutoTunerController extends TunerController
{
    private static final Logger mLog = LoggerFactory.getLogger(PlutoTunerController.class);
    public static final int USB_VENDOR_ID = 0x0456;
    public static final int USB_PRODUCT_ID = 0xB673;
    //Specified AD9363 range.  Most Plutos report the AD9364 range (70 MHz to 6 GHz) instead, which the controller reads
    //from the device when it starts.
    public static final long MINIMUM_TUNABLE_FREQUENCY_HZ = 325_000_000L;
    public static final long MAXIMUM_TUNABLE_FREQUENCY_HZ = 3_800_000_000L;
    public static final long FREQUENCY_DEFAULT = 433_920_000L;
    //Manual gain slider range.  The AD9361 gain table allows -1 to 73 dB below 1.3 GHz, -3 to 71 dB to 4 GHz and -10 to
    //62 dB above 4 GHz; getMaximumGain() caps the value written to the Pluto at the current frequency.
    public static final int GAIN_MINIMUM = 0;
    public static final int GAIN_MAXIMUM = 73;
    public static final int GAIN_DEFAULT = 50;
    //Complex samples per receiver in each USB buffer.  Larger buffers are more efficient; smaller ones lower latency.
    public static final List<Integer> BUFFER_SIZES = List.of(16_384, 32_768, 65_536, 131_072, 262_144, 524_288);
    public static final int BUFFER_SIZE_DEFAULT = 131_072;
    public static final List<Integer> KERNEL_BUFFER_COUNTS = List.of(2, 4, 8, 16);
    public static final int KERNEL_BUFFER_COUNT_DEFAULT = 4;
    public static final double REFERENCE_PPM_LIMIT = 200.0;
    static final String PHY_DEVICE = "ad9361-phy";
    static final String RX_DEVICE = "cf-ad9361-lpc";
    static final String LO_CHANNEL = "altvoltage0";
    static final String[] PHY_RX_CHANNELS = {"voltage0", "voltage1"};
    static final String[] STREAM_CHANNELS = {"voltage0", "voltage1", "voltage2", "voltage3"};
    static final String ATTRIBUTE_FREQUENCY = "frequency";
    static final String ATTRIBUTE_FREQUENCY_AVAILABLE = "frequency_available";
    static final String ATTRIBUTE_SAMPLE_RATE = "sampling_frequency";
    static final String ATTRIBUTE_SAMPLE_RATE_AVAILABLE = "sampling_frequency_available";
    static final String ATTRIBUTE_BANDWIDTH = "rf_bandwidth";
    static final String ATTRIBUTE_BANDWIDTH_AVAILABLE = "rf_bandwidth_available";
    static final String ATTRIBUTE_GAIN_MODE = "gain_control_mode";
    static final String ATTRIBUTE_GAIN_MODE_AVAILABLE = "gain_control_mode_available";
    static final String ATTRIBUTE_GAIN = "hardwaregain";
    static final String ATTRIBUTE_RF_PORT = "rf_port_select";
    static final String ATTRIBUTE_RF_PORT_AVAILABLE = "rf_port_select_available";
    static final String ATTRIBUTE_QUADRATURE_TRACKING = "quadrature_tracking_en";
    static final String ATTRIBUTE_RF_DC_TRACKING = "rf_dc_offset_tracking_en";
    static final String ATTRIBUTE_BB_DC_TRACKING = "bb_dc_offset_tracking_en";
    static final String ATTRIBUTE_REFERENCE = "xo_correction";
    static final String ATTRIBUTE_REFERENCE_AVAILABLE = "xo_correction_available";
    //ADI AXI DMA status register of cf-ad9361-lpc: bit 2 is set when the receive FIFO overflowed (samples were lost)
    //and is cleared by writing it back.
    static final int DMA_STATUS_REGISTER = 0x80000088;
    static final int DMA_OVERFLOW = 0x4;
    private static final long OVERFLOW_CHECK_INTERVAL_NANOSECONDS = 250_000_000L;
    private static final long NOMINAL_REFERENCE_HZ = 40_000_000L;
    private static final long START_RETRY_DELAY_MILLISECONDS = 1_500;
    //Steps of about 19 Hz through the driver's xo_correction window cover the full +/-200 PPM
    private static final int REFERENCE_MAXIMUM_STEPS = 1_000;
    private static final IioRange DEFAULT_FREQUENCY_RANGE = new IioRange(MINIMUM_TUNABLE_FREQUENCY_HZ, 1,
            MAXIMUM_TUNABLE_FREQUENCY_HZ);
    //Without a decimating FIR filter, the AD9363 sample rate range is 25/12 MHz to 61.44 MHz
    private static final IioRange DEFAULT_SAMPLE_RATE_RANGE = new IioRange(2_083_334, 1, 61_440_000);
    private static final IioRange DEFAULT_BANDWIDTH_RANGE = new IioRange(200_000, 1, 56_000_000);
    private static final float SAMPLE_SCALE = 1.0f / 2048.0f;
    private static final int BYTES_PER_VALUE = 2;
    //Timeout for libiio operations, including waiting for a buffer of samples.  A buffer that doesn't arrive in this
    //time means that the device has stopped, such as when it's unplugged.
    private static final int CONTEXT_TIMEOUT_MILLISECONDS = 3000;
    private static final long STREAM_STOP_TIMEOUT_MILLISECONDS = 4000;
    //How long a stream thread that didn't stop in time is waited for before its buffer and context are closed
    private static final long LINGERING_STREAM_TIMEOUT_MILLISECONDS = 30_000;
    private static final double USABLE_BANDWIDTH_PERCENT = 0.85;

    private final int mBus;
    private final String mPortAddress;
    private LibIio mLibIio;
    private IioContext mContext;
    private IioDevice mPhy;
    private IioChannel mLocalOscillator;
    private final IioChannel[] mReceivers = new IioChannel[2];
    private IioDevice mReceiveDevice;
    private final IioChannel[] mStreamChannels = new IioChannel[4];
    private boolean mSecondReceiver;
    private PlutoDeviceInformation mDeviceInfo;
    private List<PlutoSampleRate> mSampleRates = List.of();
    private PlutoSampleRate mSampleRate;
    private List<PlutoGainMode> mGainModes = List.of();
    private final PlutoGainMode[] mGainMode = new PlutoGainMode[2];
    private final int[] mGain = {GAIN_DEFAULT, GAIN_DEFAULT};
    //Last gain read from each receiver, for readers that can't wait for the lock
    private volatile double mCurrentGainRx1 = Double.NaN;
    private volatile double mCurrentGainRx2 = Double.NaN;
    //Highest manual gain of the band that the manual gain was last written for (0 = none yet)
    private int mGainBandMaximum;
    private PlutoPortMode mPortMode = PlutoPortMode.DEFAULT;
    //True once the first configuration was applied after a start.  The tuner manager adds port 2 after that, so the mode
    //can't move into or out of BOTH any more until the tuner restarts.
    private boolean mPortModeConfigured;
    //Indicates if port 1's tuner is reserved, such as by a survey
    private volatile BooleanSupplier mReservation = () -> false;
    private long mMinimumTunableFrequency = MINIMUM_TUNABLE_FREQUENCY_HZ;
    private long mMaximumTunableFrequency = MAXIMUM_TUNABLE_FREQUENCY_HZ;
    private IioRange mBandwidthRange = DEFAULT_BANDWIDTH_RANGE;
    private long mBandwidth; //0 = follow the sample rate
    private boolean mQuadratureTracking = true;
    private boolean mRfDcTracking = true;
    private boolean mBasebandDcTracking = true;
    private List<String> mRfPorts = List.of();
    private String mRfPort;
    private long mReferenceNominal = NOMINAL_REFERENCE_HZ;
    private IioRange mReferenceRange;
    private double mReferencePpm;
    //True once sdrtrunk has set the crystal correction (from the configuration or the editor).  Until then the Pluto's
    //own xo_correction, such as one saved with fw_setenv, is left alone and isn't saved to the configuration.
    private boolean mReferencePpmSet;
    private int mBufferSampleCount = BUFFER_SIZE_DEFAULT;
    private int mKernelBufferCount = KERNEL_BUFFER_COUNT_DEFAULT;
    private volatile float mSamplesPerMillisecond = 0.0f;
    //Token of the current stream, or null when not streaming.  Each stream thread runs while its own token is current,
    //so that a thread of a stopped stream can't stop or fail a newer stream.
    private volatile Object mStreamToken;
    private IioBuffer mBuffer;
    private Thread mStreamThread;
    //Stream thread that didn't stop in time, still inside libiio, and its sample buffer: neither its buffer nor the
    //context may be destroyed until it exits.
    private Thread mLingeringStreamThread;
    private IioBuffer mLingeringBuffer;
    private volatile PlutoPort2TunerController mPort2;
    private final PlutoStreamMonitor mStreamMonitor;

    /**
     * Constructs an instance
     * @param bus usb
     * @param portAddress usb
     * @param tunerErrorListener to receive error notifications from this controller
     */
    public PlutoTunerController(int bus, String portAddress, ITunerErrorListener tunerErrorListener)
    {
        super(tunerErrorListener);
        mBus = bus;
        mPortAddress = portAddress;
        mStreamMonitor = new PlutoStreamMonitor("PlutoSDR USB Bus:" + bus + " Port:" + portAddress);
        setMinimumFrequency(MINIMUM_TUNABLE_FREQUENCY_HZ);
        setMaximumFrequency(MAXIMUM_TUNABLE_FREQUENCY_HZ);
        setMiddleUnusableHalfBandwidth(0);
        setUsableBandwidthPercentage(USABLE_BANDWIDTH_PERCENT);
    }

    @Override
    public TunerType getTunerType()
    {
        return TunerType.PLUTOSDR;
    }

    @Override
    public int getBufferSampleCount()
    {
        return mBufferSampleCount;
    }

    double getUsableBandwidthPercent()
    {
        return USABLE_BANDWIDTH_PERCENT;
    }

    @Override
    public void start() throws SourceException
    {
        try
        {
            startOnce();
        }
        catch(SourceException e)
        {
            //The Pluto's USB link sometimes fails the first transfers after it was idle or another program just closed
            //it (libiio reports a broken pipe, a timeout or an I/O error).  A fresh context nearly always works.  Other
            //failures, such as a missing driver, no matching Pluto or an unsupported libiio, don't go away on a retry.
            if(!isTransientUsbError(e))
            {
                throw e;
            }

            mLog.warn("PlutoSDR didn't start (" + e.getMessage() + ") - retrying with a new USB connection");

            try
            {
                Thread.sleep(START_RETRY_DELAY_MILLISECONDS);
            }
            catch(InterruptedException ie)
            {
                Thread.currentThread().interrupt();
                throw e;
            }

            startOnce();
        }
    }

    /**
     * Indicates if a failure was a USB transfer error that a new libiio context can clear: a broken pipe, a timeout or
     * an I/O error, reported by libiio as an errno value.
     */
    static boolean isTransientUsbError(Throwable failure)
    {
        for(Throwable cause = failure; cause != null; cause = cause.getCause())
        {
            if(cause instanceof IioException iioException)
            {
                return switch(iioException.code())
                {
                    //EIO, EPIPE, ETIMEDOUT (110 on linux, 138 on windows, 60 on macOS)
                    case 5, 32, 110, 138, 60 -> true;
                    default -> false;
                };
            }
        }

        return false;
    }

    /**
     * Opens the Pluto and applies the startup settings.
     */
    private void startOnce() throws SourceException
    {
        getLock().lock();

        try
        {
            mLibIio = LibIio.get();
            String usbSerial = readUsbSerial();
            IioContextInfo info = findContext(usbSerial, mLibIio.scan("usb"));
            mContext = mLibIio.open(info.uri());
            mContext.setTimeout(CONTEXT_TIMEOUT_MILLISECONDS);

            mPhy = mContext.device(PHY_DEVICE);
            mLocalOscillator = mPhy.channel(LO_CHANNEL, true);
            mReceivers[0] = mPhy.channel(PHY_RX_CHANNELS[0], false);
            mReceiveDevice = mContext.device(RX_DEVICE);
            mStreamChannels[0] = mReceiveDevice.channel(STREAM_CHANNELS[0], false);
            mStreamChannels[1] = mReceiveDevice.channel(STREAM_CHANNELS[1], false);

            mSecondReceiver = mPhy.hasChannel(PHY_RX_CHANNELS[1], false) &&
                    mReceiveDevice.hasChannel(STREAM_CHANNELS[2], false) &&
                    mReceiveDevice.hasChannel(STREAM_CHANNELS[3], false);

            if(mSecondReceiver)
            {
                mReceivers[1] = mPhy.channel(PHY_RX_CHANNELS[1], false);
                mStreamChannels[2] = mReceiveDevice.channel(STREAM_CHANNELS[2], false);
                mStreamChannels[3] = mReceiveDevice.channel(STREAM_CHANNELS[3], false);
            }

            String serial = firstNonBlank(mContext.attribute("hw_serial"), usbSerial, info.serial(), info.uri());
            mDeviceInfo = new PlutoDeviceInformation(serial,
                    firstNonBlank(mContext.attribute("hw_model"), "PlutoSDR"),
                    firstNonBlank(mContext.attribute(PHY_DEVICE + ",model"), "ad9363a"),
                    firstNonBlank(mContext.attribute("fw_version"), "unknown"),
                    info.uri(), mLibIio.version(), mSecondReceiver);

            IioRange frequencies = IioRange.parse(readOptional(mLocalOscillator, ATTRIBUTE_FREQUENCY_AVAILABLE),
                    DEFAULT_FREQUENCY_RANGE);
            mMinimumTunableFrequency = frequencies.minimum();
            mMaximumTunableFrequency = frequencies.maximum();
            setFrequencyExtents(mMinimumTunableFrequency, mMaximumTunableFrequency);

            IioRange rates = IioRange.parse(readOptional(mReceivers[0], ATTRIBUTE_SAMPLE_RATE_AVAILABLE),
                    DEFAULT_SAMPLE_RATE_RANGE);
            mSampleRates = PlutoSampleRate.getRates(rates.minimum(), rates.maximum());

            if(mSampleRates.isEmpty())
            {
                throw new SourceException("PlutoSDR sample rate range [" + rates.minimum() + " - " +
                        rates.maximum() + "] doesn't include any usable rates");
            }

            mBandwidthRange = IioRange.parse(readOptional(mReceivers[0], ATTRIBUTE_BANDWIDTH_AVAILABLE),
                    DEFAULT_BANDWIDTH_RANGE);
            mGainModes = PlutoGainMode.parseAvailable(readOptional(mReceivers[0], ATTRIBUTE_GAIN_MODE_AVAILABLE));
            mRfPorts = parseList(readOptional(mReceivers[0], ATTRIBUTE_RF_PORT_AVAILABLE));
            mRfPort = readOptional(mReceivers[0], ATTRIBUTE_RF_PORT);
            readReference();
            mLog.info("PlutoSDR RF inputs " + mRfPorts + " (using " + mRfPort + "), crystal correction range " +
                    (mReferenceRange != null ? Arrays.toString(getReferencePpmRange()) + " PPM, " + String.format("%.2f",
                    mReferencePpm) + " PPM now, driver window " + mReferenceRange.minimum() + " to " +
                    mReferenceRange.maximum() + " Hz" : "not available"));

            mSampleRate = null;
            mGainMode[0] = null;
            mGainMode[1] = null;
            mGainBandMaximum = 0;
            mPortMode = PlutoPortMode.DEFAULT;
            mPortModeConfigured = false;

            setSampleRate(PlutoSampleRate.getClosest(mSampleRates, PlutoSampleRate.DEFAULT.getRate()));
            setFrequency(getDefaultFrequency(mMinimumTunableFrequency, mMaximumTunableFrequency));

            for(int receiver = 0; receiver < getReceiverCount(); receiver++)
            {
                setGain(receiver, GAIN_DEFAULT);
                setGainMode(receiver, getDefaultGainMode(mGainModes));
            }

            mLog.info("PlutoSDR [" + mDeviceInfo.model() + "] serial [" + mDeviceInfo.serial() + "] firmware [" +
                    mDeviceInfo.firmware() + "] started on [" + mDeviceInfo.uri() + "] - libiio " +
                    mDeviceInfo.library() + " - tunable range [" + mMinimumTunableFrequency + " - " +
                    mMaximumTunableFrequency + "] Hz - " + (mSecondReceiver ? "two receivers" :
                    "one receiver (not in 2r2t mode)"));
        }
        catch(IioException | RuntimeException | LinkageError e)
        {
            closeContext();
            throw new SourceException("Can't start PlutoSDR tuner - " + e.getMessage(), e);
        }
        catch(SourceException se)
        {
            closeContext();
            throw se;
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public void stop()
    {
        getLock().lock();

        try
        {
            stopStream();
            closeContext();
            mPort2 = null;
        }
        finally
        {
            getLock().unlock();
        }

        mNativeBufferBroadcaster.clear();
    }

    /**
     * Closes the libiio context and clears the references to its devices and channels.
     */
    private void closeContext()
    {
        //A stream thread that is still inside libiio would crash the JVM if its context were destroyed now
        boolean lingering = !reapLingeringStream(0);
        Thread lingeringThread = mLingeringStreamThread;
        IioBuffer lingeringBuffer = mLingeringBuffer;
        mLingeringStreamThread = null;
        mLingeringBuffer = null;

        IioContext context = mContext;
        mContext = null;
        mPhy = null;
        mLocalOscillator = null;
        mReceiveDevice = null;
        Arrays.fill(mReceivers, null);
        Arrays.fill(mStreamChannels, null);

        if(lingering)
        {
            mLog.warn("PlutoSDR stream thread is still stopping - its USB connection will be closed when it exits");
            ThreadPool.CACHED.execute(() -> closeWhenStopped(lingeringThread, lingeringBuffer, context));
        }
        else if(context != null)
        {
            closeQuietly(null, context);
        }
    }

    /**
     * Waits for a stream thread that didn't stop in time, then closes its sample buffer and the context.  If it
     * never exits, both are left open: destroying them under the thread would crash the JVM.
     */
    private static void closeWhenStopped(Thread thread, IioBuffer buffer, IioContext context)
    {
        try
        {
            thread.join(LINGERING_STREAM_TIMEOUT_MILLISECONDS);
        }
        catch(InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }

        if(thread.isAlive())
        {
            mLog.error("PlutoSDR stream thread is stuck in libiio - leaving its USB connection open.  Unplug the " +
                    "PlutoSDR or restart sdrtrunk to release it.");
            return;
        }

        closeQuietly(buffer, context);
    }

    /**
     * Closes a sample buffer and then a context, either of which can be null, logging errors.
     */
    private static void closeQuietly(IioBuffer buffer, IioContext context)
    {
        if(buffer != null)
        {
            try
            {
                buffer.close();
            }
            catch(RuntimeException e)
            {
                mLog.error("Error closing PlutoSDR sample buffer", e);
            }
        }

        if(context != null)
        {
            try
            {
                context.close();
            }
            catch(RuntimeException e)
            {
                mLog.error("Error closing PlutoSDR libiio context", e);
            }
        }
    }

    /**
     * Closes the sample buffer of a stream thread that didn't stop in time, once that thread has exited.  Called with
     * the lock held.
     * @param waitMilliseconds to wait for the thread, or 0 to check without waiting
     * @return true when no earlier stream thread is still running
     */
    private boolean reapLingeringStream(long waitMilliseconds)
    {
        Thread thread = mLingeringStreamThread;

        if(thread == null)
        {
            return true;
        }

        if(thread.isAlive() && waitMilliseconds > 0)
        {
            try
            {
                thread.join(waitMilliseconds);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }

        if(thread.isAlive())
        {
            return false;
        }

        mLog.info("PlutoSDR stream thread that was slow to stop has exited - closing its sample buffer");
        closeQuietly(mLingeringBuffer, null);
        mLingeringStreamThread = null;
        mLingeringBuffer = null;
        disableChannels();
        return true;
    }

    /**
     * Reads the USB serial number of the device at this controller's bus and port.  The device is closed again before
     * returning so that libiio can open it.
     * @return serial number, or null if it can't be read
     */
    private String readUsbSerial()
    {
        try(UsbContext usb = UsbDeviceLookup.createContext())
        {
            UsbDeviceInfo device = UsbDeviceLookup.find(usb, mBus, mPortAddress);

            if(device.serialNumberIndex() == 0)
            {
                return null;
            }

            try(UsbDeviceHandle handle = usb.open(device))
            {
                String serial = handle.readString(device.serialNumberIndex());
                return serial != null && !serial.isBlank() ? serial.trim() : null;
            }
            catch(UsbException e)
            {
                //Expected when the operating system driver doesn't let libusb open the device
                mLog.debug("Can't open PlutoSDR to read its USB serial number - " + LibUsb.errorName(e.code()));
            }
        }
        catch(SourceException e)
        {
            mLog.debug("Can't read PlutoSDR USB serial number - " + e.getMessage());
        }

        return null;
    }

    /**
     * Indicates if a libiio context description is for a PlutoSDR.
     */
    static boolean isPluto(IioContextInfo info)
    {
        if(!info.isUsb() || info.description() == null)
        {
            return false;
        }

        String description = info.description().toLowerCase(Locale.ROOT);
        return description.contains(String.format("%04x:%04x", USB_VENDOR_ID, USB_PRODUCT_ID)) ||
                description.contains("plutosdr") || description.contains("adalm-pluto");
    }

    /**
     * Finds the libiio context for the USB device.  The context is matched by serial number, or when the serial
     * number isn't available, by being the only PlutoSDR context.
     * @param serial of the USB device, or null when it can't be read
     * @param contexts from a libiio USB scan
     * @return matching context
     * @throws SourceException if there isn't exactly one match
     */
    static IioContextInfo findContext(String serial, List<IioContextInfo> contexts) throws SourceException
    {
        List<IioContextInfo> candidates = new ArrayList<>();

        for(IioContextInfo context : contexts)
        {
            if(isPluto(context))
            {
                if(serial != null && serial.equalsIgnoreCase(context.serial()))
                {
                    return context;
                }

                candidates.add(context);
            }
        }

        if(candidates.size() == 1 && (serial == null || candidates.getFirst().serial() == null))
        {
            return candidates.getFirst();
        }

        if(candidates.isEmpty())
        {
            throw new SourceException("libiio can't access the PlutoSDR - if using windows, install the PlutoSDR USB " +
                    "drivers from Analog Devices.  If using linux, check the PlutoSDR udev rules.");
        }

        if(serial == null)
        {
            throw new SourceException("Can't read the PlutoSDR USB serial number to choose between " +
                    candidates.size() + " PlutoSDR devices");
        }

        throw new SourceException("libiio can't access the PlutoSDR with serial number [" + serial +
                "] - it may be in use by another application");
    }

    /**
     * Default center frequency within the tunable range.
     */
    static long getDefaultFrequency(long minimum, long maximum)
    {
        return Math.clamp(FREQUENCY_DEFAULT, minimum, maximum);
    }

    /**
     * Default gain mode: slow attack AGC when the device supports it, otherwise the first mode.
     */
    static PlutoGainMode getDefaultGainMode(List<PlutoGainMode> modes)
    {
        return modes.contains(PlutoGainMode.DEFAULT) ? PlutoGainMode.DEFAULT : modes.getFirst();
    }

    /**
     * Splits an IIO list attribute value, such as "A_BALANCED B_BALANCED C_BALANCED".
     */
    static List<String> parseList(String value)
    {
        if(value == null || value.isBlank())
        {
            return List.of();
        }

        return List.of(value.trim().split("\\s+"));
    }

    /**
     * First value that isn't null or blank, or null.
     */
    private static String firstNonBlank(String... values)
    {
        for(String value : values)
        {
            if(value != null && !value.isBlank())
            {
                return value.trim();
            }
        }

        return null;
    }

    /**
     * Reads an attribute that the device might not have.
     * @return value, or null when it can't be read
     */
    private static String readOptional(IioChannel channel, String attribute)
    {
        try
        {
            return channel.read(attribute);
        }
        catch(IioException e)
        {
            mLog.debug("PlutoSDR doesn't report [" + channel.name() + "] attribute [" + attribute + "] - " +
                    e.getMessage());
            return null;
        }
    }

    /**
     * Reads the reference clock (xo_correction) range.  The nominal reference is 40 MHz on every Pluto; a board whose
     * reference reads far from that is taken at its reported value.
     */
    private void readReference()
    {
        mReferenceRange = null;
        mReferenceNominal = NOMINAL_REFERENCE_HZ;
        mReferencePpm = 0;
        mReferencePpmSet = false;

        try
        {
            long current = mPhy.readLong(ATTRIBUTE_REFERENCE);

            try
            {
                mReferenceRange = IioRange.parse(mPhy.read(ATTRIBUTE_REFERENCE_AVAILABLE), null);
            }
            catch(IioException e)
            {
                mLog.debug("PlutoSDR doesn't report its reference clock range - " + e.getMessage());
            }

            if(Math.abs(current - NOMINAL_REFERENCE_HZ) > NOMINAL_REFERENCE_HZ * REFERENCE_PPM_LIMIT / 1e6)
            {
                mReferenceNominal = current;
            }
            else
            {
                mReferencePpm = getReferencePpm(current, mReferenceNominal);
            }

            if(mReferenceRange == null)
            {
                long span = (long)(mReferenceNominal * REFERENCE_PPM_LIMIT / 1e6);
                mReferenceRange = new IioRange(mReferenceNominal - span, 1, mReferenceNominal + span);
            }
        }
        catch(IioException e)
        {
            mLog.debug("PlutoSDR reference clock correction isn't available - " + e.getMessage());
        }
    }

    /**
     * Reference clock frequency for a correction.
     * @param ppm correction, positive when the crystal runs fast
     * @param nominal reference frequency in Hertz
     */
    static long getReferenceFrequency(double ppm, long nominal)
    {
        return Math.round(nominal * (1.0 + ppm / 1e6));
    }

    /**
     * Correction for a reference clock frequency.
     */
    static double getReferencePpm(long reference, long nominal)
    {
        return Math.round((reference / (double)nominal - 1.0) * 1e6 * 100.0) / 100.0;
    }

    // ---------------------------------------------------------------------------------------------------- configuration

    @Override
    public void apply(TunerConfiguration tunerConfiguration) throws SourceException
    {
        if(!(tunerConfiguration instanceof PlutoTunerConfiguration config))
        {
            throw new IllegalArgumentException("Invalid tuner config:" + tunerConfiguration.getClass());
        }

        //Saved limits can be wider than this device, since Plutos report different tuning ranges.
        config.setMinimumFrequency(Math.max(config.getMinimumFrequency(), mMinimumTunableFrequency));
        config.setMaximumFrequency(Math.min(config.getMaximumFrequency() > 0 ? config.getMaximumFrequency() :
                mMaximumTunableFrequency, mMaximumTunableFrequency));

        if(config.getFrequency() < mMinimumTunableFrequency || config.getFrequency() > mMaximumTunableFrequency)
        {
            config.setFrequency(getDefaultFrequency(mMinimumTunableFrequency, mMaximumTunableFrequency));
        }

        PlutoPortMode portMode = config.getPortMode() != null ? config.getPortMode() : PlutoPortMode.DEFAULT;

        if(portMode.usesRx2() && !mSecondReceiver)
        {
            mLog.warn("PlutoSDR [" + getSerial() + "] isn't in two-receiver (2r2t) mode - using port 1 instead of [" +
                    portMode + "]");
            portMode = PlutoPortMode.RX1;
        }

        setPortMode(portMode);
        mPortModeConfigured = true;
        config.setPortMode(portMode);

        setBufferSampleCount(BUFFER_SIZES.contains(config.getBufferSampleCount()) ? config.getBufferSampleCount() :
                BUFFER_SIZE_DEFAULT);
        config.setBufferSampleCount(mBufferSampleCount);
        setKernelBufferCount(KERNEL_BUFFER_COUNTS.contains(config.getKernelBufferCount()) ?
                config.getKernelBufferCount() : KERNEL_BUFFER_COUNT_DEFAULT);
        config.setKernelBufferCount(mKernelBufferCount);

        PlutoSampleRate rate = PlutoSampleRate.getClosest(mSampleRates, config.getSampleRate());
        setSampleRate(rate);
        config.setSampleRate(rate.getRate());

        long bandwidth = config.getRfBandwidth() > 0 ? Math.clamp(config.getRfBandwidth(), mBandwidthRange.minimum(),
                mBandwidthRange.maximum()) : 0;
        setRfBandwidth(bandwidth);
        config.setRfBandwidth(bandwidth);

        //A configuration that has never set the crystal correction (null) leaves the Pluto's own correction alone
        if(isReferenceCorrectionAvailable() && config.getReferencePpm() != null)
        {
            double[] range = getReferencePpmRange();
            double ppm = Math.clamp(config.getReferencePpm(), range[0], range[1]);
            applyOptional("crystal correction", () -> setReferencePpm(ppm));
            config.setReferencePpm(mReferencePpm);
        }

        applyTuning(config);

        applyOptional("quadrature tracking", () -> setQuadratureTracking(config.isQuadratureTracking()));
        applyOptional("RF DC offset tracking", () -> setRfDcTracking(config.isRfDcTracking()));
        applyOptional("baseband DC offset tracking", () -> setBasebandDcTracking(config.isBasebandDcTracking()));

        if(config.getRfPort() != null && mRfPorts.contains(config.getRfPort()))
        {
            applyOptional("RF port", () -> setRfPort(config.getRfPort()));
        }

        readAdvancedSettings();
        config.setQuadratureTracking(mQuadratureTracking);
        config.setRfDcTracking(mRfDcTracking);
        config.setBasebandDcTracking(mBasebandDcTracking);
        config.setRfPort(mRfPort);

        for(int receiver = 0; receiver < getReceiverCount(); receiver++)
        {
            int gain = Math.clamp(config.getGain(receiver), GAIN_MINIMUM, GAIN_MAXIMUM);
            setGain(receiver, gain);
            config.setGain(receiver, gain);

            PlutoGainMode mode = mGainModes.contains(config.getGainMode(receiver)) ? config.getGainMode(receiver) :
                    getDefaultGainMode(mGainModes);
            setGainMode(receiver, mode);
            config.setGainMode(receiver, mode);
        }
    }

    /**
     * Applies the frequency, frequency limits, frequency correction and auto-PPM.  While either port is in use, the
     * shared frequency stays where it is: channels can have moved it away from the saved frequency, which is kept in
     * the configuration for the next start.
     */
    private void applyTuning(PlutoTunerConfiguration config) throws SourceException
    {
        getLock().lock();

        try
        {
            long saved = config.getFrequency();
            boolean inUse = isInUse();

            if(inUse)
            {
                config.setFrequency(getFrequency());
            }

            try
            {
                super.apply(config);
            }
            finally
            {
                if(inUse)
                {
                    config.setFrequency(saved);
                }
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    @FunctionalInterface
    private interface Setting
    {
        void apply() throws SourceException;
    }

    /**
     * Applies a setting that some firmware doesn't support, logging instead of failing the tuner.
     */
    private void applyOptional(String description, Setting setting)
    {
        try
        {
            setting.apply();
        }
        catch(SourceException e)
        {
            mLog.warn("PlutoSDR [" + getSerial() + "] - couldn't apply the " + description + " setting - " +
                    e.getMessage());
        }
    }

    private String getSerial()
    {
        return mDeviceInfo != null ? mDeviceInfo.serial() : mBus + ":" + mPortAddress;
    }

    // ---------------------------------------------------------------------------------------------------- frequency

    @Override
    public long getTunedFrequency() throws SourceException
    {
        return mFrequencyController.getTunedFrequency();
    }

    @Override
    public void setTunedFrequency(long frequency) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mLocalOscillator != null)
            {
                mLocalOscillator.writeLong(ATTRIBUTE_FREQUENCY, frequency);
                updateManualGainForBand(frequency);
            }
        }
        catch(IioException e)
        {
            throw new SourceException("Can't tune PlutoSDR to [" + frequency + "] - " + e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Sets the shared center frequency.  Port 2, when it's in use, follows.
     * @throws SourceException if port 2 has channels, or a reservation, that the new frequency would move
     */
    @Override
    public void setFrequency(long frequency) throws SourceException
    {
        getLock().lock();

        try
        {
            PlutoPort2TunerController port2 = mPort2;

            if(port2 != null && port2.isPortInUse() && frequency != getFrequency())
            {
                throw new SourceException("Can't retune the PlutoSDR: port 2 is in use or reserved, and " +
                        "both ports share one frequency");
            }

            super.setFrequency(frequency);
            syncPort2();
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Moves the shared center frequency for port 2.
     * @throws SourceException if port 1 has channels, or a reservation, that the new frequency would move
     */
    void setFrequencyForPort2(long frequency) throws SourceException
    {
        getLock().lock();

        try
        {
            if(isPortInUse() && frequency != getFrequency())
            {
                throw new SourceException("Can't retune the PlutoSDR: port 1 is in use or reserved, and " +
                        "both ports share one frequency");
            }

            super.setFrequency(frequency);
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public void setFrequencyCorrection(double correction) throws SourceException
    {
        getLock().lock();

        try
        {
            super.setFrequencyCorrection(correction);
            syncPort2();
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Brings port 2's frequency, correction and sample rate in line with this controller.  Called with the lock held.
     */
    private void syncPort2()
    {
        PlutoPort2TunerController port2 = mPort2;

        if(port2 != null)
        {
            port2.sync(getFrequency(), getFrequencyCorrection(), getCurrentSampleRate());
        }
    }

    // ---------------------------------------------------------------------------------------------------- port 2

    /**
     * Sets the check for a reservation of port 1's tuner.
     */
    void setReservation(BooleanSupplier reservation)
    {
        mReservation = reservation;
    }

    /**
     * Indicates if port 1 has channels or its tuner is reserved, such as by a survey, which has no channels while it
     * steps through its frequencies, or the gain optimizer is measuring it.
     */
    boolean isPortInUse()
    {
        return isLockedSampleRate() || isFrequencyHeld() || mReservation.getAsBoolean();
    }

    /**
     * Indicates if either port has channels or is reserved, so that the settings that both ports share can't change.
     */
    public boolean isInUse()
    {
        PlutoPort2TunerController port2 = mPort2;
        return isPortInUse() || (port2 != null && port2.isPortInUse());
    }

    /**
     * Attaches the port 2 tuner, in {@link PlutoPortMode#BOTH} mode.
     * @throws SourceException if the tuner isn't started or isn't using both ports
     */
    void attachPort2(PlutoPort2TunerController port2) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mContext == null)
            {
                throw new SourceException("PlutoSDR port 1 isn't running");
            }

            if(mPortMode != PlutoPortMode.BOTH)
            {
                throw new SourceException("PlutoSDR isn't set to use both ports");
            }

            mPort2 = port2;
            port2.setFrequencyExtents(mMinimumTunableFrequency, mMaximumTunableFrequency);
            syncPort2();
            updateStreaming();
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Detaches the port 2 tuner.
     */
    void detachPort2(PlutoPort2TunerController port2)
    {
        getLock().lock();

        try
        {
            if(mPort2 == port2)
            {
                mPort2 = null;
                updateStreaming();
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    // ---------------------------------------------------------------------------------------------------- port mode

    /**
     * Indicates if the Pluto has a second receiver (two-receiver/2r2t mode, or an AD9361 board).
     */
    public boolean hasSecondReceiver()
    {
        return mSecondReceiver;
    }

    /**
     * Port modes that this Pluto supports.
     */
    public List<PlutoPortMode> getPortModes()
    {
        return mSecondReceiver ? List.of(PlutoPortMode.values()) : List.of(PlutoPortMode.RX1);
    }

    public PlutoPortMode getPortMode()
    {
        return mPortMode;
    }

    /**
     * Sets the receive ports.  A running stream restarts with the new ports.  The port 2 tuner of
     * {@link PlutoPortMode#BOTH} is added and removed by the tuner manager when the tuner is enabled, so a change into
     * or out of BOTH is made by saving the configuration and restarting the tuner.  It's refused on a tuner that is
     * running, where it would leave the port 2 tuner out of step with the device.
     * @throws SourceException if the Pluto doesn't have the second receiver, either port is in use, the change needs a
     * restart, or the stream doesn't restart (the ports then stay as they were)
     */
    public void setPortMode(PlutoPortMode mode) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mode == mPortMode)
            {
                return;
            }

            if(mode.usesRx2() && !mSecondReceiver)
            {
                throw new SourceException("This PlutoSDR has one receiver - set it to two-receiver (2r2t) mode to " +
                        "use port 2");
            }

            if(mPortModeConfigured && (mode == PlutoPortMode.BOTH || mPortMode == PlutoPortMode.BOTH))
            {
                throw new SourceException("Can't change the PlutoSDR ports from [" + mPortMode + "] to [" + mode +
                        "] while the tuner is running - disable the tuner, change the ports, then enable it");
            }

            if(isInUse())
            {
                throw new SourceException("Can't change PlutoSDR ports while channels are active or the tuner is " +
                        "reserved");
            }

            //Gain settings of a receiver that wasn't in use
            for(int receiver = 0; receiver < getReceiverCount(); receiver++)
            {
                if(mGainMode[receiver] == null && !mGainModes.isEmpty())
                {
                    setGainMode(receiver, getDefaultGainMode(mGainModes));
                }
            }

            PlutoPortMode previous = mPortMode;
            restartStreamFor(() -> mPortMode = mode, () -> mPortMode = previous);
        }
        finally
        {
            getLock().unlock();
        }
    }

    private int getReceiverCount()
    {
        return mSecondReceiver ? 2 : 1;
    }

    /**
     * Receiver (0 = RX1, 1 = RX2) of this tuner: port 1, or port 2 in RX2-only mode.
     */
    public int getPrimaryReceiver()
    {
        return mPortMode.getPrimaryReceiver();
    }

    // ---------------------------------------------------------------------------------------------------- sample rate

    @Override
    public double getCurrentSampleRate()
    {
        return mSampleRate != null ? mSampleRate.getRate() : 0;
    }

    /**
     * Sample rates supported by the device.
     */
    public List<PlutoSampleRate> getSampleRates()
    {
        return mSampleRates;
    }

    /**
     * Current sample rate.
     */
    public PlutoSampleRate getPlutoSampleRate()
    {
        return mSampleRate;
    }

    /**
     * Sets the sample rate of both ports, and the analog filter bandwidth when it follows the sample rate.  The AD9363
     * changes its rate without restarting the sample stream.
     * @param rate to set
     * @throws SourceException if the sample rate is locked or can't be set
     */
    public void setSampleRate(PlutoSampleRate rate) throws SourceException
    {
        getLock().lock();

        try
        {
            if(rate != mSampleRate && mReceivers[0] != null)
            {
                if(isInUse())
                {
                    throw new SourceException("Can't change PlutoSDR sample rate while channels are allocated or the " +
                            "tuner is reserved");
                }

                try
                {
                    mReceivers[0].writeLong(ATTRIBUTE_SAMPLE_RATE, rate.getRate());
                }
                catch(IioException e)
                {
                    throw new SourceException("Can't set PlutoSDR sample rate to [" + rate + "] - " + e.getMessage(), e);
                }

                mSampleRate = rate;
                mSamplesPerMillisecond = rate.getRate() / 1000.0f;
                mFrequencyController.setSampleRate(rate.getRate());
                mStreamMonitor.setExpectedSampleRate(rate.getRate());
                writeBandwidth();
                syncPort2();
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    // ---------------------------------------------------------------------------------------------------- gain

    /**
     * Gain control modes supported by the device.
     */
    public List<PlutoGainMode> getGainModes()
    {
        return mGainModes;
    }

    /**
     * Gain control mode of this tuner's receiver, or null before the tuner is started.
     */
    public PlutoGainMode getGainMode()
    {
        return getGainMode(getPrimaryReceiver());
    }

    /**
     * Gain control mode of a receiver (0 = RX1, 1 = RX2), or null before it's set.
     */
    public PlutoGainMode getGainMode(int receiver)
    {
        return mGainMode[receiver];
    }

    public void setGainMode(PlutoGainMode mode) throws SourceException
    {
        setGainMode(getPrimaryReceiver(), mode);
    }

    /**
     * Sets the gain control mode of a receiver.  In manual mode, the receiver's manual gain is applied.
     * @param receiver 0 for RX1, 1 for RX2
     * @param mode to set
     * @throws SourceException if the mode can't be set
     */
    public void setGainMode(int receiver, PlutoGainMode mode) throws SourceException
    {
        getLock().lock();

        try
        {
            IioChannel channel = mReceivers[receiver];

            if(channel != null)
            {
                channel.write(ATTRIBUTE_GAIN_MODE, mode.getValue());
                mGainMode[receiver] = mode;

                if(mode == PlutoGainMode.MANUAL)
                {
                    channel.writeDouble(ATTRIBUTE_GAIN, getApplicableGain(mGain[receiver]));
                }
            }
        }
        catch(IioException e)
        {
            throw new SourceException("Can't set PlutoSDR RX" + (receiver + 1) + " gain mode to [" + mode + "] - " +
                    e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Writes the manual gain of the receivers in manual mode again when a retune moves into a band with a different
     * gain maximum, so that a gain that was capped in one band isn't left capped (or left above the maximum) in the
     * next.  Called with the lock held, after the local oscillator moved.
     * @param frequency of the local oscillator
     */
    private void updateManualGainForBand(long frequency)
    {
        int maximum = getMaximumGain(frequency);

        if(maximum == mGainBandMaximum)
        {
            return;
        }

        boolean applied = true;

        for(int receiver = 0; receiver < mReceivers.length; receiver++)
        {
            IioChannel channel = mReceivers[receiver];

            if(channel != null && mGainMode[receiver] == PlutoGainMode.MANUAL)
            {
                try
                {
                    channel.writeDouble(ATTRIBUTE_GAIN, Math.min(mGain[receiver], maximum));
                }
                catch(IioException e)
                {
                    applied = false;
                    mLog.warn("PlutoSDR [" + getSerial() + "] - couldn't reapply the RX" + (receiver + 1) +
                            " manual gain of " + mGain[receiver] + " dB after a retune - " + e.getMessage());
                }
            }
        }

        //After a failed write, the next retune tries again
        if(applied)
        {
            mGainBandMaximum = maximum;
        }
    }

    /**
     * Highest manual gain of the AD9361 standard gain table at a local oscillator frequency (ADI driver documentation:
     * 73 dB from 70 to 1300 MHz, 71 dB from 1300 to 4000 MHz, 62 dB from 4000 to 6000 MHz).
     */
    static int getMaximumGain(long frequency)
    {
        if(frequency > 4_000_000_000L)
        {
            return 62;
        }

        return frequency > 1_300_000_000L ? 71 : 73;
    }

    /**
     * Highest manual gain at the current frequency.
     */
    int getMaximumGain()
    {
        return getMaximumGain(mFrequencyController.getTunedFrequency());
    }

    /**
     * Gain ladder of this tuner's receiver for the gain optimizer, or null when manual gain isn't available.
     */
    @Override
    public GainLadder getGainLadder()
    {
        return getGainLadder(getPrimaryReceiver());
    }

    /**
     * Gain ladder of a receiver (0 = RX1, 1 = RX2), or null before the tuner is started or when the device doesn't
     * support manual gain.
     */
    GainLadder getGainLadder(int receiver)
    {
        return getGainMode(receiver) != null && getGainModes().contains(PlutoGainMode.MANUAL) ?
                new PlutoGainLadder(this, receiver) : null;
    }

    /**
     * Manual gain that the AD9363 accepts at the current frequency.
     */
    private int getApplicableGain(int gain)
    {
        return Math.min(gain, getMaximumGain());
    }

    /**
     * Manual gain in dB of this tuner's receiver.
     */
    public int getGain()
    {
        return getGain(getPrimaryReceiver());
    }

    /**
     * Manual gain in dB of a receiver.
     */
    public int getGain(int receiver)
    {
        return mGain[receiver];
    }

    public void setGain(int gain) throws SourceException
    {
        setGain(getPrimaryReceiver(), gain);
    }

    /**
     * Sets a receiver's manual gain, which is applied when its gain mode is manual.  The AGC modes set the gain
     * themselves.
     * @param receiver 0 for RX1, 1 for RX2
     * @param gain in dB, 0 to 71
     * @throws SourceException if the gain can't be set
     */
    public void setGain(int receiver, int gain) throws SourceException
    {
        getLock().lock();

        try
        {
            mGain[receiver] = gain;
            IioChannel channel = mReceivers[receiver];

            if(channel != null && mGainMode[receiver] == PlutoGainMode.MANUAL)
            {
                channel.writeDouble(ATTRIBUTE_GAIN, getApplicableGain(gain));
            }
        }
        catch(IioException e)
        {
            throw new SourceException("Can't set PlutoSDR RX" + (receiver + 1) + " gain to [" + gain + "] - " +
                    e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Current gain of a receiver as reported by the AD9363, which the AGC modes change continuously.  This doesn't
     * wait for the controller lock, which is held while the stream stops or restarts and while the crystal correction
     * steps: when the lock is busy, the last gain read is returned instead.  It reads the device over USB, so call it
     * off the JavaFX thread.
     * @return gain in dB, or NaN when it can't be read
     */
    public double readCurrentGain(int receiver)
    {
        if(!getLock().tryLock())
        {
            return getLastGain(receiver);
        }

        try
        {
            IioChannel channel = mReceivers[receiver];
            double gain = channel != null ? channel.readDouble(ATTRIBUTE_GAIN) : Double.NaN;

            if(receiver == 0)
            {
                mCurrentGainRx1 = gain;
            }
            else
            {
                mCurrentGainRx2 = gain;
            }

            return gain;
        }
        catch(IioException e)
        {
            return Double.NaN;
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Last gain read from a receiver by {@link #readCurrentGain(int)}, without accessing the device.
     * @return gain in dB, or NaN when it hasn't been read
     */
    public double getLastGain(int receiver)
    {
        return receiver == 0 ? mCurrentGainRx1 : mCurrentGainRx2;
    }

    // ---------------------------------------------------------------------------------------------------- advanced

    /**
     * Range of the analog filter bandwidth
     */
    public IioRange getRfBandwidthRange()
    {
        return mBandwidthRange;
    }

    /**
     * Analog low-pass filter bandwidth in Hertz, or 0 when it follows the sample rate.
     */
    public long getRfBandwidth()
    {
        return mBandwidth;
    }

    /**
     * Sets the analog low-pass filter bandwidth of both receivers.
     * @param bandwidth in Hertz, or 0 to follow the sample rate
     */
    public void setRfBandwidth(long bandwidth) throws SourceException
    {
        getLock().lock();

        try
        {
            mBandwidth = bandwidth;
            writeBandwidth();
        }
        finally
        {
            getLock().unlock();
        }
    }

    private void writeBandwidth() throws SourceException
    {
        long bandwidth = mBandwidth > 0 ? mBandwidth : (mSampleRate != null ? mSampleRate.getRate() : 0);

        if(bandwidth > 0 && mReceivers[0] != null)
        {
            bandwidth = Math.clamp(bandwidth, mBandwidthRange.minimum(), mBandwidthRange.maximum());

            try
            {
                mReceivers[0].writeLong(ATTRIBUTE_BANDWIDTH, bandwidth);
            }
            catch(IioException e)
            {
                throw new SourceException("Can't set PlutoSDR RF bandwidth to [" + bandwidth + "] - " +
                        e.getMessage(), e);
            }
        }
    }

    public boolean isQuadratureTracking()
    {
        return mQuadratureTracking;
    }

    /**
     * Turns the AD9363's IQ imbalance (quadrature) tracking on or off.
     */
    public void setQuadratureTracking(boolean enabled) throws SourceException
    {
        mQuadratureTracking = writeFlag(ATTRIBUTE_QUADRATURE_TRACKING, enabled, "quadrature tracking");
    }

    public boolean isRfDcTracking()
    {
        return mRfDcTracking;
    }

    /**
     * Turns the AD9363's RF DC offset tracking on or off.
     */
    public void setRfDcTracking(boolean enabled) throws SourceException
    {
        mRfDcTracking = writeFlag(ATTRIBUTE_RF_DC_TRACKING, enabled, "RF DC offset tracking");
    }

    public boolean isBasebandDcTracking()
    {
        return mBasebandDcTracking;
    }

    /**
     * Turns the AD9363's baseband DC offset tracking on or off.
     */
    public void setBasebandDcTracking(boolean enabled) throws SourceException
    {
        mBasebandDcTracking = writeFlag(ATTRIBUTE_BB_DC_TRACKING, enabled, "baseband DC offset tracking");
    }

    /**
     * Writes an on/off attribute and reads it back.
     * @return the state that the device reports after the write
     * @throws SourceException if the write fails, or the device doesn't take the new state
     */
    private boolean writeFlag(String attribute, boolean enabled, String description) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mReceivers[0] == null)
            {
                return enabled;
            }

            mReceivers[0].write(attribute, enabled ? "1" : "0");
            boolean actual = readFlag(attribute, enabled);

            if(actual != enabled)
            {
                throw new SourceException("PlutoSDR didn't take the " + description + " setting - it reports " +
                        (actual ? "on" : "off"));
            }

            return actual;
        }
        catch(IioException e)
        {
            throw new SourceException("Can't set PlutoSDR " + description + " - " + e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Reads an on/off attribute of the receivers.
     * @param fallback when it can't be read
     */
    private boolean readFlag(String attribute, boolean fallback)
    {
        String value = mReceivers[0] != null ? readOptional(mReceivers[0], attribute) : null;
        return value != null ? value.trim().startsWith("1") : fallback;
    }

    /**
     * Reads the device's current advanced settings (tracking loops, RF port and crystal correction), so that the
     * editor shows what the Pluto is actually using.
     */
    public void readAdvancedSettings()
    {
        getLock().lock();

        try
        {
            if(mReceivers[0] == null)
            {
                return;
            }

            mQuadratureTracking = readFlag(ATTRIBUTE_QUADRATURE_TRACKING, mQuadratureTracking);
            mRfDcTracking = readFlag(ATTRIBUTE_RF_DC_TRACKING, mRfDcTracking);
            mBasebandDcTracking = readFlag(ATTRIBUTE_BB_DC_TRACKING, mBasebandDcTracking);
            String port = readOptional(mReceivers[0], ATTRIBUTE_RF_PORT);

            if(port != null)
            {
                mRfPort = port.trim();
            }

            if(mPhy != null && mReferenceRange != null)
            {
                try
                {
                    mReferencePpm = getReferencePpm(mPhy.readLong(ATTRIBUTE_REFERENCE), mReferenceNominal);
                }
                catch(IioException e)
                {
                    mLog.debug("Can't read PlutoSDR reference clock - " + e.getMessage());
                }
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * RF input ports of the AD9363 receivers, such as A_BALANCED.  The Pluto's receive connectors are wired to port A.
     */
    public List<String> getRfPorts()
    {
        return mRfPorts;
    }

    public String getRfPort()
    {
        return mRfPort;
    }

    /**
     * Selects the AD9363 RF input port of the receivers.
     */
    public void setRfPort(String port) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mReceivers[0] != null)
            {
                mReceivers[0].write(ATTRIBUTE_RF_PORT, port);
                String actual = readOptional(mReceivers[0], ATTRIBUTE_RF_PORT);
                mRfPort = actual != null ? actual.trim() : port;
            }
        }
        catch(IioException e)
        {
            throw new SourceException("The PlutoSDR doesn't accept RF input [" + port + "] - " + e.getMessage() +
                    ".  The Pluto's receive connectors are wired to A_BALANCED.", e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Indicates if the reference clock (crystal) correction is available
     */
    public boolean isReferenceCorrectionAvailable()
    {
        return mReferenceRange != null;
    }

    /**
     * Reference clock correction in PPM.
     */
    public double getReferencePpm()
    {
        return mReferencePpm;
    }

    /**
     * Indicates if sdrtrunk has set the crystal correction, from the configuration or the editor.  When it hasn't,
     * the Pluto is using its own correction, which isn't saved to the configuration.
     */
    public boolean isReferencePpmSet()
    {
        return mReferencePpmSet;
    }

    /**
     * Range of the crystal correction that can be set, in PPM: {minimum, maximum}, or null when the correction isn't
     * available.  The driver's xo_correction_available window is centered on the current value, but its width is
     * set by the clock-accuracy of the Pluto's devicetree (200 PPM on most, 0.5 PPM on some firmware), which limits
     * the correction around 40 MHz.
     */
    public double[] getReferencePpmRange()
    {
        IioRange range = mReferenceRange;

        if(range == null)
        {
            return null;
        }

        //The driver reports a window around the current value; its width is what it allows around the nominal 40 MHz
        long halfWidth = (range.maximum() - range.minimum()) / 2;

        if(halfWidth <= 0)
        {
            double ppm = getReferencePpm(range.minimum(), mReferenceNominal);
            return new double[]{ppm, ppm};
        }

        double limit = Math.min(REFERENCE_PPM_LIMIT,
                Math.floor((halfWidth + 1) * 1e6 / mReferenceNominal * 100) / 100);
        return new double[]{-limit, limit};
    }

    /**
     * Corrects the Pluto's reference clock (crystal) frequency.  Unlike the PPM setting that all tuners have, which
     * moves the tuned frequency, this corrects the AD9363 itself, so the sample rate is corrected as well.  Use one or
     * the other.  The driver only accepts a value close to the current one (xo_correction_available), so the value is
     * stepped through that window, with the sample stream paused, until it reaches the requested correction.
     * @param ppm correction, positive when the crystal runs fast
     * @throws SourceException if the device doesn't accept the correction
     */
    public void setReferencePpm(double ppm) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mPhy == null || mReferenceRange == null)
            {
                return;
            }

            double[] limits = getReferencePpmRange();

            if(ppm < limits[0] - 0.005 || ppm > limits[1] + 0.005)
            {
                throw new SourceException(String.format("This PlutoSDR accepts a crystal correction of %.2f to " +
                        "%.2f PPM.  Use the PPM setting under Frequency Correction instead.", limits[0], limits[1]));
            }

            //From here the Pluto's correction is sdrtrunk's, even if stepping stops part way
            mReferencePpmSet = true;

            long target = getReferenceFrequency(ppm, mReferenceNominal);

            if(mPhy.readLong(ATTRIBUTE_REFERENCE) != target)
            {
                Exception[] failure = {null};
                restartStreamFor(() -> {
                    try
                    {
                        stepReference(target);
                    }
                    catch(IioException | SourceException e)
                    {
                        failure[0] = e;
                    }
                }, null);

                if(failure[0] instanceof IioException iioException)
                {
                    throw iioException;
                }
                else if(failure[0] instanceof SourceException sourceException)
                {
                    readAdvancedSettings();
                    throw sourceException;
                }
            }

            mReferencePpm = getReferencePpm(mPhy.readLong(ATTRIBUTE_REFERENCE), mReferenceNominal);
        }
        catch(IioException e)
        {
            readAdvancedSettings();
            throw new SourceException("The PlutoSDR didn't accept the crystal correction - " + e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Moves xo_correction to the target in steps that stay inside the window the driver currently accepts, then
     * sets the sample rate and frequency again from the new reference.
     */
    private void stepReference(long target) throws IioException, SourceException
    {
        for(int step = 0; step < REFERENCE_MAXIMUM_STEPS; step++)
        {
            long current = mPhy.readLong(ATTRIBUTE_REFERENCE);

            if(current == target)
            {
                break;
            }

            IioRange window = IioRange.parse(mPhy.read(ATTRIBUTE_REFERENCE_AVAILABLE), mReferenceRange);
            long next = Math.clamp(target, window.minimum(), window.maximum());

            if(next == current)
            {
                throw new IioException(String.format("it stops at %.2f PPM (it accepts %d to %d Hz)",
                        getReferencePpm(current, mReferenceNominal), window.minimum(), window.maximum()));
            }

            try
            {
                mPhy.writeLong(ATTRIBUTE_REFERENCE, next);
            }
            catch(IioException e)
            {
                throw new IioException(String.format("it refused %d Hz (%.2f PPM).  This Pluto's firmware limits the " +
                        "crystal correction; use the PPM under Frequency Correction for the rest", next,
                        getReferencePpm(next, mReferenceNominal)), e);
            }
        }

        mReferenceRange = IioRange.parse(mPhy.read(ATTRIBUTE_REFERENCE_AVAILABLE), mReferenceRange);

        //The AD9363 recalculates its clocks: set the sample rate and frequency again from the new reference
        if(mSampleRate != null && mReceivers[0] != null)
        {
            mReceivers[0].writeLong(ATTRIBUTE_SAMPLE_RATE, mSampleRate.getRate());
            writeBandwidth();
        }

        if(mLocalOscillator != null && mFrequencyController.getTunedFrequency() > 0)
        {
            mLocalOscillator.writeLong(ATTRIBUTE_FREQUENCY, mFrequencyController.getTunedFrequency());
        }
    }

    public int getKernelBufferCount()
    {
        return mKernelBufferCount;
    }

    /**
     * Sets the number of buffers that the Pluto queues for the USB link.  More buffers ride out longer pauses of the
     * computer.  A running stream restarts when the value changes.
     * @throws SourceException if the stream doesn't restart with the new value, which is then undone
     */
    public void setKernelBufferCount(int count) throws SourceException
    {
        getLock().lock();

        try
        {
            int previous = mKernelBufferCount;

            if(count != previous)
            {
                restartStreamFor(() -> mKernelBufferCount = count, () -> mKernelBufferCount = previous);
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Sets the complex samples per receiver in each USB buffer.  A running stream restarts when the value changes.
     * @throws SourceException if the stream doesn't restart with the new value, which is then undone
     */
    public void setBufferSampleCount(int samples) throws SourceException
    {
        getLock().lock();

        try
        {
            int previous = mBufferSampleCount;

            if(samples != previous)
            {
                restartStreamFor(() -> mBufferSampleCount = samples, () -> mBufferSampleCount = previous);
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Makes a change with the stream stopped, then starts a stream that was running again.  If it doesn't start, the
     * change is undone and the stream is started as it was.  If that fails as well, or the change can't be undone, a
     * tuner error is reported, since the listeners no longer receive samples.
     * @param change to make
     * @param undo of the change, or null when it can't be undone
     * @throws SourceException if the stream didn't start after the change
     */
    private void restartStreamFor(Runnable change, Runnable undo) throws SourceException
    {
        getLock().lock();

        try
        {
            boolean streaming = isStreaming();

            if(streaming)
            {
                stopStream();
            }

            change.run();

            if(streaming)
            {
                try
                {
                    startStream();
                }
                catch(SourceException e)
                {
                    if(undo != null)
                    {
                        undo.run();
                        updateStreaming();
                    }
                    else
                    {
                        streamStartFailed(e);
                    }

                    throw e;
                }
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Lowest frequency that the device can tune.
     */
    public long getMinimumTunableFrequency()
    {
        return mMinimumTunableFrequency;
    }

    /**
     * Highest frequency that the device can tune.
     */
    public long getMaximumTunableFrequency()
    {
        return mMaximumTunableFrequency;
    }

    /**
     * Device information, available once the tuner has been started.
     */
    public PlutoDeviceInformation getDeviceInfo()
    {
        return mDeviceInfo;
    }

    /**
     * Current sample stream measurements.
     */
    public PlutoStreamStatistics getStreamStatistics()
    {
        return mStreamMonitor.getStatistics();
    }

    // ---------------------------------------------------------------------------------------------------- streaming

    /**
     * Adds the IQ buffer listener and automatically starts streaming, if not already started.
     */
    @Override
    public void addBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            if(mContext != null)
            {
                super.addBufferListener(listener);
                updateStreaming();
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Removes the IQ buffer listener and stops streaming if neither port has listeners.
     */
    @Override
    public void removeBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            super.removeBufferListener(listener);
            updateStreaming();
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Starts or stops the stream to match the listeners of both ports.  A stream that doesn't start is reported as a
     * tuner error.  Called with the lock held.
     */
    void updateStreaming()
    {
        PlutoPort2TunerController port2 = mPort2;
        boolean wanted = mContext != null && (hasBufferListeners() ||
                (mPortMode == PlutoPortMode.BOTH && port2 != null && port2.hasBufferListeners()));

        if(wanted && !isStreaming())
        {
            try
            {
                startStream();
            }
            catch(SourceException se)
            {
                streamStartFailed(se);
            }
        }
        else if(!wanted && isStreaming())
        {
            stopStream();
        }
    }

    /**
     * Reports a stream that has listeners but didn't start as a tuner error, instead of leaving the tuner enabled
     * without samples.  Called with the lock held.
     */
    private void streamStartFailed(SourceException failure)
    {
        mLog.error("Error starting streaming on PlutoSDR tuner", failure);
        IioContext context = mContext;
        //Reported from another thread, since reporting the error stops the tuner and its channels, and the caller can be
        //a channel that is starting
        ThreadPool.CACHED.execute(() -> {
            boolean failed;
            getLock().lock();

            try
            {
                //Not when the tuner was stopped, or a stream was started, in the meantime
                failed = context != null && mContext == context && !isStreaming();
            }
            finally
            {
                getLock().unlock();
            }

            if(failed)
            {
                setErrorMessage("PlutoSDR sample stream didn't start - " + failure.getMessage());
            }
        });
    }

    /**
     * Stream channels (cf-ad9361-lpc voltage0..3) for the port mode.
     */
    static int[] getStreamChannelIndexes(PlutoPortMode mode)
    {
        return switch(mode)
        {
            case RX1 -> new int[]{0, 1};
            case RX2 -> new int[]{2, 3};
            case BOTH -> new int[]{0, 1, 2, 3};
        };
    }

    /**
     * Enables the channels for the port mode, creates the sample buffer and starts the stream thread.  Called with the
     * lock held.
     */
    private void startStream() throws SourceException
    {
        //libiio allows one buffer per device: an earlier stream's buffer must be closed first
        if(!reapLingeringStream(STREAM_STOP_TIMEOUT_MILLISECONDS))
        {
            throw new SourceException("PlutoSDR's previous sample stream hasn't stopped yet");
        }

        IioBuffer buffer = null;
        PlutoPortMode mode = mPortMode;
        int[] channels = getStreamChannelIndexes(mode);

        try
        {
            boolean[] wanted = new boolean[mStreamChannels.length];

            for(int index : channels)
            {
                wanted[index] = true;
            }

            for(int index = 0; index < mStreamChannels.length; index++)
            {
                IioChannel channel = mStreamChannels[index];

                if(channel == null)
                {
                    if(wanted[index])
                    {
                        throw new SourceException("PlutoSDR doesn't have receive channel [" + STREAM_CHANNELS[index] +
                                "]");
                    }
                }
                else if(wanted[index])
                {
                    channel.enable();
                }
                else
                {
                    channel.disable();
                }
            }

            try
            {
                mReceiveDevice.setKernelBuffersCount(mKernelBufferCount);
            }
            catch(IioException e)
            {
                mLog.debug("Can't set PlutoSDR kernel buffer count - " + e.getMessage());
            }

            buffer = mReceiveDevice.createBuffer(mBufferSampleCount);
            long step = buffer.step();
            long expectedStep = (long)channels.length * BYTES_PER_VALUE;

            if(step != expectedStep)
            {
                throw new SourceException("PlutoSDR sample buffer has an unexpected format - [" + step +
                        "] bytes per sample instead of " + expectedStep);
            }
        }
        catch(IioException | RuntimeException | SourceException e)
        {
            if(buffer != null)
            {
                buffer.close();
            }

            disableChannels();

            if(e instanceof SourceException se)
            {
                throw se;
            }

            throw new SourceException("Can't start PlutoSDR sample stream - " + e.getMessage(), e);
        }

        boolean overflowDetection = clearOverflow();
        mStreamMonitor.start(mode.getReceiverCount(), getCurrentSampleRate(), overflowDetection);

        IioBuffer streamBuffer = buffer;
        IioDevice receiveDevice = mReceiveDevice;
        Object token = new Object();
        mBuffer = streamBuffer;
        mStreamToken = token;
        mStreamThread = new Thread(() -> stream(token, streamBuffer, receiveDevice, mode, overflowDetection),
                "sdrtrunk PlutoSDR " + getSerial());
        mStreamThread.setDaemon(true);
        mStreamThread.setPriority(Thread.MAX_PRIORITY);
        mStreamThread.start();
    }

    /**
     * Clears the DMA overflow flag.
     * @return true if the flag can be read, so overflows can be detected
     */
    private boolean clearOverflow()
    {
        try
        {
            mReceiveDevice.writeRegister(DMA_STATUS_REGISTER, DMA_OVERFLOW);
            mReceiveDevice.readRegister(DMA_STATUS_REGISTER);
            return true;
        }
        catch(IioException | RuntimeException e)
        {
            mLog.info("PlutoSDR overflow detection isn't available - " + e.getMessage());
            return false;
        }
    }

    /**
     * Stops the stream thread and closes the sample buffer.  Called with the lock held.
     */
    private void stopStream()
    {
        Thread thread = mStreamThread;
        IioBuffer buffer = mBuffer;
        mStreamToken = null;
        mStreamThread = null;
        mBuffer = null;
        mStreamMonitor.stop();

        if(buffer != null)
        {
            buffer.cancel();
        }

        if(thread != null && thread != Thread.currentThread())
        {
            try
            {
                thread.join(STREAM_STOP_TIMEOUT_MILLISECONDS);
            }
            catch(InterruptedException e)
            {
                Thread.currentThread().interrupt();
            }
        }

        if(thread != null && thread != Thread.currentThread() && thread.isAlive())
        {
            //Neither the buffer nor the context can be destroyed while the thread might still be using them: they're
            //closed once it exits (reapLingeringStream, or closeContext)
            mLog.warn("PlutoSDR stream thread didn't stop within " + STREAM_STOP_TIMEOUT_MILLISECONDS +
                    " ms - leaving its sample buffer open until it does");
            mLingeringStreamThread = thread;
            mLingeringBuffer = buffer;
            return;
        }

        if(buffer != null)
        {
            closeQuietly(buffer, null);
        }

        disableChannels();
    }

    /**
     * Indicates if the sample stream is running.
     */
    private boolean isStreaming()
    {
        return mStreamToken != null;
    }

    /**
     * Disables the stream channels, ignoring errors.
     */
    private void disableChannels()
    {
        try
        {
            for(IioChannel channel : mStreamChannels)
            {
                if(channel != null)
                {
                    channel.disable();
                }
            }
        }
        catch(RuntimeException e)
        {
            mLog.error("Error disabling PlutoSDR receive channels", e);
        }
    }

    /**
     * Receives samples on the stream thread and dispatches them to the buffer listeners of the ports until the stream is
     * stopped or fails.  A failure, such as when the device is unplugged, is reported as a tuner error.
     * @param token of this stream: the thread runs while it's the current stream token
     * @param buffer to refill
     * @param receiveDevice that owns the buffer
     * @param mode of the stream
     * @param overflowDetection true when the DMA overflow flag can be read
     */
    private void stream(Object token, IioBuffer buffer, IioDevice receiveDevice, PlutoPortMode mode,
                        boolean overflowDetection)
    {
        int valuesPerSample = mode.getReceiverCount() * 2;
        short[] samples = new short[mBufferSampleCount * valuesPerSample];
        String failure = null;
        long nextOverflowCheck = System.nanoTime() + OVERFLOW_CHECK_INTERVAL_NANOSECONDS;
        boolean checkOverflow = overflowDetection;

        while(mStreamToken == token)
        {
            try
            {
                int count = buffer.refill(samples);

                //Stopped during the refill: these samples aren't for the listeners, or the stream, that came after
                if(mStreamToken != token)
                {
                    break;
                }

                if(count > 0)
                {
                    long timestamp = System.currentTimeMillis();
                    float samplesPerMillisecond = mSamplesPerMillisecond;
                    mStreamMonitor.buffer((long)count * BYTES_PER_VALUE, count / valuesPerSample);

                    if(mode == PlutoPortMode.BOTH)
                    {
                        float[][] ports = deinterleave(samples, count);
                        broadcast(new FloatNativeBuffer(ports[0], timestamp, samplesPerMillisecond));
                        PlutoPort2TunerController port2 = mPort2;

                        if(port2 != null)
                        {
                            port2.dispatch(new FloatNativeBuffer(ports[1], timestamp, samplesPerMillisecond));
                        }
                    }
                    else
                    {
                        broadcast(new FloatNativeBuffer(scale(samples, count), timestamp, samplesPerMillisecond));
                    }
                }

                if(checkOverflow && System.nanoTime() >= nextOverflowCheck)
                {
                    nextOverflowCheck = System.nanoTime() + OVERFLOW_CHECK_INTERVAL_NANOSECONDS;
                    checkOverflow = checkOverflow(receiveDevice);
                }
            }
            catch(IioException e)
            {
                //A refill that fails because this stream was stopped (cancelled) isn't an error
                if(mStreamToken == token)
                {
                    //ETIMEDOUT: 110 on linux, 138 on windows, 60 on macOS
                    if(e.code() == 110 || e.code() == 138 || e.code() == 60)
                    {
                        mStreamMonitor.timeout();
                    }

                    failure = e.getMessage();
                }

                break;
            }
            catch(RuntimeException e)
            {
                mLog.error("Error dispatching PlutoSDR sample buffer", e);
            }
        }

        if(failure != null)
        {
            String message = "PlutoSDR sample stream stopped - " + failure;
            mLog.error(message);
            //Reported from another thread, since reporting the error stops the tuner, which waits for this thread
            ThreadPool.CACHED.execute(() -> {
                //Not when the stream was stopped, or replaced by a newer stream, in the meantime
                if(mStreamToken == token)
                {
                    setErrorMessage(message);
                }
            });
        }
    }

    /**
     * Reads and clears the DMA overflow flag on the stream thread.
     * @return false when the flag can no longer be read
     */
    private boolean checkOverflow(IioDevice receiveDevice)
    {
        try
        {
            int status = receiveDevice.readRegister(DMA_STATUS_REGISTER);

            if((status & DMA_OVERFLOW) != 0)
            {
                mStreamMonitor.overflow();
                receiveDevice.writeRegister(DMA_STATUS_REGISTER, DMA_OVERFLOW);
            }

            return true;
        }
        catch(IioException | RuntimeException e)
        {
            mLog.info("PlutoSDR overflow detection stopped - " + e.getMessage());
            mStreamMonitor.setOverflowDetection(false);
            return false;
        }
    }

    /**
     * Scales 12-bit samples to the range -1 to 1.
     * @param samples interleaved complex samples
     * @param count of values to scale
     * @return scaled interleaved complex samples
     */
    static float[] scale(short[] samples, int count)
    {
        //Whole complex samples only
        int length = count - (count % 2);
        float[] scaled = new float[length];

        for(int x = 0; x < length; x++)
        {
            scaled[x] = samples[x] * SAMPLE_SCALE;
        }

        return scaled;
    }

    /**
     * Splits samples of both receivers (I1 Q1 I2 Q2 per sample) into one scaled interleaved complex buffer per
     * receiver.
     * @param samples from the buffer
     * @param count of values
     * @return scaled samples of RX1 and RX2
     */
    static float[][] deinterleave(short[] samples, int count)
    {
        int sampleCount = count / 4;
        float[] rx1 = new float[sampleCount * 2];
        float[] rx2 = new float[sampleCount * 2];

        for(int x = 0; x < sampleCount; x++)
        {
            int in = x * 4;
            int out = x * 2;
            rx1[out] = samples[in] * SAMPLE_SCALE;
            rx1[out + 1] = samples[in + 1] * SAMPLE_SCALE;
            rx2[out] = samples[in + 2] * SAMPLE_SCALE;
            rx2[out + 1] = samples[in + 3] * SAMPLE_SCALE;
        }

        return new float[][]{rx1, rx2};
    }
}
