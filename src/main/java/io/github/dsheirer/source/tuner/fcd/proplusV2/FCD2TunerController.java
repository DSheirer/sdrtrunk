/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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
package io.github.dsheirer.source.tuner.fcd.proplusV2;

import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.ITunerErrorListener;
import io.github.dsheirer.source.tuner.MixerTunerType;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.fcd.FCDCommand;
import io.github.dsheirer.source.tuner.fcd.FCDTunerController;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.TargetDataLine;

/**
 * Funcube Dongle Pro Plus tuner controller.  Combines USB HID control with Audio Mixer for data streaming.
 */
public class FCD2TunerController extends FCDTunerController
{
    private final static Logger mLog = LoggerFactory.getLogger(FCD2TunerController.class);

    public static final int MINIMUM_TUNABLE_FREQUENCY_HZ = 150000;
    public static final int MAXIMUM_TUNABLE_FREQUENCY_HZ = 2050000000;
    public static final int SAMPLE_RATE = 192000;
    public static final int IF_GAIN_MINIMUM = 0;
    public static final int IF_GAIN_MAXIMUM = 59;
    private boolean mBiasTEnabled = false;
    private boolean mLNAGain = true;
    private boolean mMixerGain = true;
    private int mIFGain = IF_GAIN_MINIMUM;

    /**
     * Constructs an instance
     * @param mixerTDL for the sample stream
     * @param bus usb
     * @param portAddress usb
     * @param tunerErrorListener to receive errors from this tuner
     */
    public FCD2TunerController(TargetDataLine mixerTDL, int bus, String portAddress, ITunerErrorListener tunerErrorListener)
    {
        super(MixerTunerType.FUNCUBE_DONGLE_PRO_PLUS, mixerTDL, bus, portAddress, MINIMUM_TUNABLE_FREQUENCY_HZ,
                MAXIMUM_TUNABLE_FREQUENCY_HZ, tunerErrorListener);
    }

    protected void deviceStart() throws SourceException
    {
        mFrequencyController.setSampleRate(SAMPLE_RATE);

        try
        {
            setFCDMode(Mode.APPLICATION);
        }
        catch(Exception e)
        {
            throw new SourceException("error setting Mode to APPLICATION", e);
        }

        //The device keeps its IF gain until it's unplugged, and a configuration without an IF gain leaves it as is
        try
        {
            ByteBuffer buffer = send(FCDCommand.APP_GET_IF_GAIN1);
            mIFGain = Math.clamp(buffer.get(2) & 0xFF, IF_GAIN_MINIMUM, IF_GAIN_MAXIMUM);
        }
        catch(Exception e)
        {
            mLog.warn("Couldn't read the FCD Pro Plus IF gain - " + e.getMessage());
        }
    }

    public double getCurrentSampleRate()
    {
        return SAMPLE_RATE;
    }

    @Override
    public TunerClass getTunerClass()
    {
        return TunerClass.FUNCUBE_DONGLE_PRO_PLUS;
    }

    @Override
    public TunerType getTunerType()
    {
        return TunerType.FUNCUBE_DONGLE_PRO_PLUS;
    }

    public void setLNAGain(boolean enabled) throws SourceException
    {
        send(FCDCommand.APP_SET_LNA_GAIN, enabled ? 1 : 0);
        mLNAGain = enabled;
    }

    public boolean isLNAGain()
    {
        return mLNAGain;
    }

    public void setMixerGain(boolean enabled) throws SourceException
    {
        send(FCDCommand.APP_SET_MIXER_GAIN, enabled ? 1 : 0);
        mMixerGain = enabled;
    }

    public boolean isMixerGain()
    {
        return mMixerGain;
    }

    /**
     * Sets the IF gain.
     * @param gain in dB, 0 to 59
     * @throws SourceException if the gain is out of range or can't be set
     */
    public void setIFGain(int gain) throws SourceException
    {
        if(gain < IF_GAIN_MINIMUM || gain > IF_GAIN_MAXIMUM)
        {
            throw new SourceException("FCD Pro Plus IF gain [" + gain + "] is outside 0-59 dB");
        }

        try
        {
            send(FCDCommand.APP_SET_IF_GAIN1, gain);
            mIFGain = gain;
        }
        catch(Exception e)
        {
            throw new SourceException("Couldn't set FCD Pro Plus IF gain to " + gain + " dB", e);
        }
    }

    /**
     * Current IF gain in dB, as read from the device at start or last set.
     */
    public int getIFGain()
    {
        return mIFGain;
    }

    /**
     * Gain ladder: LNA and mixer off, LNA on, LNA and mixer on, then IF gain from 0 to 59 dB in 1 dB steps.  The front
     * end gains come first because they set the noise figure.  Measured on a FUNcube Dongle Pro Plus at 162.55 MHz:
     * (S+N)/N was 30 dB with both off, 42.7 dB with only the LNA, and 43.0 dB with both at IF gain 10.  IF gain above
     * what brings the signal up to the ADC only clips: with both on, IF gain 30 clipped and dropped to 11.5 dB.
     */
    @Override
    public GainLadder getGainLadder()
    {
        return new GainLadder()
        {
            private static final int FRONT_END_STEPS = 2;
            private boolean mSavedLNAGain;
            private boolean mSavedMixerGain;
            private int mSavedIFGain;

            @Override
            public int getStepCount()
            {
                return FRONT_END_STEPS + IF_GAIN_MAXIMUM - IF_GAIN_MINIMUM + 1;
            }

            @Override
            public int getStep()
            {
                if(!mLNAGain)
                {
                    return 0;
                }
                else if(!mMixerGain)
                {
                    return 1;
                }

                return FRONT_END_STEPS + mIFGain - IF_GAIN_MINIMUM;
            }

            @Override
            public void setStep(int step) throws SourceException
            {
                //IF gain first, so the front end gain is never raised with a high IF gain still applied
                setIFGain(step <= FRONT_END_STEPS ? IF_GAIN_MINIMUM : IF_GAIN_MINIMUM + step - FRONT_END_STEPS);
                setLNAGain(step >= 1);
                setMixerGain(step >= 2);
            }

            @Override
            public String getStepLabel(int step)
            {
                return switch(step)
                {
                    case 0 -> "LNA off, mixer off, IF 0 dB";
                    case 1 -> "LNA on, mixer off, IF 0 dB";
                    default -> "LNA on, mixer on, IF " + (IF_GAIN_MINIMUM + step - FRONT_END_STEPS) + " dB";
                };
            }

            @Override
            public void prepare()
            {
                mSavedLNAGain = mLNAGain;
                mSavedMixerGain = mMixerGain;
                mSavedIFGain = mIFGain;
            }

            @Override
            public void restore() throws SourceException
            {
                setIFGain(mSavedIFGain);
                setLNAGain(mSavedLNAGain);
                setMixerGain(mSavedMixerGain);
            }
        };
    }

    /**
     * Enables/disables the Bias-T (RF bias tee) power output for active antennas
     *
     * @param enabled true to enable Bias-T, false to disable
     * @throws SourceException on error
     */
    public void setBiasT(boolean enabled) throws SourceException
    {
        try
        {
            send(FCDCommand.APP_SET_BIAS_TEE, enabled ? 1 : 0);
            mBiasTEnabled = enabled;
        }
        catch(Exception e)
        {
            throw new SourceException("Couldn't set FCD Pro Plus bias-T", e);
        }
    }

    /**
     * Turns off the bias-T, when enabled, before closing the device.
     */
    @Override
    public void stop()
    {
        if(mBiasTEnabled)
        {
            try
            {
                setBiasT(false);
            }
            catch(Exception e)
            {
                mLog.warn("Error turning off FCD Pro Plus bias-T before closing the device - " + e.getMessage());
            }

            mBiasTEnabled = false;
        }

        super.stop();
    }

    @Override
    public void apply(TunerConfiguration config) throws SourceException
    {
        //Invoke super for frequency, frequency correction and autoPPM
        super.apply(config);

        if(config instanceof FCD2TunerConfiguration fcd2)
        {
            setLNAGain(fcd2.getGainLNA());
            setMixerGain(fcd2.getGainMixer());

            if(fcd2.hasGainIF())
            {
                setIFGain(Math.clamp(fcd2.getGainIF(), IF_GAIN_MINIMUM, IF_GAIN_MAXIMUM));
            }
            setBiasT(fcd2.isBiasT());
        }
    }

    public int getDCCorrection()
    {
        int dcCorrection = -999;

        try
        {
            ByteBuffer buffer = send(FCDCommand.APP_GET_DC_CORRECTION);
            buffer.order(ByteOrder.LITTLE_ENDIAN);
            return buffer.getInt(2);
        }
        catch(Exception e)
        {
            mLog.error("error getting dc correction value", e);
        }

        return dcCorrection;
    }

    public void setDCCorrection(int value)
    {
        send(FCDCommand.APP_SET_DC_CORRECTION, value);
    }

    public int getIQCorrection()
    {
        int iqCorrection = -999;

        try
        {
            ByteBuffer buffer = send(FCDCommand.APP_GET_IQ_CORRECTION);
            buffer.order(ByteOrder.LITTLE_ENDIAN);
            return buffer.getInt(2);
        }
        catch(Exception e)
        {
            mLog.error("error reading IQ correction value", e);
        }

        return iqCorrection;
    }

    public void setIQCorrection(int value)
    {
        send(FCDCommand.APP_SET_IQ_CORRECTION, value);
    }
}