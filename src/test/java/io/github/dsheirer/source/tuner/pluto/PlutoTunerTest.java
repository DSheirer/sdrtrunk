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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.dsp.filter.channelizer.ComplexPolyphaseChannelizerM2;
import io.github.dsheirer.settings.source.ChannelizerType;
import io.github.dsheirer.source.SourceException;
import io.github.dsheirer.source.tuner.TunerClass;
import io.github.dsheirer.source.tuner.TunerEvent;
import io.github.dsheirer.source.tuner.TunerFactory;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;
import io.github.dsheirer.source.tuner.gain.GainLadder;
import io.github.dsheirer.source.tuner.manager.DiscoveredUSBTuner;
import io.github.dsheirer.source.tuner.pluto.libiio.IioContextInfo;
import io.github.dsheirer.source.tuner.pluto.libiio.IioException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests for the parts of the PlutoSDR tuner that don't require a device.
 */
class PlutoTunerTest
{
    private static final String SERIAL_A = "104473dc599300131300150078f2e8f1e3";
    private static final String SERIAL_B = "1044730a1997001b0700290018c9a3e48b";
    private static final IioContextInfo PLUTO_A = new IioContextInfo("usb:1.7.5",
            "0456:b673 (Analog Devices Inc. PlutoSDR (ADALM-PLUTO)), serial=" + SERIAL_A);
    private static final IioContextInfo PLUTO_B = new IioContextInfo("usb:1.9.5",
            "0456:b673 (Analog Devices Inc. PlutoSDR (ADALM-PLUTO)), serial=" + SERIAL_B);
    private static final IioContextInfo M2K = new IioContextInfo("usb:1.4.5",
            "0456:b672 (Analog Devices Inc. M2k (ADALM-2000)), serial=10447384b904001612002500df1edb6193");
    private static final IioContextInfo NETWORK = new IioContextInfo("ip:192.168.2.1", "192.168.2.1 (Analog Devices PlutoSDR)");

    @Test
    void lookupFindsThePluto()
    {
        assertEquals(TunerClass.PLUTOSDR, TunerClass.lookup((short)0x0456, (short)0xB673));
        assertEquals(TunerClass.UNKNOWN, TunerClass.lookup((short)0x0456, (short)0xB674)); //DFU mode
        assertTrue(TunerClass.PLUTOSDR.isSupportedUsbTuner());
        assertTrue(TunerType.PLUTOSDR.isSupportedUsbTuner());
    }

    @Test
    void scalesTwelveBitSamples()
    {
        short[] samples = {2047, -2048, 1024, 0, 99};

        assertArrayEquals(new float[]{2047f / 2048, -1.0f, 0.5f, 0.0f}, PlutoTunerController.scale(samples, 4));
        //A partial complex sample is dropped
        assertEquals(4, PlutoTunerController.scale(samples, 5).length);
    }

    @Test
    void sampleRatesDivideIntoPolyphaseChannels()
    {
        for(PlutoSampleRate rate : PlutoSampleRate.values())
        {
            int channelCount = ComplexPolyphaseChannelizerM2.getChannelCount(rate.getRate());
            assertEquals(0, channelCount % 2, rate.toString());
            assertTrue((double)rate.getRate() / channelCount >= 25_000.0, rate.toString());
        }
    }

    @Test
    void sampleRatesAreLimitedByTheDevice()
    {
        assertEquals(List.of(PlutoSampleRate.values()), PlutoSampleRate.getRates(2_083_334, 61_440_000));
        assertEquals(PlutoSampleRate.RATE_5_0, PlutoSampleRate.getRates(2_083_334, 5_000_000).getLast());
        assertTrue(PlutoSampleRate.getRates(20_000_000, 61_440_000).isEmpty());
    }

    @Test
    void savedRateIsReducedToASupportedRate()
    {
        List<PlutoSampleRate> rates = PlutoSampleRate.getRates(2_083_334, 61_440_000);

        assertEquals(PlutoSampleRate.RATE_10_0, PlutoSampleRate.getClosest(rates, 61_440_000));
        assertEquals(PlutoSampleRate.RATE_4_0, PlutoSampleRate.getClosest(rates, 4_500_000));
        assertEquals(PlutoSampleRate.RATE_2_5, PlutoSampleRate.getClosest(rates, 1));
    }

    @Test
    void maximumUsbRateDoesNotOverflow()
    {
        assertTrue(PlutoSampleRate.RATE_10_0.getRate() * 32L <= Integer.MAX_VALUE);
    }

    @Test
    void rangesAreParsed()
    {
        IioRange fallback = new IioRange(1, 1, 2);

        assertEquals(new IioRange(70_000_000L, 1, 6_000_000_000L), IioRange.parse("[70000000 1 6000000000]", fallback));
        assertEquals(new IioRange(-3, 1, 71), IioRange.parse(" [-3 1 71]\n", fallback));
        assertEquals(new IioRange(-1, 0, 73), IioRange.parse("[-1.000000 0.250000 73.000000]", fallback));
        assertEquals(fallback, IioRange.parse(null, fallback));
        assertEquals(fallback, IioRange.parse("2083333 1 61440000", fallback));
        assertEquals(fallback, IioRange.parse("[1 2]", fallback));
        assertEquals(fallback, IioRange.parse("[a b c]", fallback));
        assertEquals(fallback, IioRange.parse("[9 1 3]", fallback));
    }

    @Test
    void gainModesAreParsed()
    {
        assertEquals(List.of(PlutoGainMode.values()),
                PlutoGainMode.parseAvailable("manual fast_attack slow_attack hybrid\n"));
        assertEquals(List.of(PlutoGainMode.MANUAL, PlutoGainMode.SLOW_ATTACK),
                PlutoGainMode.parseAvailable("slow_attack manual"));
        assertEquals(List.of(PlutoGainMode.values()), PlutoGainMode.parseAvailable(null));
        assertEquals(PlutoGainMode.FAST_ATTACK, PlutoGainMode.fromValue("fast_attack"));
        assertNull(PlutoGainMode.fromValue("unknown"));
    }

    @Test
    void defaultGainModeIsSlowAttackAgc()
    {
        assertEquals(PlutoGainMode.SLOW_ATTACK, PlutoTunerController.getDefaultGainMode(List.of(PlutoGainMode.values())));
        assertEquals(PlutoGainMode.MANUAL, PlutoTunerController.getDefaultGainMode(List.of(PlutoGainMode.MANUAL)));
    }

    @Test
    void defaultFrequencyIsWithinTheTuningRange()
    {
        assertEquals(PlutoTunerController.FREQUENCY_DEFAULT,
                PlutoTunerController.getDefaultFrequency(70_000_000L, 6_000_000_000L));
        assertEquals(PlutoTunerController.FREQUENCY_DEFAULT,
                PlutoTunerController.getDefaultFrequency(PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ,
                        PlutoTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ));
        assertEquals(500_000_000L, PlutoTunerController.getDefaultFrequency(500_000_000L, 600_000_000L));
    }

    @Test
    void serialNumberIsReadFromTheContextDescription()
    {
        assertEquals(SERIAL_A, PLUTO_A.serial());
        assertNull(NETWORK.serial());
        assertTrue(PLUTO_A.isUsb());
        assertFalse(NETWORK.isUsb());
    }

    @Test
    void onlyUsbPlutoContextsAreUsed()
    {
        assertTrue(PlutoTunerController.isPluto(PLUTO_A));
        assertFalse(PlutoTunerController.isPluto(M2K));
        assertFalse(PlutoTunerController.isPluto(NETWORK));
    }

    @Test
    void contextIsFoundBySerialNumber() throws SourceException
    {
        assertEquals(PLUTO_B, PlutoTunerController.findContext(SERIAL_B, List.of(M2K, PLUTO_A, PLUTO_B)));
        assertEquals(PLUTO_B, PlutoTunerController.findContext(SERIAL_B.toUpperCase(), List.of(PLUTO_A, PLUTO_B)));
    }

    @Test
    void contextWithoutSerialIsFoundWhenItIsTheOnlyPluto() throws SourceException
    {
        assertEquals(PLUTO_A, PlutoTunerController.findContext(null, List.of(M2K, PLUTO_A, NETWORK)));
        assertThrows(SourceException.class, () -> PlutoTunerController.findContext(null, List.of(PLUTO_A, PLUTO_B)));
    }

    @Test
    void plutoThatLibiioCantSeeIsAnError()
    {
        assertThrows(SourceException.class, () -> PlutoTunerController.findContext(SERIAL_A, List.of(M2K)));
        assertThrows(SourceException.class, () -> PlutoTunerController.findContext(SERIAL_A, List.of(PLUTO_B)));
        assertThrows(SourceException.class, () -> PlutoTunerController.findContext(null, List.of()));
    }

    @Test
    void configurationSurvivesSerialization() throws Exception
    {
        PlutoTunerConfiguration configuration = new PlutoTunerConfiguration("test");
        configuration.setSampleRate(PlutoSampleRate.RATE_4_0.getRate());
        configuration.setGainMode(PlutoGainMode.MANUAL);
        configuration.setGain(42);
        configuration.setFrequency(851_012_500L);
        configuration.setPortMode(PlutoPortMode.BOTH);
        configuration.setRx2GainMode(PlutoGainMode.FAST_ATTACK);
        configuration.setRx2Gain(33);
        configuration.setRfBandwidth(3_000_000);
        configuration.setQuadratureTracking(false);
        configuration.setRfPort("A_BALANCED");
        configuration.setReferencePpm(-12.5);
        configuration.setBufferSampleCount(262_144);
        configuration.setKernelBufferCount(8);

        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String json = mapper.writeValueAsString(configuration);
        TunerConfiguration restored = mapper.readValue(json, TunerConfiguration.class);

        PlutoTunerConfiguration pluto = assertInstanceOf(PlutoTunerConfiguration.class, restored);
        assertEquals(TunerType.PLUTOSDR, pluto.getTunerType());
        assertEquals(PlutoSampleRate.RATE_4_0.getRate(), pluto.getSampleRate());
        assertEquals(PlutoGainMode.MANUAL, pluto.getGainMode());
        assertEquals(42, pluto.getGain());
        assertEquals(851_012_500L, pluto.getFrequency());
        assertEquals("test", pluto.getUniqueID());
        assertEquals(PlutoPortMode.BOTH, pluto.getPortMode());
        assertEquals(PlutoGainMode.FAST_ATTACK, pluto.getGainMode(1));
        assertEquals(33, pluto.getGain(1));
        assertEquals(PlutoGainMode.MANUAL, pluto.getGainMode(0));
        assertEquals(3_000_000, pluto.getRfBandwidth());
        assertFalse(pluto.isQuadratureTracking());
        assertTrue(pluto.isRfDcTracking());
        assertEquals("A_BALANCED", pluto.getRfPort());
        assertEquals(-12.5, pluto.getReferencePpm());
        assertEquals(262_144, pluto.getBufferSampleCount());
        assertEquals(8, pluto.getKernelBufferCount());
    }

    @Test
    void port2ConfigurationSurvivesSerialization() throws Exception
    {
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String json = mapper.writeValueAsString(new PlutoPort2TunerConfiguration("port2"));
        TunerConfiguration restored = mapper.readValue(json, TunerConfiguration.class);

        PlutoPort2TunerConfiguration port2 = assertInstanceOf(PlutoPort2TunerConfiguration.class, restored);
        assertEquals(TunerType.PLUTOSDR_RX2, port2.getTunerType());
        assertEquals("port2", port2.getUniqueID());
    }

    @Test
    void portModesSelectTheStreamChannels()
    {
        assertArrayEquals(new int[]{0, 1}, PlutoTunerController.getStreamChannelIndexes(PlutoPortMode.RX1));
        assertArrayEquals(new int[]{2, 3}, PlutoTunerController.getStreamChannelIndexes(PlutoPortMode.RX2));
        assertArrayEquals(new int[]{0, 1, 2, 3}, PlutoTunerController.getStreamChannelIndexes(PlutoPortMode.BOTH));
        assertEquals(0, PlutoPortMode.RX1.getPrimaryReceiver());
        assertEquals(1, PlutoPortMode.RX2.getPrimaryReceiver());
        assertEquals(0, PlutoPortMode.BOTH.getPrimaryReceiver());
        assertEquals(2, PlutoPortMode.BOTH.getReceiverCount());
        assertFalse(PlutoPortMode.RX1.usesRx2());
    }

    @Test
    void bothReceiversAreSeparated()
    {
        short[] samples = {2047, -2048, 1024, 0, 1, 2, 3, 4};
        float[][] ports = PlutoTunerController.deinterleave(samples, samples.length);

        assertArrayEquals(new float[]{2047f / 2048, -1.0f, 1f / 2048, 2f / 2048}, ports[0]);
        assertArrayEquals(new float[]{0.5f, 0.0f, 3f / 2048, 4f / 2048}, ports[1]);
    }

    @Test
    void referenceCorrectionConvertsToTheCrystalFrequency()
    {
        assertEquals(40_000_500L, PlutoTunerController.getReferenceFrequency(12.5, 40_000_000L));
        assertEquals(39_999_520L, PlutoTunerController.getReferenceFrequency(-12.0, 40_000_000L));
        assertEquals(12.5, PlutoTunerController.getReferencePpm(40_000_500L, 40_000_000L));
        assertEquals(0.0, PlutoTunerController.getReferencePpm(40_000_000L, 40_000_000L));
    }

    @Test
    void newConfigurationLeavesTheCrystalCorrectionAlone() throws Exception
    {
        //Never set: the Pluto's own (fw_setenv) xo_correction must not be reset to 0 PPM
        PlutoTunerConfiguration configuration = new PlutoTunerConfiguration("test");
        assertNull(configuration.getReferencePpm());

        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String json = mapper.writeValueAsString(configuration);
        assertFalse(json.contains("reference_ppm"));
        PlutoTunerConfiguration restored = assertInstanceOf(PlutoTunerConfiguration.class,
                mapper.readValue(json, TunerConfiguration.class));
        assertNull(restored.getReferencePpm());

        //Zero is a setting of its own
        configuration.setReferencePpm(0.0);
        restored = assertInstanceOf(PlutoTunerConfiguration.class,
                mapper.readValue(mapper.writeValueAsString(configuration), TunerConfiguration.class));
        assertEquals(0.0, restored.getReferencePpm());
    }

    @Test
    void onlyTransientUsbErrorsAreRetried()
    {
        //EIO, EPIPE and ETIMEDOUT (linux, windows, macOS), wrapped as the start failure is
        for(int code : new int[]{5, 32, 110, 138, 60})
        {
            assertTrue(PlutoTunerController.isTransientUsbError(new SourceException("start",
                    new IioException("refill", code))), "errno " + code);
        }

        //No access (EACCES), no device (ENODEV/ENOENT), and failures that aren't libiio errors
        assertFalse(PlutoTunerController.isTransientUsbError(new SourceException("start",
                new IioException("open", 13))));
        assertFalse(PlutoTunerController.isTransientUsbError(new SourceException("start",
                new IioException("open", 19))));
        assertFalse(PlutoTunerController.isTransientUsbError(new SourceException("start",
                new IioException("open", 2))));
        assertFalse(PlutoTunerController.isTransientUsbError(new SourceException("no PlutoSDR")));
        assertFalse(PlutoTunerController.isTransientUsbError(new SourceException("start",
                new IioException("libiio version 1.0 isn't supported"))));
    }

    @Test
    void manualGainMaximumFollowsTheBand()
    {
        assertEquals(73, PlutoTunerController.getMaximumGain(433_920_000L));
        assertEquals(71, PlutoTunerController.getMaximumGain(2_400_000_000L));
        assertEquals(62, PlutoTunerController.getMaximumGain(5_800_000_000L));
    }

    /**
     * Controller without a device, whose gain modes can be set.
     */
    private static PlutoTunerController gainController(PlutoGainMode... initial)
    {
        return new PlutoTunerController(1, "2", null)
        {
            private final PlutoGainMode[] mModes = initial;

            @Override
            public List<PlutoGainMode> getGainModes()
            {
                return List.of(PlutoGainMode.values());
            }

            @Override
            public PlutoGainMode getGainMode(int receiver)
            {
                return mModes[receiver];
            }

            @Override
            public void setGainMode(int receiver, PlutoGainMode mode)
            {
                mModes[receiver] = mode;
            }
        };
    }

    @Test
    void gainLadderIsUnavailableBeforeTheTunerStarts()
    {
        PlutoTunerController port1 = new PlutoTunerController(1, "2", null);
        assertNull(port1.getGainLadder());
        assertNull(new PlutoPort2TunerController(port1, null).getGainLadder());
    }

    @Test
    void gainLadderSetsAndRestoresOnlyItsReceiver() throws SourceException
    {
        PlutoTunerController port1 = gainController(PlutoGainMode.FAST_ATTACK, PlutoGainMode.SLOW_ATTACK);
        PlutoPort2TunerController port2 = new PlutoPort2TunerController(port1, null);
        port1.setGain(0, 30);
        port1.setGain(1, 40);

        GainLadder ladder = port2.getGainLadder();
        assertEquals(port1.getMaximumGain() + 1, ladder.getStepCount());
        assertEquals(40, ladder.getStep());
        ladder.prepare();
        ladder.setStep(12);
        assertEquals("12 dB", ladder.getStepLabel(12));
        assertEquals(PlutoGainMode.MANUAL, port1.getGainMode(1));
        assertEquals(12, port1.getGain(1));
        assertEquals(PlutoGainMode.FAST_ATTACK, port1.getGainMode(0));
        assertEquals(30, port1.getGain(0));

        ladder.restore();
        assertEquals(PlutoGainMode.SLOW_ATTACK, port1.getGainMode(1));
        assertEquals(40, port1.getGain(1));
    }

    @Test
    void gainOptimizationOfOnePortHoldsTheSharedFrequency()
    {
        PlutoTunerController port1 = new PlutoTunerController(1, "2", null);
        PlutoPort2TunerController port2 = new PlutoPort2TunerController(port1, null);

        port2.setFrequencyHeld(true);
        assertTrue(port2.isPortInUse()); //So port 1 can't retune it
        port2.setFrequencyHeld(false);
        assertFalse(port2.isPortInUse());

        port1.setFrequencyHeld(true);
        assertTrue(port1.isInUse());
        assertThrows(SourceException.class, () -> port2.setFrequency(port1.getFrequency() + 1_000_000));
        port1.setFrequencyHeld(false);
        assertFalse(port1.isInUse());
    }

    @Test
    void listAttributesAreSplit()
    {
        assertEquals(List.of("A_BALANCED", "B_BALANCED", "C_BALANCED"),
                PlutoTunerController.parseList(" A_BALANCED B_BALANCED  C_BALANCED\n"));
        assertTrue(PlutoTunerController.parseList(null).isEmpty());
    }

    @Test
    void portNamesKeepTheirMeaningInEveryMode()
    {
        PlutoDeviceInformation info = new PlutoDeviceInformation("1044", "Pluto", "ad9361", "v0.38", "usb:1.2.5",
                "0.26", true);

        assertEquals("PlutoSDR 1044", PlutoTuner.getPreferredName(info, false));
        assertEquals("PlutoSDR 1044 RX2", PlutoTuner.getPreferredName(info, true));
    }

    @Test
    void streamStatisticsReportTheLoad()
    {
        PlutoStreamMonitor monitor = new PlutoStreamMonitor("test");
        assertFalse(monitor.getStatistics().streaming());

        monitor.start(2, 4_000_000, true);
        monitor.overflow();
        monitor.overflow();
        PlutoStreamStatistics statistics = monitor.getStatistics();

        assertTrue(statistics.streaming());
        assertEquals(32_000_000.0, statistics.expectedBytesPerSecond());
        assertEquals(2, statistics.overflows());
        assertTrue(statistics.millisecondsSinceOverflow() >= 0);
        monitor.stop();
        assertFalse(monitor.getStatistics().streaming());
    }

    @Test
    void newConfigurationIsTunableOnEveryPluto()
    {
        PlutoTunerConfiguration configuration = new PlutoTunerConfiguration("test");

        assertTrue(configuration.getFrequency() >= PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ);
        assertEquals(PlutoGainMode.DEFAULT, configuration.getGainMode());
        assertEquals(PlutoSampleRate.DEFAULT.getRate(), configuration.getSampleRate());
    }

    @Test
    void factoryCreatesTheConfiguration()
    {
        assertInstanceOf(PlutoTunerConfiguration.class, TunerFactory.getTunerConfiguration(TunerType.PLUTOSDR, "id"));
    }

    @Test
    void portTwoControllerStartsAndSharesTheLockOfPortOne()
    {
        //The TunerController constructor uses the lock before the port 2 controller has its port 1
        PlutoTunerController port1 = new PlutoTunerController(1, "2", null);
        PlutoPort2TunerController port2 = new PlutoPort2TunerController(port1, null);
        assertTrue(port1.getLock() == port2.getLock());
    }

    @Test
    void reservationOfOnePortHoldsTheSharedFrequencyOfBoth()
    {
        PlutoTunerController controller1 = new PlutoTunerController(1, "2", null);
        PlutoPort2TunerController controller2 = new PlutoPort2TunerController(controller1, null);
        PlutoTuner port1 = new PlutoTuner(controller1, null, ChannelizerType.POLYPHASE);
        PlutoPort2Tuner port2 = new PlutoPort2Tuner(port1, controller2, null, ChannelizerType.POLYPHASE);
        port1.setOtherPort(port2);
        port2.setOtherPort(port1);

        assertTrue(port1.reserve("survey"));
        assertTrue(port2.isReserved()); //So the tuner manager doesn't source channels from it
        assertEquals("survey on the other port", port2.getReservation());
        assertFalse(port2.reserve("survey"));
        assertTrue(controller1.isInUse());
        assertThrows(SourceException.class, () -> controller2.setFrequency(controller1.getFrequency() + 1_000_000));
        port1.release("survey");
        assertFalse(port1.isReserved());
        assertFalse(port2.isReserved());

        //Channels on the other port hold the frequency that a survey needs to move, but they aren't a reservation
        controller2.setLockedSampleRate(true);
        assertFalse(port1.isReserved());
        assertFalse(port1.reserve("survey"));
        controller2.setLockedSampleRate(false);
        assertTrue(port1.reserve("survey"));
    }

    @Test
    void lockOfOnePortIsReportedToTheOther()
    {
        PlutoTunerController controller1 = new PlutoTunerController(1, "2", null);
        PlutoPort2TunerController controller2 = new PlutoPort2TunerController(controller1, null);
        PlutoTuner port1 = new PlutoTuner(controller1, null, ChannelizerType.POLYPHASE);
        PlutoPort2Tuner port2 = new PlutoPort2Tuner(port1, controller2, null, ChannelizerType.POLYPHASE);
        port1.setOtherPort(port2);
        port2.setOtherPort(port1);
        List<TunerEvent> events = new ArrayList<>();
        port1.addTunerEventListener(events::add);

        controller2.setLockedSampleRate(true);

        assertEquals(1, events.size());
        assertEquals(TunerEvent.Event.UPDATE_LOCK_STATE, events.getFirst().getEvent());
        assertEquals(port1, events.getFirst().getTuner());
    }

    @Test
    void portTwoFrequencyIsSavedForPortOne()
    {
        DiscoveredUSBTuner port1 = new DiscoveredUSBTuner(TunerClass.PLUTOSDR, 1, "2", ChannelizerType.POLYPHASE);
        DiscoveredPlutoPort2Tuner port2 = new DiscoveredPlutoPort2Tuner(port1, ChannelizerType.POLYPHASE);
        port1.setTunerConfiguration(new PlutoTunerConfiguration("port 1"));
        port2.setTunerConfiguration(new PlutoPort2TunerConfiguration("port 2"));

        port2.setConfiguredFrequency(851_000_000L);

        assertEquals(851_000_000L, port2.getTunerConfiguration().getFrequency());
        assertEquals(851_000_000L, port1.getTunerConfiguration().getFrequency());
    }
}
