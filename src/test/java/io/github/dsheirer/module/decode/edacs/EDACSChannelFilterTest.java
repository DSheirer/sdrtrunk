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
package io.github.dsheirer.module.decode.edacs;

import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertEquivalentAtFilterRate;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertEquivalentAtRate;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertFlagIgnoredWhenDecimating;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertUndecimatedRatesMatchDecoder;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertUnflaggedEventRestoresFilter;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.bytes;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.getInterfererOffset;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.impair;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.of;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.run;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.shape;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.EventBus;
import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.event.ChannelStartProcessingRequest;
import io.github.dsheirer.dsp.filter.FilterFactory;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport;
import io.github.dsheirer.module.decode.ChannelFilterTestSupport.DecoderUnderTest;
import io.github.dsheirer.module.decode.edacs.channel.EDACSChannel;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import io.github.dsheirer.module.decode.edacs.type.VoiceMode;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.nbfm.NBFMDecoder;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/**
 * EDACS control channel and ProVoice decoder channel filters, on synthetic control channel frames and ProVoice frames:
 * at the filter's sample rate and at 1.024 times it, the decoded messages, the symbol stream and the decoder's source
 * events are identical whether the decoder filters the raw channel itself or receives it pre-filtered with the
 * published taps and the channel filter flag, the flag changes nothing at a sample rate where the decoder decimates,
 * and the published taps are the decoder's own design.
 */
public class EDACSChannelFilterTest
{
    private static final double SYMBOL_RATE = 9600.0;
    private static final double DEVIATION = 2400.0;
    private static final double SECONDS = 3.0;
    private static final double SWEEP_SECONDS = 1.0;
    private static final double NOISE = 0.05;
    private static final long CONTROL_SYNC = 0x555557125555L;
    private static final int CONTROL_SYNC_LENGTH = 48;
    private static final int CONTROL_FRAME_LENGTH = CONTROL_SYNC_LENGTH + EDACSExtendedAddressingMessage.FRAME_LENGTH;
    private static final String PROVOICE_SYNC = "13131333111311311133113311331133";
    private static final int PROVOICE_FRAME_LENGTH = 768;
    private static final int PROVOICE_MARKER_OFFSET = 464;
    private static final int VOICE_MARKER = 0x2175;

    /** Digital (ProVoice) group call assignment: MT1 0x03, LCN 5, talkgroup 1234, from source radio 5678 */
    private static final int DIGITAL_GROUP_CALL = (0x03 << 23) | (5 << 17) | 1234;
    private static final int SOURCE = 5678;

    /**
     * Control channel: repeated frames of a group call assignment.  A negative deviation is a one bit.
     */
    private static float[][] control(double sampleRate, double seconds)
    {
        boolean[] bits = new boolean[(int)(seconds * SYMBOL_RATE)];
        CorrectedBinaryMessage words = EDACSTestFrames.control(DIGITAL_GROUP_CALL, SOURCE);

        for(int x = 0; x < bits.length; x++)
        {
            int position = x % CONTROL_FRAME_LENGTH;
            bits[x] = position < CONTROL_SYNC_LENGTH ?
                ((CONTROL_SYNC >> (CONTROL_SYNC_LENGTH - 1 - position)) & 1) == 1 :
                words.get(position - CONTROL_SYNC_LENGTH);
        }

        return fsk2(bits, false, sampleRate);
    }

    /**
     * ProVoice: frames with random payloads, the sync pattern and the voice marker.  A positive deviation is a one bit.
     */
    private static float[][] proVoice(double sampleRate, double seconds)
    {
        Random random = new Random(31);
        boolean[] bits = new boolean[(int)(seconds * SYMBOL_RATE)];

        for(int x = 0; x < bits.length; x++)
        {
            int position = x % PROVOICE_FRAME_LENGTH;

            if(position < PROVOICE_SYNC.length())
            {
                bits[x] = PROVOICE_SYNC.charAt(position) == '3';
            }
            else if(position >= PROVOICE_MARKER_OFFSET && position < PROVOICE_MARKER_OFFSET + 16)
            {
                bits[x] = ((VOICE_MARKER >> (15 - (position - PROVOICE_MARKER_OFFSET))) & 1) == 1;
            }
            else
            {
                bits[x] = random.nextBoolean();
            }
        }

        return fsk2(bits, true, sampleRate);
    }

    /**
     * Two level FSK: raised cosine shaped frequency pulses at +/- 2400 Hz, frequency modulated.
     */
    private static float[][] fsk2(boolean[] bits, boolean positiveOne, double sampleRate)
    {
        double[] levels = new double[bits.length];

        for(int x = 0; x < bits.length; x++)
        {
            levels[x] = bits[x] == positiveOne ? 1.0 : -1.0;
        }

        double[] frequency = shape(levels, sampleRate, SYMBOL_RATE, 0.5);
        float[] i = new float[frequency.length];
        float[] q = new float[frequency.length];
        double phase = 0.0;

        for(int n = 0; n < frequency.length; n++)
        {
            phase += 2.0 * Math.PI * frequency[n] * DEVIATION / sampleRate;
            i[n] = (float)Math.cos(phase);
            q[n] = (float)Math.sin(phase);
        }

        return new float[][]{i, q};
    }

    private static DecoderUnderTest wire(AbstractEDACSDecoder decoder, List<String> output)
    {
        decoder.setMessageListener(message -> output.add(message(message)));
        decoder.setBufferListener(buffer -> output.add(bytes(buffer)));
        decoder.setSymbolListener(symbol -> output.add("Y" + Integer.toHexString(Float.floatToRawIntBits(symbol))));
        decoder.setSourceEventListener(event -> output.add("E" + event.getEvent() + " " + event.getValue()));
        decoder.start();
        return of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
    }

    private static DecoderUnderTest controlDecoder(List<String> output)
    {
        return wire(new EDACSDecoder(false), output);
    }

    private static DecoderUnderTest proVoiceDecoder(List<String> output)
    {
        return wire(new EDACSProVoiceDecoder(VOICE_MARKER), output);
    }

    private static String message(IMessage message)
    {
        return (message.isValid() && (message instanceof DigitalGroupCall || message instanceof VoiceMessage) ?
            "V" : "M") + message;
    }

    /**
     * Checks equivalence at the filter's rate and at 1.024 times it, that a later unflagged sample rate change restores
     * the decoder's filter, that nearly every frame decodes, and the flag at twice the filter's rate, where the decoder
     * decimates.
     */
    private static void check(String label, Function<List<String>, DecoderUnderTest> factory,
                              DoubleFunction<float[][]> signal, int frames)
    {
        ChannelSpecification.ChannelFilter filter = AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND);
        double rate = filter.sampleRate();
        float[][] raw = impair(signal.apply(rate), rate, getInterfererOffset(filter, rate), 1.0, NOISE, 1);
        assertEquivalentAtFilterRate(label, factory, raw, filter);
        assertUnflaggedEventRestoresFilter(label, factory, raw, filter);

        //The comparison covers decoded messages: nearly every frame decodes
        long valid = run(factory, raw, rate, false, null).stream().filter(item -> item.startsWith("V")).count();
        assertTrue(valid >= frames - 3, label + " valid frames: " + valid + " of " + frames);

        double otherRate = rate * 1.024;
        float[][] other = impair(signal.apply(otherRate), otherRate, getInterfererOffset(filter, otherRate), 1.0,
            NOISE, 4);
        assertEquivalentAtRate(label, factory, other, filter, otherRate);
        valid = run(factory, other, otherRate, true, filter.getTaps(otherRate)).stream()
            .filter(item -> item.startsWith("V")).count();
        assertTrue(valid >= frames - 3, label + " valid frames at " + otherRate + " Hz: " + valid + " of " + frames);

        double decimatingRate = rate * 2.0;
        assertFlagIgnoredWhenDecimating(label, factory, impair(signal.apply(decimatingRate), decimatingRate,
            getInterfererOffset(filter, rate), 1.0, NOISE, 2), decimatingRate);
    }

    @Test
    void controlChannel()
    {
        check("EDACS control", EDACSChannelFilterTest::controlDecoder, rate -> control(rate, SECONDS),
            (int)(SECONDS * SYMBOL_RATE / CONTROL_FRAME_LENGTH) - 1);
    }

    @Test
    void proVoice()
    {
        check("EDACS ProVoice", EDACSChannelFilterTest::proVoiceDecoder, rate -> proVoice(rate, SECONDS),
            (int)(SECONDS * SYMBOL_RATE / PROVOICE_FRAME_LENGTH) - 1);
    }

    /**
     * The filter's undecimated rates are exactly the rates where each decoder skips its channel filter when flagged.
     */
    @Test
    void undecimatedRatesMatchTheDecoders()
    {
        assertUndecimatedRatesMatchDecoder("EDACS control", EDACSChannelFilterTest::controlDecoder,
            AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND), rate -> control(rate, SWEEP_SECONDS));
        assertUndecimatedRatesMatchDecoder("EDACS ProVoice", EDACSChannelFilterTest::proVoiceDecoder,
            AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND), rate -> proVoice(rate, SWEEP_SECONDS));
    }

    /**
     * The published taps are the decoder's own design at the filter's sample rate and at other rates, and the
     * configuration publishes the filter.
     */
    @Test
    void tapsAreTheDecodersOwnDesign()
    {
        ChannelSpecification.ChannelFilter filter = AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND);

        for(double rate : new double[]{50000.0, 51200.0, 48000.0, 16000.0, 95000.0})
        {
            assertArrayEquals(FilterFactory.getLowPass(rate, 6000, 8000, 60, WindowType.HAMMING, true),
                filter.getTaps(rate), "EDACS at " + rate);
        }

        assertEquals(50000.0, filter.sampleRate());
        assertEquals(6000.0, filter.passFrequency());
        assertEquals(8000.0, filter.stopFrequency());

        ChannelSpecification specification = new DecodeConfigEDACS().getChannelSpecification();
        assertTrue(specification.hasChannelFilter());
        ChannelSpecification.ChannelFilter published = specification.getChannelFilter();
        assertEquals(filter.sampleRate(), published.sampleRate());
        assertEquals(filter.passFrequency(), published.passFrequency());
        assertEquals(filter.stopFrequency(), published.stopFrequency());
        assertArrayEquals(filter.getTaps(filter.sampleRate()), published.getTaps(filter.sampleRate()));
    }

    /**
     * A sample rate that the decoder can't use leaves it unconfigured, exactly as without the channel filter hook: the
     * rate change throws (the channel filter design rejects it), receive() then fails on the missing channel filter,
     * and nothing is decoded, with or without the flag.
     */
    @Test
    void unsupportedSampleRateLeavesTheDecoderUnconfigured()
    {
        for(boolean flag : new boolean[]{false, true})
        {
            List<String> output = new ArrayList<>();

            for(DecoderUnderTest decoder : new DecoderUnderTest[]{controlDecoder(output), proVoiceDecoder(output)})
            {
                SourceEvent event = SourceEvent.sampleRateChange(12000.0, flag, "Test");
                assertThrows(IllegalArgumentException.class, () -> decoder.getSourceEventListener().receive(event));
                float[][] signal = control(12000.0, 0.5);
                ComplexSamples samples = new ComplexSamples(Arrays.copyOf(signal[0], 2048),
                    Arrays.copyOf(signal[1], 2048), 0);
                assertThrows(NullPointerException.class, () -> decoder.receive(samples));
            }

            assertTrue(output.isEmpty(), "output " + output.size());
        }
    }

    /**
     * A rejected rate change after a flagged one leaves the decoder with its configured channel filter, which it then
     * applies, exactly as after an unflagged one.
     */
    @Test
    void rejectedRateChangeAfterFlaggedOneStillFilters()
    {
        ChannelSpecification.ChannelFilter filter = AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND);
        double rate = filter.sampleRate();
        float[][] raw = impair(control(rate, SWEEP_SECONDS), rate, getInterfererOffset(filter, rate), 1.0, NOISE, 6);
        List<String> expected = run(EDACSChannelFilterTest::controlDecoder, raw, rate, false, null);
        assertFalse(expected.isEmpty());

        List<String> output = new ArrayList<>();
        DecoderUnderTest decoder = controlDecoder(output);
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(rate, true, "Test"));
        assertThrows(IllegalArgumentException.class, () -> decoder.getSourceEventListener()
            .receive(SourceEvent.sampleRateChange(12000.0, false, "Test")));

        for(int offset = 0; offset + ChannelFilterTestSupport.BUFFER_SIZE <= raw[0].length;
            offset += ChannelFilterTestSupport.BUFFER_SIZE)
        {
            decoder.receive(new ComplexSamples(Arrays.copyOfRange(raw[0], offset, offset +
                ChannelFilterTestSupport.BUFFER_SIZE), Arrays.copyOfRange(raw[1], offset, offset +
                ChannelFilterTestSupport.BUFFER_SIZE), (long)(offset * 1000.0 / rate)));
        }

        decoder.stop();
        ChannelFilterTestSupport.assertSame("EDACS after a rejected rate change", expected, output);
    }

    /**
     * An analog traffic channel runs the NBFM decoder with its default configuration, so its configuration publishes
     * that decoder's channel filter.  The control channel, whatever its voice mode, and a ProVoice traffic channel
     * publish the EDACS decoder's.  The traffic channel manager marks the configurations that it creates.
     */
    @Test
    void analogTrafficChannelPublishesTheNBFMFilter()
    {
        ChannelSpecification.ChannelFilter nbfm = new DecodeConfigNBFM().getChannelSpecification().getChannelFilter();
        assertSameFilter(NBFMDecoder.getChannelFilter(12500), nbfm);

        for(VoiceMode mode : VoiceMode.values())
        {
            DecodeConfigEDACS control = new DecodeConfigEDACS();
            control.setVoiceMode(mode);
            assertSameFilter(AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND),
                control.getChannelSpecification().getChannelFilter());
        }

        for(VoiceMode mode : new VoiceMode[]{VoiceMode.ANALOG, VoiceMode.PROVOICE})
        {
            DecodeConfigEDACS control = new DecodeConfigEDACS();
            control.setVoiceMode(mode);
            EDACSTrafficChannelManager manager = new EDACSTrafficChannelManager(1);
            manager.createTrafficChannels(new Channel("EDACS", Channel.ChannelType.STANDARD), control);
            List<Channel> started = new ArrayList<>();
            EventBus bus = new EventBus();
            bus.register(new Object()
            {
                @Subscribe
                public void start(ChannelStartProcessingRequest request)
                {
                    started.add(request.getChannel());
                }
            });
            manager.setInterModuleEventBus(bus);
            DigitalGroupCall grant = new DigitalGroupCall(EDACSTestFrames.control(DIGITAL_GROUP_CALL, SOURCE), false,
                System.currentTimeMillis());
            manager.processChannelGrant(grant, new IdentifierCollection(List.of(new EDACSTalkgroup(1234))),
                new EDACSChannel(5, 851175000L));

            assertEquals(1, started.size(), mode.name());
            DecodeConfigEDACS traffic = assertInstanceOf(DecodeConfigEDACS.class,
                started.getFirst().getDecodeConfiguration());
            assertTrue(traffic.isTrafficChannel(), mode.name());
            assertSameFilter(mode == VoiceMode.ANALOG ? nbfm : AbstractEDACSDecoder.getChannelFilter(SignalRate.WIDEBAND),
                traffic.getChannelSpecification().getChannelFilter());
        }
    }

    private static void assertSameFilter(ChannelSpecification.ChannelFilter expected,
                                         ChannelSpecification.ChannelFilter actual)
    {
        assertEquals(expected.sampleRate(), actual.sampleRate());
        assertEquals(expected.passFrequency(), actual.passFrequency());
        assertEquals(expected.stopFrequency(), actual.stopFrequency());
        assertArrayEquals(expected.getTaps(expected.sampleRate()), actual.getTaps(expected.sampleRate()));
    }
}
