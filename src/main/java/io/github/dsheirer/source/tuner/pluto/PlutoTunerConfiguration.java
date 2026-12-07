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

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;

/**
 * PlutoSDR tuner configuration.  It holds the settings of the device and of both receivers, including receiver 2 when
 * both ports are in use (its own tuner then has a {@link PlutoPort2TunerConfiguration} for the common tuner settings).
 */
public class PlutoTunerConfiguration extends TunerConfiguration
{
    private int mSampleRate = PlutoSampleRate.DEFAULT.getRate();
    private PlutoPortMode mPortMode = PlutoPortMode.DEFAULT;
    private PlutoGainMode mGainMode = PlutoGainMode.DEFAULT;
    private int mGain = PlutoTunerController.GAIN_DEFAULT;
    private PlutoGainMode mRx2GainMode = PlutoGainMode.DEFAULT;
    private int mRx2Gain = PlutoTunerController.GAIN_DEFAULT;
    private long mRfBandwidth;
    private boolean mQuadratureTracking = true;
    private boolean mRfDcTracking = true;
    private boolean mBasebandDcTracking = true;
    private String mRfPort;
    private Double mReferencePpm; //null = never set: the Pluto keeps its own (fw_setenv) xo_correction
    private int mBufferSampleCount = PlutoTunerController.BUFFER_SIZE_DEFAULT;
    private int mKernelBufferCount = PlutoTunerController.KERNEL_BUFFER_COUNT_DEFAULT;

    /**
     * Default constructor for Jackson
     */
    public PlutoTunerConfiguration()
    {
        super(PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ, PlutoTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ);
        setFrequency(PlutoTunerController.FREQUENCY_DEFAULT);
    }

    /**
     * Constructs an instance
     * @param uniqueID for the tuner
     */
    public PlutoTunerConfiguration(String uniqueID)
    {
        super(uniqueID);
        setFrequency(PlutoTunerController.FREQUENCY_DEFAULT);
    }

    @Override
    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public TunerType getTunerType()
    {
        return TunerType.PLUTOSDR;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "sample_rate")
    public int getSampleRate()
    {
        return mSampleRate;
    }

    public void setSampleRate(int sampleRate)
    {
        mSampleRate = sampleRate;
    }

    /**
     * Receive ports: port 1, port 2, or both (two tuners).
     */
    @JacksonXmlProperty(isAttribute = true, localName = "port_mode")
    public PlutoPortMode getPortMode()
    {
        return mPortMode;
    }

    public void setPortMode(PlutoPortMode portMode)
    {
        mPortMode = portMode;
    }

    /**
     * Gain control mode of receiver 1.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "gain_mode")
    public PlutoGainMode getGainMode()
    {
        return mGainMode;
    }

    public void setGainMode(PlutoGainMode gainMode)
    {
        mGainMode = gainMode;
    }

    /**
     * Manual gain of receiver 1 in dB, 0 to 73 (the AD9363 allows 73 dB below 1.3 GHz, 71 dB to 4 GHz).
     */
    @JacksonXmlProperty(isAttribute = true, localName = "gain")
    public int getGain()
    {
        return mGain;
    }

    public void setGain(int gain)
    {
        mGain = gain;
    }

    /**
     * Gain control mode of receiver 2.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "rx2_gain_mode")
    public PlutoGainMode getRx2GainMode()
    {
        return mRx2GainMode;
    }

    public void setRx2GainMode(PlutoGainMode gainMode)
    {
        mRx2GainMode = gainMode;
    }

    /**
     * Manual gain of receiver 2 in dB, 0 to 73 (the AD9363 allows 73 dB below 1.3 GHz, 71 dB to 4 GHz).
     */
    @JacksonXmlProperty(isAttribute = true, localName = "rx2_gain")
    public int getRx2Gain()
    {
        return mRx2Gain;
    }

    public void setRx2Gain(int gain)
    {
        mRx2Gain = gain;
    }

    /**
     * Gain control mode of a receiver: 0 for RX1, 1 for RX2.
     */
    @JsonIgnore
    public PlutoGainMode getGainMode(int receiver)
    {
        return receiver == 0 ? mGainMode : mRx2GainMode;
    }

    public void setGainMode(int receiver, PlutoGainMode gainMode)
    {
        if(receiver == 0)
        {
            mGainMode = gainMode;
        }
        else
        {
            mRx2GainMode = gainMode;
        }
    }

    /**
     * Manual gain of a receiver: 0 for RX1, 1 for RX2.
     */
    @JsonIgnore
    public int getGain(int receiver)
    {
        return receiver == 0 ? mGain : mRx2Gain;
    }

    public void setGain(int receiver, int gain)
    {
        if(receiver == 0)
        {
            mGain = gain;
        }
        else
        {
            mRx2Gain = gain;
        }
    }

    /**
     * Analog low-pass filter bandwidth in Hertz, or 0 to follow the sample rate.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "rf_bandwidth")
    public long getRfBandwidth()
    {
        return mRfBandwidth;
    }

    public void setRfBandwidth(long rfBandwidth)
    {
        mRfBandwidth = rfBandwidth;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "quadrature_tracking")
    public boolean isQuadratureTracking()
    {
        return mQuadratureTracking;
    }

    public void setQuadratureTracking(boolean enabled)
    {
        mQuadratureTracking = enabled;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "rf_dc_tracking")
    public boolean isRfDcTracking()
    {
        return mRfDcTracking;
    }

    public void setRfDcTracking(boolean enabled)
    {
        mRfDcTracking = enabled;
    }

    @JacksonXmlProperty(isAttribute = true, localName = "bb_dc_tracking")
    public boolean isBasebandDcTracking()
    {
        return mBasebandDcTracking;
    }

    public void setBasebandDcTracking(boolean enabled)
    {
        mBasebandDcTracking = enabled;
    }

    /**
     * AD9363 RF input port, such as A_BALANCED, or null for the device's setting.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "rf_port")
    public String getRfPort()
    {
        return mRfPort;
    }

    public void setRfPort(String rfPort)
    {
        mRfPort = rfPort;
    }

    /**
     * Reference clock (crystal) correction in PPM, or null when it has never been set in sdrtrunk.  Null leaves the
     * Pluto's own xo_correction (such as one saved in its firmware environment with fw_setenv) as it is, which a
     * value of 0 would reset to the nominal 40 MHz.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "reference_ppm")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public Double getReferencePpm()
    {
        return mReferencePpm;
    }

    /**
     * Sets the reference clock (crystal) correction in PPM.
     * @param ppm correction, or null to leave the Pluto's own correction as it is
     */
    public void setReferencePpm(Double ppm)
    {
        mReferencePpm = ppm;
    }

    /**
     * Complex samples per receiver in each USB buffer.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "buffer_samples")
    public int getBufferSampleCount()
    {
        return mBufferSampleCount;
    }

    public void setBufferSampleCount(int count)
    {
        mBufferSampleCount = count;
    }

    /**
     * USB buffers queued in the Pluto.
     */
    @JacksonXmlProperty(isAttribute = true, localName = "kernel_buffers")
    public int getKernelBufferCount()
    {
        return mKernelBufferCount;
    }

    public void setKernelBufferCount(int count)
    {
        mKernelBufferCount = count;
    }
}
