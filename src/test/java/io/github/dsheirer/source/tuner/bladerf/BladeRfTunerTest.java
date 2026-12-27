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
package io.github.dsheirer.source.tuner.bladerf;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.bladerf.GainMode;
import io.github.dsheirer.bladerf.RxFir;
import io.github.dsheirer.bladerf.SampleFormat;
import io.github.dsheirer.bladerf.Version;
import io.github.dsheirer.buffer.SignedByteNativeBuffer;
import io.github.dsheirer.dsp.filter.channelizer.ComplexPolyphaseChannelizerM2;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests for the parts of the bladeRF tuner that don't require a device.
 */
class BladeRfTunerTest
{
    private static final float SCALE = 2048.0f;

    @Test
    void lookupFindsEachUsbProduct()
    {
        assertEquals(TunerClass.BLADERF, TunerClass.lookup((short)0x2CF0, (short)0x5250));
        assertEquals(TunerClass.BLADERF, TunerClass.lookup((short)0x2CF0, (short)0x5246));
        assertEquals(TunerClass.BLADERF, TunerClass.lookup((short)0x1D50, (short)0x6066));
    }

    @Test
    void scalesSamples()
    {
        short[] samples = {2047, -2048, 1024, -1024};

        assertArrayEquals(new float[]{2047 / SCALE, -1.0f, 0.5f, -0.5f}, BladeRfTunerController.scale(samples));
    }

    @Test
    void sampleRatesAreLimitedByTheDevice()
    {
        List<BladeRfSampleRate> rates = BladeRfSampleRate.getRates(4_000_000);

        assertEquals(List.of(BladeRfSampleRate.RATE_1_25, BladeRfSampleRate.RATE_2_5), rates);
        assertEquals(BladeRfSampleRate.RATE_2_5, BladeRfSampleRate.getClosest(rates, BladeRfSampleRate.DEFAULT.getRate()));
        assertEquals(BladeRfSampleRate.RATE_1_25, BladeRfSampleRate.getClosest(rates, 1));
    }

    @Test
    void sampleRatesFollowTheDeviceMaximum()
    {
        //bladeRF 2.0 on USB 3.0 with FPGA version 0.15.0 or later
        assertEquals(List.of(BladeRfSampleRate.values()), BladeRfSampleRate.getRates(122_880_000));
        //bladeRF 2.0 on USB 3.0 with an older FPGA version
        assertEquals(BladeRfSampleRate.RATE_61_44, BladeRfSampleRate.getRates(61_440_000).getLast());
        //bladeRF 1.0 on USB 3.0
        assertEquals(BladeRfSampleRate.RATE_40_0, BladeRfSampleRate.getRates(40_000_000).getLast());
        //USB 2.0
        assertEquals(BladeRfSampleRate.RATE_7_5, BladeRfSampleRate.getRates(8_000_000).getLast());
    }

    @Test
    void savedRateAboveTheDeviceMaximumIsReduced()
    {
        List<BladeRfSampleRate> rates = BladeRfSampleRate.getRates(40_000_000);

        assertEquals(BladeRfSampleRate.RATE_40_0, BladeRfSampleRate.getClosest(rates,
                BladeRfSampleRate.RATE_122_88.getRate()));
    }

    @Test
    void defaultFrequencyIsMovedIntoTheDeviceRange()
    {
        //bladeRF 2.0
        assertEquals(TunerConfiguration.DEFAULT_FREQUENCY, BladeRfTunerController.getDefaultFrequency(
                BladeRfTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ,
                BladeRfTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ));
        //bladeRF 1.0 can't tune below 237.5 MHz
        assertEquals(237_500_000L, BladeRfTunerController.getDefaultFrequency(237_500_000L, 3_800_000_000L));
        //A device that can't tune as high as the default frequency
        assertEquals(50_000_000L, BladeRfTunerController.getDefaultFrequency(1_000_000L, 50_000_000L));
    }

    @Test
    void onlyRatesAbove61MhzAreOversampled()
    {
        assertFalse(BladeRfSampleRate.RATE_61_44.isOversampled());
        assertTrue(BladeRfSampleRate.RATE_70_0.isOversampled());
        assertTrue(BladeRfSampleRate.RATE_122_88.isOversampled());
    }

    @Test
    void oversampledUsableBandwidthIsLimitedByTheAnalogFilter()
    {
        assertEquals(0.90, BladeRfTunerController.getOversampleUsableBandwidthPercentage(BladeRfSampleRate.RATE_70_0));
        assertEquals(66_000_000, BladeRfTunerController.getOversampleUsableBandwidthPercentage(
                BladeRfSampleRate.RATE_122_88) * BladeRfSampleRate.RATE_122_88.getRate(), 1.0);
    }

    @Test
    void oversampleRequiresFpga15()
    {
        assertFalse(BladeRfTunerController.isOversampleSupported(new Version(0, 14, 0, "0.14.0")));
        assertTrue(BladeRfTunerController.isOversampleSupported(new Version(0, 15, 0, "0.15.0")));
        assertTrue(BladeRfTunerController.isOversampleSupported(new Version(0, 16, 3, "0.16.3")));
        assertTrue(BladeRfTunerController.isOversampleSupported(new Version(1, 0, 0, "1.0.0")));
    }

    @Test
    void formatGpioIsSetForTheStreamFormat()
    {
        long other = 0x57;
        long stale = other | BladeRfTunerController.GPIO_8BIT_MODE | BladeRfTunerController.GPIO_TIMESTAMP |
                BladeRfTunerController.GPIO_PACKET | BladeRfTunerController.GPIO_HIGHLY_PACKED_MODE;

        assertEquals(other, BladeRfTunerController.getFormatGpio(stale, SampleFormat.SC16_Q11, true));
        assertEquals(other | BladeRfTunerController.GPIO_8BIT_MODE,
                BladeRfTunerController.getFormatGpio(stale, SampleFormat.SC8_Q7, true));
        assertEquals(other | BladeRfTunerController.GPIO_8BIT_MODE,
                BladeRfTunerController.getFormatGpio(other, SampleFormat.SC8_Q7, true));
        assertEquals(other | BladeRfTunerController.GPIO_HIGHLY_PACKED_MODE,
                BladeRfTunerController.getFormatGpio(stale, SampleFormat.SC16_Q11_PACKED, true));
        assertEquals(other | BladeRfTunerController.GPIO_TIMESTAMP,
                BladeRfTunerController.getFormatGpio(other, SampleFormat.SC16_Q11_META, true));
    }

    @Test
    void formatGpioOnlyChangesTheTimestampAndPacketBitsOfTheBladeRf1()
    {
        long other = 0x57 | BladeRfTunerController.GPIO_8BIT_MODE | BladeRfTunerController.GPIO_HIGHLY_PACKED_MODE;
        long stale = other | BladeRfTunerController.GPIO_TIMESTAMP | BladeRfTunerController.GPIO_TIMESTAMP_DIV2 |
                BladeRfTunerController.GPIO_PACKET;

        assertEquals(other, BladeRfTunerController.getFormatGpio(stale, SampleFormat.SC16_Q11, false));
        assertEquals(other | BladeRfTunerController.GPIO_TIMESTAMP | BladeRfTunerController.GPIO_TIMESTAMP_DIV2,
                BladeRfTunerController.getFormatGpio(other, SampleFormat.SC16_Q11_META, false));
    }

    @Test
    void streamBufferFitsTheEightBitNativeBuffer()
    {
        int sampleCount = 65536;

        assertEquals(sampleCount, new SignedByteNativeBuffer(new byte[sampleCount * 2], 0, 0, 0, 1).sampleCount());
    }

    @Test
    void sampleRatesDivideIntoPolyphaseChannels()
    {
        for(BladeRfSampleRate rate : BladeRfSampleRate.values())
        {
            if(rate != BladeRfSampleRate.RATE_61_44 && rate != BladeRfSampleRate.RATE_122_88)
            {
                assertEquals(0, rate.getRate() % 50_000, rate.toString());
            }

            int channelCount = ComplexPolyphaseChannelizerM2.getChannelCount(rate.getRate());
            assertEquals(0, channelCount % 2, rate.toString());
            assertTrue((double)rate.getRate() / channelCount >= 25_000.0, rate.toString());
        }
    }

    @Test
    void maximumUsbRateDoesNotOverflow()
    {
        assertEquals(1_966_080_000L, BladeRfSampleRate.RATE_61_44.getRate() * 32L);
        assertTrue(BladeRfSampleRate.RATE_61_44.getRate() * 32L <= Integer.MAX_VALUE);
        assertEquals(1_966_080_000L, BladeRfSampleRate.RATE_122_88.getRate() * 16L);
    }

    @Test
    void configurationSurvivesSerialization() throws Exception
    {
        BladeRfTunerConfiguration configuration = new BladeRfTunerConfiguration("test");
        configuration.setSampleRate(BladeRfSampleRate.RATE_5_0.getRate());
        configuration.setGainMode(GainMode.SLOW_ATTACK_AGC);
        configuration.setGain(12);
        configuration.setBiasT(true);
        configuration.setSampleFormat(BladeRfSampleFormat.SC8);

        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String json = mapper.writeValueAsString(configuration);
        TunerConfiguration restored = mapper.readValue(json, TunerConfiguration.class);

        BladeRfTunerConfiguration bladeRf = assertInstanceOf(BladeRfTunerConfiguration.class, restored);
        assertEquals(TunerType.BLADERF, bladeRf.getTunerType());
        assertEquals(BladeRfSampleRate.RATE_5_0.getRate(), bladeRf.getSampleRate());
        assertEquals(GainMode.SLOW_ATTACK_AGC, bladeRf.getGainMode());
        assertEquals(12, bladeRf.getGain());
        assertEquals(true, bladeRf.isBiasT());
        assertEquals(BladeRfSampleFormat.SC8, bladeRf.getSampleFormat());
        assertEquals("test", bladeRf.getUniqueID());
    }

    @Test
    void savedConfigurationWithoutSampleFormatIsAutomatic() throws Exception
    {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        ObjectNode json = mapper.valueToTree(new BladeRfTunerConfiguration("test"));
        json.remove("sampleFormat");

        BladeRfTunerConfiguration restored = assertInstanceOf(BladeRfTunerConfiguration.class,
                mapper.treeToValue(json, TunerConfiguration.class));
        assertEquals(BladeRfSampleFormat.AUTO, restored.getSampleFormat());
    }

    @Test
    void sampleFormatsAreLimitedByTheDeviceAndTheSampleRate()
    {
        for(boolean oversampled : new boolean[]{false, true})
        {
            assertTrue(BladeRfSampleFormat.AUTO.isAllowed(false, oversampled));
            assertTrue(BladeRfSampleFormat.AUTO.isAllowed(true, oversampled));
            assertFalse(BladeRfSampleFormat.SC8.isAllowed(false, oversampled));
            assertTrue(BladeRfSampleFormat.SC8.isAllowed(true, oversampled));
        }

        assertTrue(BladeRfSampleFormat.SC16.isAllowed(false, false));
        assertTrue(BladeRfSampleFormat.SC16.isAllowed(true, false));
        assertFalse(BladeRfSampleFormat.SC16.isAllowed(true, true));
        assertNull(BladeRfSampleFormat.SC16.getRestriction(true, false));
        assertTrue(BladeRfSampleFormat.SC16.getRestriction(true, true).contains("61.44 MHz"));
        assertTrue(BladeRfSampleFormat.SC8.getRestriction(false, false).contains("FPGA version 0.15.0"));
    }

    @Test
    void sampleFormatResolvesToTheStreamFormat()
    {
        assertEquals(BladeRfSampleFormat.SC16, BladeRfSampleFormat.AUTO.resolve(false));
        assertEquals(BladeRfSampleFormat.SC8, BladeRfSampleFormat.AUTO.resolve(true));
        assertEquals(BladeRfSampleFormat.SC16, BladeRfSampleFormat.SC16.resolve(false));
        assertEquals(BladeRfSampleFormat.SC8, BladeRfSampleFormat.SC8.resolve(false));
        assertEquals(BladeRfSampleFormat.SC8, BladeRfSampleFormat.SC8.resolve(true));
        assertEquals(SampleFormat.SC16_Q11, BladeRfSampleFormat.SC16.getSampleFormat());
        assertEquals(SampleFormat.SC8_Q7, BladeRfSampleFormat.SC8.getSampleFormat());
        assertNull(BladeRfSampleFormat.AUTO.getSampleFormat());
    }

    /**
     * RX FIR by sample rate, from the live measurements: DEC4 below 2.5 MHz (libbladeRF's own choice), DEC2 from 5 to
     * 50 MHz, and DEC1 at 2.5 MHz and from 55 MHz, where DEC2 raised the noise.
     */
    @Test
    void rxFirFollowsTheSampleRate()
    {
        assertEquals(RxFir.DEC4, BladeRfTunerController.getRxFir(BladeRfSampleRate.RATE_1_25));
        assertEquals(RxFir.DEC1, BladeRfTunerController.getRxFir(BladeRfSampleRate.RATE_2_5));

        for(BladeRfSampleRate rate: BladeRfSampleRate.values())
        {
            if(!rate.isOversampled() && rate.getRate() >= 5_000_000 && rate.getRate() <= 50_000_000)
            {
                assertEquals(RxFir.DEC2, BladeRfTunerController.getRxFir(rate), rate.toString());
            }
        }

        assertEquals(RxFir.DEC1, BladeRfTunerController.getRxFir(BladeRfSampleRate.RATE_55_0));
        assertEquals(RxFir.DEC1, BladeRfTunerController.getRxFir(BladeRfSampleRate.RATE_60_0));
        assertEquals(RxFir.DEC1, BladeRfTunerController.getRxFir(BladeRfSampleRate.RATE_61_44));
    }
}
