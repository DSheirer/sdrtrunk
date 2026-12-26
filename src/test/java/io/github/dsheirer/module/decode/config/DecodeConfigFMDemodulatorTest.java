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
package io.github.dsheirer.module.decode.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.xml.JacksonXmlModule;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.ltrnet.DecodeConfigLTRNet;
import io.github.dsheirer.module.decode.ltrstandard.DecodeConfigLTRStandard;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.module.decode.passport.DecodeConfigPassport;
import io.github.dsheirer.module.demodulate.fm.FMDemodulatorModule;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the channel bandwidth option of the decoders that use the FM demodulator module.
 */
public class DecodeConfigFMDemodulatorTest
{
    private static final List<Supplier<DecodeConfigFMDemodulator>> CONFIGS = List.of(DecodeConfigLTRStandard::new,
        DecodeConfigLTRNet::new, DecodeConfigMPT1327::new, DecodeConfigPassport::new);

    private static XmlMapper mapper()
    {
        JacksonXmlModule module = new JacksonXmlModule();
        module.setDefaultUseWrapper(false);
        XmlMapper mapper = new XmlMapper(module);
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        return mapper;
    }

    private static void assertSpecification(ChannelSpecification expected, ChannelSpecification actual, String name)
    {
        assertEquals(expected.getMinimumSampleRate(), actual.getMinimumSampleRate(), name);
        assertEquals(expected.getBandwidth(), actual.getBandwidth(), name);
        assertEquals(expected.getPassFrequency(), actual.getPassFrequency(), name);
        assertEquals(expected.getStopFrequency(), actual.getStopFrequency(), name);
    }

    /**
     * The specification publishes the FM demodulator's own channel filter for the bandwidth.
     */
    private static void assertChannelFilter(double bandwidth, ChannelSpecification actual, String name)
    {
        ChannelSpecification.ChannelFilter expected = FMDemodulatorModule.getChannelFilter(bandwidth);
        ChannelSpecification.ChannelFilter filter = actual.getChannelFilter();
        assertNotNull(filter, name);
        assertEquals(expected.sampleRate(), filter.sampleRate(), name);
        assertEquals(expected.passFrequency(), filter.passFrequency(), name);
        assertEquals(expected.stopFrequency(), filter.stopFrequency(), name);
        assertArrayEquals(expected.getTaps(expected.sampleRate()), filter.getTaps(filter.sampleRate()), name);
    }

    @Test
    void defaultIsTheExisting12_5kHzChannel()
    {
        for(Supplier<DecodeConfigFMDemodulator> supplier: CONFIGS)
        {
            DecodeConfigFMDemodulator config = supplier.get();
            String name = config.getClass().getSimpleName();
            assertEquals(Bandwidth.BW_12_5, config.getBandwidth(), name);
            assertEquals(12500.0, config.getChannelBandwidth(), name);
            assertSpecification(new ChannelSpecification(25000.0, 12500, 6000.0, 7000.0),
                config.getChannelSpecification(), name);
            assertChannelFilter(12500.0, config.getChannelSpecification(), name);
        }
    }

    @Test
    void wideIsTheNBFM25kHzChannel()
    {
        for(Supplier<DecodeConfigFMDemodulator> supplier: CONFIGS)
        {
            DecodeConfigFMDemodulator config = supplier.get();
            String name = config.getClass().getSimpleName();
            config.setBandwidth(Bandwidth.BW_25_0);
            assertEquals(25000.0, config.getChannelBandwidth(), name);
            assertSpecification(new ChannelSpecification(50000.0, 25000, 12500.0, 13500.0),
                config.getChannelSpecification(), name);
            assertChannelFilter(25000.0, config.getChannelSpecification(), name);
        }
    }

    @Test
    void unsupportedBandwidthSetsTheDefault()
    {
        DecodeConfigLTRStandard config = new DecodeConfigLTRStandard();
        config.setBandwidth(Bandwidth.BW_25_0);
        config.setBandwidth(Bandwidth.BW_7_5);
        assertEquals(Bandwidth.BW_12_5, config.getBandwidth());
        config.setBandwidth(Bandwidth.BW_25_0);
        config.setBandwidth(null);
        assertEquals(Bandwidth.BW_12_5, config.getBandwidth());
    }

    @Test
    void copyKeepsTheBandwidth()
    {
        for(Supplier<DecodeConfigFMDemodulator> supplier: CONFIGS)
        {
            DecodeConfigFMDemodulator config = supplier.get();
            config.setBandwidth(Bandwidth.BW_25_0);
            DecodeConfigFMDemodulator copy = (DecodeConfigFMDemodulator)DecoderFactory.copy(config);
            assertEquals(config.getClass(), copy.getClass());
            assertEquals(Bandwidth.BW_25_0, copy.getBandwidth(), config.getClass().getSimpleName());
        }
    }

    @Test
    void bandwidthIsSavedAndAPlaylistWithoutItLoadsAs12_5kHz() throws Exception
    {
        XmlMapper mapper = mapper();

        for(Supplier<DecodeConfigFMDemodulator> supplier: CONFIGS)
        {
            DecodeConfigFMDemodulator config = supplier.get();
            String name = config.getClass().getSimpleName();
            config.setBandwidth(Bandwidth.BW_25_0);
            Channel channel = new Channel("test");
            channel.setDecodeConfiguration(config);
            String xml = mapper.writeValueAsString(channel);
            assertTrue(xml.contains("bandwidth=\"BW_25_0\""), name + ": " + xml);

            Channel loaded = mapper.readValue(xml, Channel.class);
            assertEquals(config.getClass(), loaded.getDecodeConfiguration().getClass(), name);
            assertEquals(Bandwidth.BW_25_0, ((DecodeConfigFMDemodulator)loaded.getDecodeConfiguration()).getBandwidth(), name);

            Channel legacy = mapper.readValue(xml.replace(" bandwidth=\"BW_25_0\"", ""), Channel.class);
            assertEquals(Bandwidth.BW_12_5, ((DecodeConfigFMDemodulator)legacy.getDecodeConfiguration()).getBandwidth(), name);
        }
    }

    /**
     * Channel power (dB) that the FM demodulator module measures after its channel filter, for a tone at the offset.
     */
    private static double filteredTonePower(double channelBandwidth, double sampleRate, double offset)
    {
        FMDemodulatorModule module = new FMDemodulatorModule(channelBandwidth);
        double[] power = {Double.NaN};
        module.setSourceEventListener(event -> {
            if(event.getEvent() == SourceEvent.Event.NOTIFICATION_CHANNEL_POWER)
            {
                power[0] = event.getValue().doubleValue();
            }
        });
        module.getSourceEventListener().receive(SourceEvent.sampleRateChange(sampleRate));

        int length = 4096;
        long sample = 0;

        for(int buffer = 0; buffer < 100; buffer++)
        {
            float[] i = new float[length];
            float[] q = new float[length];

            for(int x = 0; x < length; x++)
            {
                double phase = 2.0 * Math.PI * offset * sample++ / sampleRate;
                i[x] = (float)Math.cos(phase);
                q[x] = (float)Math.sin(phase);
            }

            module.receive(new ComplexSamples(i, q, 0));
        }

        return power[0];
    }

    @Test
    void wideChannelPassesWhatTheNarrowChannelStops()
    {
        //9 kHz is inside the 25 kHz channel's 10 kHz pass edge and beyond the 12.5 kHz channel's 6.25 kHz stop edge
        double wide = filteredTonePower(25000.0, 50000.0, 9000.0);
        double narrow = filteredTonePower(12500.0, 50000.0, 9000.0);
        assertTrue(Math.abs(wide) < 1.0, "25 kHz channel at 9 kHz: " + wide + " dB");
        assertTrue(narrow < -40.0, "12.5 kHz channel at 9 kHz: " + narrow + " dB");

        //Both pass a tone at 4 kHz
        assertTrue(Math.abs(filteredTonePower(25000.0, 50000.0, 4000.0)) < 1.0);
        assertTrue(Math.abs(filteredTonePower(12500.0, 50000.0, 4000.0)) < 1.0);
    }
}
