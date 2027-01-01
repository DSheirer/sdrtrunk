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

package io.github.dsheirer.source.tuner.airspy;

import io.github.dsheirer.airspy.Airspy;
import io.github.dsheirer.airspy.AirspyDevice;
import io.github.dsheirer.airspy.AirspyException;
import io.github.dsheirer.airspy.SampleBuffer;
import io.github.dsheirer.airspy.SampleType;
import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.RealNativeBufferAssembler;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import io.github.dsheirer.source.tuner.manager.UsbDeviceLookup;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Airspy tuner controller, implemented with the jAirspy library (libairspy).
 *
 * The tuner is discovered with LibUsb at a USB bus and port, like all other USB tuners, however libairspy owns the
 * USB device, its transfers, and the conversion of real samples to complex samples.
 */
public class AirspyTunerController extends TunerController
{
    private final static Logger mLog = LoggerFactory.getLogger(AirspyTunerController.class);
    public static final Gain LINEARITY_GAIN_DEFAULT = Gain.LINEARITY_14;
    public static final Gain SENSITIVITY_GAIN_DEFAULT = Gain.SENSITIVITY_10;
    public static final int GAIN_MIN = 1;
    public static final int GAIN_MAX = 22;
    public static final int LNA_GAIN_MIN = 0;
    public static final int LNA_GAIN_MAX = 14;
    public static final int LNA_GAIN_DEFAULT = 7;
    public static final int MIXER_GAIN_MIN = 0;
    public static final int MIXER_GAIN_MAX = 15;
    public static final int MIXER_GAIN_DEFAULT = 9;
    public static final int IF_GAIN_MIN = 0;
    public static final int IF_GAIN_MAX = 15;
    public static final int IF_GAIN_DEFAULT = 9;
    public static final long MINIMUM_TUNABLE_FREQUENCY_HZ = 24000000l;
    public static final long MAXIMUM_TUNABLE_FREQUENCY_HZ = 1800000000l;
    public static final long FREQUENCY_DEFAULT = 101100000;
    public static final double USABLE_BANDWIDTH_PERCENT = 0.90;
    public static final DecimalFormat MHZ_FORMATTER = new DecimalFormat("#.00 MHz");
    public static final AirspySampleRate DEFAULT_SAMPLE_RATE = new AirspySampleRate(0, 10000000, "10.00 MHz");
    //libairspy uses 262,144 byte (unpacked) transfers of 16-bit real samples, which it converts to 65,536 complex samples
    private static final int UNPACKED_BUFFER_SAMPLE_COUNT = 65536;
    //With packing, libairspy uses 147,456 byte transfers of packed 12-bit real samples: 49,152 complex samples
    private static final int PACKED_BUFFER_SAMPLE_COUNT = 49152;
    //Complex samples from libairspy are half the amplitude (-6 dB) of the analytic signal for a real input.  Restoring
    //this keeps spectrum levels and squelch thresholds consistent with the previous Java sample converter.
    private static final float SAMPLE_SCALE = 2.0f;
    //INT16_REAL samples are the 12-bit ADC samples, offset to signed and shifted left 4 bits: this scale gives the
    //same amplitude as the FLOAT32_IQ samples scaled by SAMPLE_SCALE
    private static final float REAL_SAMPLE_SCALE = 1.0f / 32768.0f;
    private final int mBus;
    private final boolean mRealSampleOutput;
    private final RealNativeBufferAssembler mRealAssembler = new RealNativeBufferAssembler(REAL_SAMPLE_SCALE);
    private final String mPortAddress;
    private AirspyDevice mDevice;
    private AirspyDeviceInformation mDeviceInfo;
    private List<AirspySampleRate> mSampleRates = new ArrayList<>();
    private int mSampleRate = 0;
    private volatile float mSamplesPerMillisecond = 0.0f;
    private boolean mStreaming = false;
    private Gain mGain = LINEARITY_GAIN_DEFAULT;
    private int mLNAGain;
    private int mMixerGain;
    private int mIFGain;
    private boolean mLNAAGC;
    private boolean mMixerAGC;
    private boolean mPacking = false;
    //Estimated from the packing setting until buffers arrive from the device, then the received buffer size
    private volatile int mBufferSampleCount = UNPACKED_BUFFER_SAMPLE_COUNT;

    /**
     * Constructs an instance
     * @param bus usb
     * @param portAddress usb
     * @param tunerErrorListener to receive error notifications from this controller
     */
    public AirspyTunerController(int bus, String portAddress, ITunerErrorListener tunerErrorListener)
    {
        this(bus, portAddress, tunerErrorListener, false);
    }

    /**
     * Constructs an instance
     * @param bus usb
     * @param portAddress usb
     * @param tunerErrorListener to receive error notifications from this controller
     * @param realSampleOutput to stream the Airspy's real samples (INT16_REAL) instead of libairspy's complex samples,
     * for the overlap-save channelizer, which does the real to complex conversion in its FFT
     */
    public AirspyTunerController(int bus, String portAddress, ITunerErrorListener tunerErrorListener,
                                 boolean realSampleOutput)
    {
        super(tunerErrorListener);
        mRealSampleOutput = realSampleOutput;
        mBus = bus;
        mPortAddress = portAddress;
        setMinimumFrequency(MINIMUM_TUNABLE_FREQUENCY_HZ);
        setMaximumFrequency(MAXIMUM_TUNABLE_FREQUENCY_HZ);
        setMiddleUnusableHalfBandwidth(0);
        setUsableBandwidthPercentage(USABLE_BANDWIDTH_PERCENT);
    }

    @Override
    public TunerType getTunerType()
    {
        return TunerType.AIRSPY_R820T;
    }

    @Override
    public boolean isRealSampleOutput()
    {
        return mRealSampleOutput;
    }

    @Override
    public int getBufferSampleCount()
    {
        return mBufferSampleCount;
    }

    @Override
    public void start() throws SourceException
    {
        long serialNumber = readSerialNumber();

        getLock().lock();

        try
        {
            mDevice = Airspy.open(serialNumber);

            //Sample packing is off by default in libairspy and the sample type must be set before reading sample
            //rates, since libairspy reports real sample rates as twice the complex sample rates.
            mDevice.setSampleType(SampleType.FLOAT32_IQ);
            //The tuner configuration enables packing
            mPacking = false;
            mBufferSampleCount = UNPACKED_BUFFER_SAMPLE_COUNT;
            mDeviceInfo = new AirspyDeviceInformation(mDevice.boardName(), mDevice.firmwareVersion(),
                    mDevice.partIdSerialNumber());
            mSampleRates.clear();

            for(long rate : mDevice.sampleRates())
            {
                mSampleRates.add(new AirspySampleRate(mSampleRates.size(), (int)rate, formatSampleRate((int)rate)));
            }

            if(mSampleRates.isEmpty())
            {
                mSampleRates.add(DEFAULT_SAMPLE_RATE);
            }

            setFrequency(FREQUENCY_DEFAULT);
            //setSampleRate() sets the rate while the sample type is FLOAT32_IQ, then switches to INT16_REAL for
            //real-sample output, so the device is left in the correct type with the rate resolved correctly.
            setSampleRate(mSampleRates.get(0));
        }
        catch(AirspyException | SourceException | LinkageError e)
        {
            closeDevice(mDevice);
            mDevice = null;
            throw new SourceException("Can't start Airspy tuner - " + e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public void stop()
    {
        AirspyDevice device;

        getLock().lock();

        try
        {
            device = mDevice;
            mDevice = null;
            mStreaming = false;
        }
        finally
        {
            getLock().unlock();
        }

        mNativeBufferBroadcaster.clear();
        closeDevice(device);
    }

    /**
     * Turns off the bias-T and closes the device, which also stops streaming.
     * @param device to close, or null
     */
    private static void closeDevice(AirspyDevice device)
    {
        if(device != null)
        {
            try
            {
                device.setBiasTee(false);
            }
            catch(AirspyException | RuntimeException e)
            {
                mLog.warn("Error turning off Airspy bias-T before closing the device - " + e.getMessage());
            }

            try
            {
                device.close();
            }
            catch(AirspyException | RuntimeException e)
            {
                mLog.error("Error closing Airspy device", e);
            }
        }
    }

    /**
     * Reads the serial number of the device at this controller's USB bus and port, since libairspy opens a specific
     * device by serial number.  The USB serial string is formatted as: AIRSPY SN:0123456789ABCDEF
     * @return serial number
     * @throws SourceException if the device isn't found or can't be accessed.
     */
    private long readSerialNumber() throws SourceException
    {
        String serial = UsbDeviceLookup.readSerialNumber(mBus, mPortAddress);

        try
        {
            return Long.parseUnsignedLong(serial.substring(serial.lastIndexOf(':') + 1).trim(), 16);
        }
        catch(NullPointerException | NumberFormatException e)
        {
            throw new SourceException("Can't read Airspy serial number from USB serial string [" + serial + "]", e);
        }
    }

    /**
     * Operation that requires the device.
     */
    private interface DeviceOperation
    {
        void execute(AirspyDevice device) throws AirspyException;
    }

    /**
     * Executes the operation under the controller lock so that the device can't be closed while it is in use.  The
     * operation is ignored when the device isn't open, which allows for calls that arrive during tuner shutdown.
     * @param operation to execute
     * @throws SourceException if the operation fails
     */
    private void execute(DeviceOperation operation) throws SourceException
    {
        getLock().lock();

        try
        {
            if(mDevice != null)
            {
                operation.execute(mDevice);
            }
        }
        catch(AirspyException e)
        {
            throw new SourceException(e.getMessage(), e);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Receives converted samples on the libairspy thread and dispatches them to the buffer listeners.  Exceptions
     * are contained here since an exception reaching the library would stop the sample stream.
     * @param buffer from the library, which is only valid until this method returns.
     * @return true to continue streaming
     */
    private boolean receive(SampleBuffer buffer)
    {
        try
        {
            if(mRealSampleOutput)
            {
                broadcast(mRealAssembler.next(buffer.copyShorts(), buffer.droppedSamples() > 0,
                    System.currentTimeMillis(), mSamplesPerMillisecond));
                return true;
            }

            float[] samples = buffer.copyFloats();
            //Interleaved I/Q floats: two per complex sample
            mBufferSampleCount = samples.length / 2;

            for(int x = 0; x < samples.length; x++)
            {
                samples[x] *= SAMPLE_SCALE;
            }

            broadcast(new FloatNativeBuffer(samples, System.currentTimeMillis(), mSamplesPerMillisecond));
        }
        catch(RuntimeException e)
        {
            mLog.error("Error dispatching Airspy sample buffer", e);
        }

        return true;
    }

    /**
     * Starts the sample stream if it's not already started.
     */
    private void startStreaming() throws SourceException
    {
        if(!mStreaming)
        {
            mRealAssembler.reset();
            execute(device -> device.startRx(this::receive));
            mStreaming = mDevice != null;
        }
    }

    /**
     * Stops the sample stream if it's started.
     */
    private void stopStreaming() throws SourceException
    {
        if(mStreaming)
        {
            mStreaming = false;
            execute(AirspyDevice::stopRx);
        }
    }

    /**
     * Adds the IQ buffer listener and automatically starts streaming, if not already started.
     */
    @Override
    public void addBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            if(mDevice != null)
            {
                super.addBufferListener(listener);
                startStreaming();
            }
        }
        catch(SourceException se)
        {
            mLog.error("Error starting streaming on Airspy tuner", se);
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Removes the IQ buffer listener and stops streaming if there are no more listeners.
     */
    @Override
    public void removeBufferListener(Listener<INativeBuffer> listener)
    {
        getLock().lock();

        try
        {
            super.removeBufferListener(listener);

            if(!hasBufferListeners())
            {
                stopStreaming();
            }
        }
        catch(SourceException se)
        {
            mLog.error("Error stopping streaming on Airspy tuner", se);
        }
        finally
        {
            getLock().unlock();
        }
    }

    @Override
    public void apply(TunerConfiguration tunerConfiguration) throws SourceException
    {
        //Invoke super for frequency, frequency correction and autoPPM
        super.apply(tunerConfiguration);

        if(tunerConfiguration instanceof AirspyTunerConfiguration config)
        {
            setPacking(config.isPacking());

            AirspySampleRate rate = getSampleRate(config.getSampleRate());
            setSampleRate(rate != null ? rate : mSampleRates.isEmpty() ? DEFAULT_SAMPLE_RATE : mSampleRates.get(0));

            try
            {
                setFrequency(config.getFrequency());
                setFrequencyCorrection(config.getFrequencyCorrection());

                setIFGain(config.getIFGain());
                setMixerGain(config.getMixerGain());
                setLNAGain(config.getLNAGain());
                setMixerAGC(config.isMixerAGC());
                setLNAAGC(config.isLNAAGC());
                setBiasT(config.isBiasT());

                //Set the gain mode last, so custom values are already set, and linearity and sensitivity modes will
                //automatically override the custom values.
                setGain(config.getGain());
            }
            catch(Exception e)
            {
                throw new SourceException("Couldn't apply gain settings from airspy config", e);
            }
        }
        else
        {
            throw new IllegalArgumentException("Invalid tuner config:" + tunerConfiguration.getClass());
        }
    }

    @Override
    public long getTunedFrequency() throws SourceException
    {
        return mFrequencyController.getTunedFrequency();
    }

    @Override
    public void setTunedFrequency(long frequency) throws SourceException
    {
        if(MINIMUM_TUNABLE_FREQUENCY_HZ <= frequency && frequency <= MAXIMUM_TUNABLE_FREQUENCY_HZ)
        {
            execute(device -> device.setFrequency(frequency));
        }
        else
        {
            throw new SourceException("Frequency [" + frequency + "] outside " + "of tunable range " + MINIMUM_TUNABLE_FREQUENCY_HZ + "-" + MAXIMUM_TUNABLE_FREQUENCY_HZ);
        }
    }

    @Override
    public double getCurrentSampleRate()
    {
        return mSampleRate;
    }

    /**
     * Sets the sample rate.  The sample stream is stopped for the change, because libairspy clears the halt on the
     * streaming USB endpoint when it changes the sample rate.
     *
     * @param rate to set
     * @throws SourceException if the rate can't be set
     */
    public void setSampleRate(AirspySampleRate rate) throws SourceException
    {
        getLock().lock();

        try
        {
            mSamplesPerMillisecond = (float)rate.getRate() / 1000.0f;

            if(rate.getRate() != mSampleRate)
            {
                boolean streaming = mStreaming;
                stopStreaming();

                try
                {
                    execute(device ->
                    {
                        //jAirspy resolves a requested rate against the table for the device's current sample type,
                        //and (unlike libairspy) reports real-sample rates at twice the complex rate.  Set the rate
                        //while the type is FLOAT32_IQ so the complex-rate table is used and the requested rate
                        //selects the right firmware rate, then switch to INT16_REAL for real-sample output.
                        //Setting the rate in real mode would resolve the complex rate to the wrong (half-rate)
                        //entry, so channels would land on the wrong frequencies and nothing would decode.
                        device.setSampleType(SampleType.FLOAT32_IQ);

                        try
                        {
                            device.setSampleRate(rate.getRate());
                        }
                        finally
                        {
                            //Leave a real-output tuner in INT16_REAL even if the rate change failed: receive()
                            //reads the device's sample type to choose how to interpret each buffer, so a rate
                            //change that threw after the switch to FLOAT32_IQ would otherwise have it read the
                            //INT16_REAL buffers as float IQ (or vice versa) until the next successful change.
                            if(mRealSampleOutput)
                            {
                                device.setSampleType(SampleType.INT16_REAL);
                            }
                        }
                    });
                    mSampleRate = rate.getRate();
                    mFrequencyController.setSampleRate(mSampleRate);

                    // Update the Usable Bandwidth Percentage, as the usable range varies with the sample rate.
                    // Values below are from https://github.com/DSheirer/sdrtrunk/issues/815#issuecomment-699859590
                    switch(mSampleRate)
                    {
                        default:
                        case 10000000:
                            super.setUsableBandwidthPercentage(0.90);
                            break;
                        case 6000000:
                            super.setUsableBandwidthPercentage(0.83);
                            break;
                        case 3000000:
                            super.setUsableBandwidthPercentage(0.66);
                            break;
                        case 2500000:
                            super.setUsableBandwidthPercentage(0.60);
                            break;
                    }
                }
                finally
                {
                    if(streaming)
                    {
                        startStreaming();
                    }
                }
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Returns a list of sample rates supported by the firmware version
     */
    public List<AirspySampleRate> getSampleRates()
    {
        return mSampleRates;
    }

    /**
     * Airspy sample rate object that matches the current sample rate setting.
     */
    public AirspySampleRate getAirspySampleRate()
    {
        return getSampleRate(mSampleRate);
    }

    /**
     * Airspy sample rate object that matches the specified rate in hertz, or
     * null if there are no available sample rates for the tuner that match the
     * argument value.
     */
    public AirspySampleRate getSampleRate(int rate)
    {
        for(AirspySampleRate sampleRate : mSampleRates)
        {
            if(sampleRate.getRate() == rate)
            {
                return sampleRate;
            }
        }

        //We should never get to here ...
        return null;
    }

    /**
     * Enables/disables the mixer automatic gain setting
     *
     * @param enabled true to enable
     * @throws SourceException on error
     */
    public void setMixerAGC(boolean enabled) throws SourceException
    {
        execute(device -> device.setMixerAgc(enabled));
        mMixerAGC = enabled;
    }

    /**
     * Enables/disables the low noise amplifier automatic gain setting
     *
     * @param enabled true to enable
     * @throws SourceException on error
     */
    public void setLNAAGC(boolean enabled) throws SourceException
    {
        execute(device -> device.setLnaAgc(enabled));
        mLNAAGC = enabled;
    }

    /**
     * Enables/disables the Bias-T (RF bias tee) power output for active antennas
     *
     * @param enabled true to enable Bias-T, false to disable
     * @throws SourceException on error
     */
    public void setBiasT(boolean enabled) throws SourceException
    {
        execute(device -> device.setBiasTee(enabled));
    }

    /**
     * Enables/disables sample packing, where the device packs its 12-bit samples for USB transfer, using a quarter
     * less USB bandwidth.  The sample stream is stopped for the change, because libairspy can't change packing
     * while streaming.
     *
     * @param enabled true to enable packing
     * @throws SourceException on error
     */
    public void setPacking(boolean enabled) throws SourceException
    {
        getLock().lock();

        try
        {
            if(enabled != mPacking)
            {
                boolean streaming = mStreaming;
                stopStreaming();

                try
                {
                    execute(device -> device.setPacking(enabled));
                    mPacking = enabled;
                    mBufferSampleCount = enabled ? PACKED_BUFFER_SAMPLE_COUNT : UNPACKED_BUFFER_SAMPLE_COUNT;
                }
                finally
                {
                    if(streaming)
                    {
                        startStreaming();
                    }
                }
            }
        }
        finally
        {
            getLock().unlock();
        }
    }

    /**
     * Indicates if sample packing is enabled
     */
    public boolean isPacking()
    {
        return mPacking;
    }

    public void setGain(Gain gain) throws SourceException
    {
        if(gain != Gain.CUSTOM)
        {
            setMixerAGC(false);
            setLNAAGC(false);
            setLNAGain(gain.getLNA());
            setMixerGain(gain.getMixer());
            setIFGain(gain.getIF());
        }

        mGain = gain;
    }

    /**
     * Gain ladder of the linearity gains, or of the sensitivity gains when the tuner is in sensitivity mode.  Steps
     * map to the master gain values 1-22.
     */
    @Override
    public GainLadder getGainLadder()
    {
        return new GainLadder()
        {
            private Gain mSavedGain;
            private int mSavedLNAGain;
            private int mSavedMixerGain;
            private int mSavedIFGain;
            private boolean mSavedLNAAGC;
            private boolean mSavedMixerAGC;
            private List<Gain> mGains = new ArrayList<>(Gain.getLinearityGains());

            @Override
            public int getStepCount()
            {
                return mGains.size();
            }

            @Override
            public int getStep()
            {
                int step = mGains.indexOf(mGain);
                return step >= 0 ? step : mGains.indexOf(LINEARITY_GAIN_DEFAULT);
            }

            @Override
            public void setStep(int step) throws SourceException
            {
                setGain(mGains.get(step));
            }

            @Override
            public String getStepLabel(int step)
            {
                Gain gain = mGains.get(step);
                return (gain.getGainMode() == GainMode.SENSITIVITY ? "Sensitivity " : "Linearity ") + gain.getValue();
            }

            @Override
            public void prepare() throws SourceException
            {
                mSavedGain = mGain;
                mSavedLNAGain = mLNAGain;
                mSavedMixerGain = mMixerGain;
                mSavedIFGain = mIFGain;
                mSavedLNAAGC = mLNAAGC;
                mSavedMixerAGC = mMixerAGC;

                if(mGain.getGainMode() == GainMode.SENSITIVITY)
                {
                    mGains = new ArrayList<>(Gain.getSensitivityGains());
                }
                else
                {
                    //Custom gain switches to linearity mode, which suits strong signal environments
                    mGains = new ArrayList<>(Gain.getLinearityGains());

                    if(mGain == Gain.CUSTOM)
                    {
                        setGain(LINEARITY_GAIN_DEFAULT);
                    }
                }
            }

            @Override
            public void restore() throws SourceException
            {
                if(mSavedGain == Gain.CUSTOM)
                {
                    setIFGain(mSavedIFGain);
                    setMixerGain(mSavedMixerGain);
                    setLNAGain(mSavedLNAGain);
                    setMixerAGC(mSavedMixerAGC);
                    setLNAAGC(mSavedLNAAGC);
                    mGain = Gain.CUSTOM;
                }
                else
                {
                    setGain(mSavedGain);
                }
            }
        };
    }

    /**
     * Current gain: a linearity or sensitivity gain, or CUSTOM when the individual gains are set separately.
     */
    public Gain getGain()
    {
        return mGain;
    }

    /**
     * Sets LNA gain
     *
     * @param gain - value within range of LNA_GAIN_MIN to LNA_GAIN_MAX
     * @throws SourceException          on error
     * @throws IllegalArgumentException if gain value is invalid
     */
    public void setLNAGain(int gain) throws SourceException, IllegalArgumentException
    {
        if(LNA_GAIN_MIN <= gain && gain <= LNA_GAIN_MAX)
        {
            execute(device -> device.setLnaGain(gain));
            mLNAGain = gain;
        }
        else
        {
            throw new IllegalArgumentException("LNA gain value [" + gain + "] is outside value range: " +
                    LNA_GAIN_MIN + "-" + LNA_GAIN_MAX);
        }
    }

    /**
     * Sets Mixer gain
     *
     * @param gain - value within range of MIXER_GAIN_MIN to MIXER_GAIN_MAX
     * @throws SourceException          on error
     * @throws IllegalArgumentException if gain value is invalid
     */
    public void setMixerGain(int gain) throws SourceException, IllegalArgumentException
    {
        if(MIXER_GAIN_MIN <= gain && gain <= MIXER_GAIN_MAX)
        {
            execute(device -> device.setMixerGain(gain));
            mMixerGain = gain;
        }
        else
        {
            throw new IllegalArgumentException("Mixer gain value [" + gain +
                    "] is outside value range: " + MIXER_GAIN_MIN + "-" + MIXER_GAIN_MAX);
        }
    }

    /**
     * Sets IF (VGA) gain
     *
     * @param gain - value within range of IF_GAIN_MIN to IF_GAIN_MAX
     * @throws SourceException          on error
     * @throws IllegalArgumentException if gain value is invalid
     */
    public void setIFGain(int gain) throws SourceException, IllegalArgumentException
    {
        if(IF_GAIN_MIN <= gain && gain <= IF_GAIN_MAX)
        {
            execute(device -> device.setVgaGain(gain));
            mIFGain = gain;
        }
        else
        {
            throw new IllegalArgumentException("VGA gain value [" + gain +
                    "] is outside value range: " + IF_GAIN_MIN + "-" + IF_GAIN_MAX);
        }
    }

    /**
     * Formats the rate in hertz for display as megahertz
     */
    private static String formatSampleRate(int rate)
    {
        return MHZ_FORMATTER.format((double) rate / 1E6d);
    }

    /**
     * Device information, available once the tuner has been started.
     */
    public AirspyDeviceInformation getDeviceInfo()
    {
        return mDeviceInfo;
    }

    public enum GainMode
    {
        LINEARITY,
        SENSITIVITY,
        CUSTOM;
    }

    public enum Gain
    {
        LINEARITY_1(1, 4, 0, 0),
        LINEARITY_2(2, 5, 0, 0),
        LINEARITY_3(3, 6, 1, 0),
        LINEARITY_4(4, 7, 1, 0),
        LINEARITY_5(5, 8, 1, 0),
        LINEARITY_6(6, 9, 1, 0),
        LINEARITY_7(7, 10, 2, 0),
        LINEARITY_8(8, 10, 2, 1),
        LINEARITY_9(9, 10, 0, 3),
        LINEARITY_10(10, 10, 0, 5),
        LINEARITY_11(11, 10, 1, 6),
        LINEARITY_12(12, 10, 0, 8),
        LINEARITY_13(13, 10, 0, 9),
        LINEARITY_14(14, 10, 5, 8),
        LINEARITY_15(15, 10, 6, 9),
        LINEARITY_16(16, 11, 6, 9),
        LINEARITY_17(17, 11, 7, 10),
        LINEARITY_18(18, 11, 8, 12),
        LINEARITY_19(19, 11, 9, 13),
        LINEARITY_20(20, 11, 11, 14),
        LINEARITY_21(21, 12, 12, 14),
        LINEARITY_22(22, 13, 12, 14),
        SENSITIVITY_1(1, 4, 0, 0),
        SENSITIVITY_2(2, 4, 0, 1),
        SENSITIVITY_3(3, 4, 0, 2),
        SENSITIVITY_4(4, 4, 0, 3),
        SENSITIVITY_5(5, 4, 1, 5),
        SENSITIVITY_6(6, 4, 2, 6),
        SENSITIVITY_7(7, 4, 2, 7),
        SENSITIVITY_8(8, 4, 3, 8),
        SENSITIVITY_9(9, 4, 4, 9),
        SENSITIVITY_10(10, 5, 4, 9),
        SENSITIVITY_11(11, 5, 4, 12),
        SENSITIVITY_12(12, 5, 7, 12),
        SENSITIVITY_13(13, 5, 8, 13),
        SENSITIVITY_14(14, 5, 9, 14),
        SENSITIVITY_15(15, 6, 9, 14),
        SENSITIVITY_16(16, 7, 10, 14),
        SENSITIVITY_17(17, 8, 10, 14),
        SENSITIVITY_18(18, 9, 11, 14),
        SENSITIVITY_19(19, 10, 12, 14),
        SENSITIVITY_20(20, 11, 12, 14),
        SENSITIVITY_21(21, 12, 12, 14),
        SENSITIVITY_22(22, 13, 12, 14),
        CUSTOM(1, 0, 0, 0);

        private int mValue;
        private int mIF;
        private int mMixer;
        private int mLNA;

        private Gain(int value, int ifGain, int mixer, int lna)
        {
            mValue = value;
            mIF = ifGain;
            mMixer = mixer;
            mLNA = lna;
        }

        public int getValue()
        {
            return mValue;
        }

        public int getIF()
        {
            return mIF;
        }

        public int getMixer()
        {
            return mMixer;
        }

        public int getLNA()
        {
            return mLNA;
        }

        public static Gain getGain(GainMode mode, int value)
        {
            assert (GAIN_MIN <= value && value <= GAIN_MAX);

            switch(mode)
            {
                case LINEARITY:
                    for(Gain gain : getLinearityGains())
                    {
                        if(gain.getValue() == value)
                        {
                            return gain;
                        }
                    }
                    return LINEARITY_GAIN_DEFAULT;
                case SENSITIVITY:
                    for(Gain gain : getSensitivityGains())
                    {
                        if(gain.getValue() == value)
                        {
                            return gain;
                        }
                    }
                    return SENSITIVITY_GAIN_DEFAULT;
                case CUSTOM:
                default:
                    return Gain.CUSTOM;
            }
        }

        public GainMode getGainMode()
        {
            if(getLinearityGains().contains(this))
            {
                return GainMode.LINEARITY;
            }
            else if(getSensitivityGains().contains(this))
            {
                return GainMode.SENSITIVITY;
            }

            return GainMode.CUSTOM;
        }

        public static EnumSet<Gain> getLinearityGains()
        {
            return EnumSet.range(LINEARITY_1, LINEARITY_22);
        }

        public static EnumSet<Gain> getSensitivityGains()
        {
            return EnumSet.range(SENSITIVITY_1, SENSITIVITY_22);
        }
    }
}
