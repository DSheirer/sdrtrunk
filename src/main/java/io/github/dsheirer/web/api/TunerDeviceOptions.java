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

package io.github.dsheirer.web.api;

import io.github.dsheirer.bladerf.Range;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.airspy.AirspySampleRate;
import io.github.dsheirer.source.tuner.airspy.AirspyTunerConfiguration;
import io.github.dsheirer.source.tuner.airspy.AirspyTunerController;
import io.github.dsheirer.source.tuner.airspy.hf.AirspyHfSampleRate;
import io.github.dsheirer.source.tuner.airspy.hf.AirspyHfTunerController;
import io.github.dsheirer.source.tuner.bladerf.BladeRfSampleFormat;
import io.github.dsheirer.source.tuner.bladerf.BladeRfSampleRate;
import io.github.dsheirer.source.tuner.bladerf.BladeRfTunerController;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.hydrasdr.HydraSdrSampleRate;
import io.github.dsheirer.source.tuner.hydrasdr.HydraSdrTunerConfiguration;
import io.github.dsheirer.source.tuner.hydrasdr.HydraSdrTunerController;
import io.github.dsheirer.source.tuner.limesdr.LimeSdrSampleRate;
import io.github.dsheirer.source.tuner.limesdr.LimeSdrTunerConfiguration;
import io.github.dsheirer.source.tuner.limesdr.LimeSdrTunerController;
import io.github.dsheirer.source.tuner.rtl.RTL2832TunerController;
import io.github.dsheirer.source.tuner.rtl.e4k.E4KTunerConfiguration;
import io.github.dsheirer.source.tuner.sdrplay.RspSampleRate;
import io.github.dsheirer.source.tuner.sdrplay.RspTunerConfiguration;
import io.github.dsheirer.source.tuner.sdrplay.RspTunerController;
import io.github.dsheirer.source.tuner.sdrplay.rspDuo.IControlRspDuo;
import io.github.dsheirer.web.api.TunerOptions.Choice;
import io.github.dsheirer.web.api.TunerOptions.FieldOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Tuner options that the configuration class alone doesn't give: value ranges per tuner type, and what only the
 * connected device knows, such as the sample rates it supports.  These mirror what the desktop tuner editors put in
 * their controls, so a web client offers the same choices.
 */
final class TunerDeviceOptions
{
    /**
     * RSP IF gain reduction range, as the desktop RSP editor offers it
     */
    private static final int RSP_GAIN_REDUCTION_MIN = 20;
    private static final int RSP_GAIN_REDUCTION_MAX = 59;

    /**
     * RSP LNA setting range when the device isn't connected: the most that any RSP model takes
     */
    private static final int RSP_LNA_MAX = 9;

    private TunerDeviceOptions()
    {
    }

    /**
     * Adds the ranges and choices that depend only on the configuration type.
     */
    static void addStatic(TunerConfiguration configuration, Map<String,FieldOption> fields)
    {
        if(configuration instanceof AirspyTunerConfiguration)
        {
            range(fields, "lnagain", AirspyTunerController.LNA_GAIN_MIN, AirspyTunerController.LNA_GAIN_MAX);
            range(fields, "mixerGain", AirspyTunerController.MIXER_GAIN_MIN, AirspyTunerController.MIXER_GAIN_MAX);
            range(fields, "ifgain", AirspyTunerController.IF_GAIN_MIN, AirspyTunerController.IF_GAIN_MAX);
        }
        else if(configuration instanceof HydraSdrTunerConfiguration)
        {
            range(fields, "lnagain", HydraSdrTunerController.LNA_GAIN_MIN, HydraSdrTunerController.LNA_GAIN_MAX);
            range(fields, "mixerGain", HydraSdrTunerController.MIXER_GAIN_MIN,
                HydraSdrTunerController.MIXER_GAIN_MAX);
            range(fields, "ifgain", HydraSdrTunerController.IF_GAIN_MIN, HydraSdrTunerController.IF_GAIN_MAX);
        }
        else if(configuration instanceof LimeSdrTunerConfiguration)
        {
            range(fields, "gain", LimeSdrTunerController.GAIN_MINIMUM, LimeSdrTunerController.GAIN_MAXIMUM);
        }
        else if(configuration instanceof E4KTunerConfiguration)
        {
            range(fields, "ifgainDb", RTL2832TunerController.E4K_IF_GAIN_MINIMUM,
                RTL2832TunerController.E4K_IF_GAIN_MAXIMUM);
        }
        else if(configuration instanceof RspTunerConfiguration)
        {
            //The sample rate enumeration also has the dual tuner rates, which a single tuner can't use
            choices(fields, "sampleRate", rspRates(RspSampleRate.SINGLE_TUNER_SAMPLE_RATES));
            range(fields, "lna", 0, RSP_LNA_MAX);
            range(fields, "basebandGainReduction", RSP_GAIN_REDUCTION_MIN, RSP_GAIN_REDUCTION_MAX);
        }
    }

    /**
     * Adds what the connected device supports.
     * @return true when the device was consulted
     */
    static boolean addDevice(TunerController controller, Map<String,FieldOption> fields)
    {
        switch(controller)
        {
            case AirspyTunerController airspy ->
            {
                List<Choice> rates = new ArrayList<>();

                for(AirspySampleRate rate: airspy.getSampleRates())
                {
                    rates.add(Choice.of(rate.getRate(), rate.getLabel()));
                }

                choices(fields, "sampleRate", rates);
            }
            case HydraSdrTunerController hydra ->
            {
                List<Choice> rates = new ArrayList<>();

                for(HydraSdrSampleRate rate: hydra.getSampleRates())
                {
                    rates.add(Choice.of(rate.getRate(), rate.getLabel()));
                }

                choices(fields, "sampleRate", rates);
            }
            case AirspyHfTunerController airspyHf ->
            {
                List<Choice> rates = new ArrayList<>();

                for(AirspyHfSampleRate rate: airspyHf.getAvailableSampleRates())
                {
                    rates.add(Choice.of(rate.getSampleRate(), rate.toString()));
                }

                choices(fields, "sampleRate", rates);
            }
            case LimeSdrTunerController lime ->
            {
                List<Choice> rates = new ArrayList<>();

                for(LimeSdrSampleRate rate: lime.getSampleRates())
                {
                    rates.add(Choice.of(rate.getRate(), rate.toString()));
                }

                choices(fields, "sampleRate", rates);
                choices(fields, "antenna", lime.getAntennas().stream().map(name -> Choice.of(name, name)).toList());
            }
            case BladeRfTunerController bladeRf ->
            {
                List<Choice> rates = new ArrayList<>();

                for(BladeRfSampleRate rate: bladeRf.getSampleRates())
                {
                    rates.add(Choice.of(rate.getRate(), rate.toString()));
                }

                choices(fields, "sampleRate", rates);
                List<Choice> formats = new ArrayList<>();

                //At any rate: a format that the rate doesn't allow is applied as AUTO
                for(BladeRfSampleFormat format: BladeRfSampleFormat.values())
                {
                    if(format.isAllowed(bladeRf.isEightBitSupported(), false))
                    {
                        formats.add(Choice.of(format, format.toString()));
                    }
                }

                choices(fields, "sampleFormat", formats);
                Range gain = bladeRf.getGainRange();

                if(gain != null)
                {
                    range(fields, "gain", (int)gain.min(), (int)gain.max());
                }
            }
            case RTL2832TunerController rtl ->
            {
                if(rtl.hasGainControl())
                {
                    List<Choice> gains = new ArrayList<>();

                    for(int gain: rtl.getTunerGains())
                    {
                        gains.add(Choice.of(gain, String.format(Locale.ROOT, "%.1f dB", gain / 10.0)));
                    }

                    choices(fields, "gain", gains);
                }
            }
            case RspTunerController<?> rsp ->
            {
                if(rsp.getControlRsp() != null)
                {
                    range(fields, "lna", 0, rsp.getControlRsp().getMaximumLNASetting());

                    if(rsp.getControlRsp() instanceof IControlRspDuo duo)
                    {
                        choices(fields, "sampleRate", rspRates(duo.getSupportedSampleRates()));
                    }
                }
            }
            default ->
            {
                //Nothing more than the configuration type gives
            }
        }

        return true;
    }

    private static List<Choice> rspRates(Collection<RspSampleRate> rates)
    {
        return rates.stream().map(rate -> Choice.of(rate, rate.toString())).toList();
    }

    private static void range(Map<String,FieldOption> fields, String name, int minimum, int maximum)
    {
        FieldOption field = fields.get(name);

        if(field != null)
        {
            fields.put(name, field.withRange(minimum, maximum));
        }
    }

    private static void choices(Map<String,FieldOption> fields, String name, List<Choice> choices)
    {
        FieldOption field = fields.get(name);

        if(field != null && choices != null && !choices.isEmpty())
        {
            fields.put(name, field.withChoices(choices));
        }
    }
}
