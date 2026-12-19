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

package io.github.dsheirer.module.decode;

import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.gui.symbol.CoherentCarrierTracker;
import io.github.dsheirer.gui.symbol.ModulationMeasurement;
import io.github.dsheirer.module.decode.dmr.DMRDecoder;
import io.github.dsheirer.module.decode.dmr.DecodeConfigDMR;
import io.github.dsheirer.module.decode.dpmr.DPMRDecoder;
import io.github.dsheirer.module.decode.dpmr.DecodeConfigDPMR;
import io.github.dsheirer.module.decode.nxdn.DecodeConfigNXDN;
import io.github.dsheirer.module.decode.nxdn.NXDNDecoder;
import io.github.dsheirer.module.decode.nxdn.layer3.type.TransmissionMode;
import io.github.dsheirer.module.decode.p25.phase1.P25P1ChannelFilterTest;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderC4FM;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DecoderLSM;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSK;
import io.github.dsheirer.module.decode.p25.phase2.P25P2DecoderHDQPSKTest;
import io.github.dsheirer.module.decode.tetra.DecodeConfigTetra;
import io.github.dsheirer.module.decode.tetra.TetraBits;
import io.github.dsheirer.module.decode.tetra.TetraDecoder;
import io.github.dsheirer.module.decode.tetra.TetraModulator;
import io.github.dsheirer.module.decode.ysf.DecodeConfigYSF;
import io.github.dsheirer.module.decode.ysf.YSFDecoder;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.dqpsk;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.fsk4;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.shape;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Symbols broadcast with their deviation and complex sample traces for the modulation analysis display: the traces
 * are display only and don't change decoding, the deviation is in Hertz at the decoder's symbol instants including the
 * carrier offset, and the complex samples are at the decoder's symbol instants.
 */
public class SymbolSampleBroadcastTest
{
    private static final double SAMPLE_RATE = 50000.0;
    private static final int BUFFER_SIZE = 2048;
    private static final double SECONDS = 1.0;
    private static final int TRACE_POINTS = ISymbolSampleListener.TRACE_POINTS;
    //Symbols skipped while the decoder synchronizes and the carrier tracker converges
    private static final int SETTLE_SYMBOLS = 2000;
    //Carrier offset applied to the signals for the frequency error measurement
    private static final double CARRIER_OFFSET = 150.0;
    //Largest I/Q EVM (percent) for samples at the decoder's symbol instants
    private static final double IQ_EVM = 8.0;
    private static final double C4FM_IQ_EVM = 17.0;

    /**
     * Decoder under test, with its sample rate event and complex sample inputs.
     */
    record Decoder(FeedbackDecoder decoder, Listener<SourceEvent> events, Listener<ComplexSamples> samples,
                   Runnable stop) {}

    /**
     * Symbols and their traces (a NaN symbol with null traces for a gap), modulation notifications and messages
     * recorded from a decoder.
     */
    record Output(float[] symbols, List<Float> sampleSymbols, List<float[]> deviation, List<float[]> magnitude,
                  List<float[]> i,
                  List<float[]> q, List<Float> gaps, List<SymbolModulation> modulations, List<String> messages) {}

    /**
     * Decoder test case with a matching synthetic signal.
     */
    record Case(String label, Supplier<Decoder> factory, float[][] signal, double sampleRate)
    {
        Case(String label, Supplier<Decoder> factory, float[][] signal)
        {
            this(label, factory, signal, SAMPLE_RATE);
        }
    }

    private static Decoder phase2()
    {
        P25P2DecoderHDQPSK d = new P25P2DecoderHDQPSK(null);
        return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
    }

    /**
     * Framed (synchronized) signals: the decoders' symbol timing tracks them, so the measurements are at the true
     * symbol instants.  The random symbols of decoders() don't synchronize the decoders.  The other 4FSK decoders share
     * the P25 C4FM decoder's symbol processor and deviation scaling.
     */
    static Stream<Case> framed()
    {
        float[][] c4fm = p25c4fm(SAMPLE_RATE);
        return Stream.of(
            new Case("P25 C4FM signal, C4FM decoder", SymbolSampleBroadcastTest::c4fm, c4fm),
            new Case("P25 C4FM signal, LSM decoder", SymbolSampleBroadcastTest::lsm, c4fm),
            new Case("P25 LSM signal, LSM decoder", SymbolSampleBroadcastTest::lsm, P25P1ChannelFilterTest.lsm(SAMPLE_RATE)),
            new Case("P25 Phase 2", SymbolSampleBroadcastTest::phase2, P25P2DecoderHDQPSKTest.signal(31),
                    P25P2DecoderHDQPSKTest.SIGNAL_SAMPLE_RATE),
            tetra());
    }

    private static Decoder c4fm()
    {
        P25P1DecoderC4FM d = new P25P1DecoderC4FM();
        return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
    }

    private static Decoder lsm()
    {
        P25P1DecoderLSM d = new P25P1DecoderLSM();
        return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
    }

    static Stream<Case> decoders()
    {
        return Stream.of(
            new Case("P25 Phase 1 C4FM", SymbolSampleBroadcastTest::c4fm, fsk4(SAMPLE_RATE, 4800.0, 1800.0, SECONDS, 21)),
            new Case("P25 Phase 1 LSM", SymbolSampleBroadcastTest::lsm, dqpsk(SAMPLE_RATE, 4800.0, SECONDS, 22)),
            new Case("P25 Phase 2", (Supplier<Decoder>)() -> {
                P25P2DecoderHDQPSK d = new P25P2DecoderHDQPSK(null);
                return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
            }, dqpsk(SAMPLE_RATE, 6000.0, SECONDS, 23)),
            new Case("DMR", (Supplier<Decoder>)() -> {
                DMRDecoder d = new DMRDecoder(new DecodeConfigDMR(), false);
                return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
            }, fsk4(SAMPLE_RATE, 4800.0, 1944.0, SECONDS, 24)),
            new Case("NXDN 9600", (Supplier<Decoder>)() -> {
                DecodeConfigNXDN config = new DecodeConfigNXDN();
                config.setTransmissionMode(TransmissionMode.M9600);
                NXDNDecoder d = new NXDNDecoder(config);
                return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
            }, fsk4(SAMPLE_RATE, TransmissionMode.M9600.getSymbolRate(),
                    TransmissionMode.M9600.getOuterSymbolDeviation(), SECONDS, 25)),
            new Case("YSF", (Supplier<Decoder>)() -> {
                YSFDecoder d = new YSFDecoder(new DecodeConfigYSF());
                return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
            }, fsk4(SAMPLE_RATE, DecodeConfigYSF.SYMBOL_RATE, 2700.0, SECONDS, 26)),
            new Case("dPMR", (Supplier<Decoder>)() -> {
                DPMRDecoder d = new DPMRDecoder(new DecodeConfigDPMR());
                return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
            }, fsk4(SAMPLE_RATE, DecodeConfigDPMR.SYMBOL_RATE, 1050.0, SECONDS, 27))
        );
    }

    /**
     * TETRA: synchronization and normal bursts from the test modulator.  The TETRA decoder broadcasts the soft symbols
     * of each detected burst, so this case covers burst detection and message decoding with the samples.
     */
    static Case tetra()
    {
        TetraModulator modulator = new TetraModulator();
        String sysinfo = new TetraBits().add(2, 2).add(0, 2).add(1001, 12).add(4, 4).add(3, 2).pad(124);

        for(int frame = 1; frame <= 8; frame++)
        {
            String sync = new TetraBits().add(2, 4).add(26, 6).add(0, 2).add(frame, 5).add(1, 6).add(0, 8)
                .add(302, 10).add(168, 14).add(0, 5).toString();
            modulator.synchronizationBurst(sync, sysinfo, 0, 0x3D3BC1);

            for(int slot = 2; slot <= 4; slot++)
            {
                modulator.normalBurst(sysinfo, sysinfo, 0, 0x3D3BC1);
            }
        }

        return new Case("TETRA", () -> {
            TetraDecoder d = new TetraDecoder(new DecodeConfigTetra());
            return new Decoder(d, d.getSourceEventListener(), d::receive, d::stop);
        }, modulator.modulate(SAMPLE_RATE));
    }

    /**
     * Shifts the signal by the carrier offset.
     */
    static float[][] shift(float[][] signal, double hertz, double sampleRate)
    {
        float[] i = new float[signal[0].length];
        float[] q = new float[signal[0].length];

        for(int n = 0; n < i.length; n++)
        {
            double phase = 2.0 * Math.PI * hertz * n / sampleRate;
            double cos = Math.cos(phase);
            double sin = Math.sin(phase);
            i[n] = (float)(signal[0][n] * cos - signal[1][n] * sin);
            q[n] = (float)(signal[1][n] * cos + signal[0][n] * sin);
        }

        return new float[][]{i, q};
    }

    static Output run(Supplier<Decoder> factory, float[][] signal, boolean samples)
    {
        return run(factory, signal, samples, 0, SAMPLE_RATE);
    }

    static Output run(Case c, float[][] signal)
    {
        return run(c.factory(), signal, true, 0, c.sampleRate());
    }

    private static float[] copy(float[] values)
    {
        return values != null ? values.clone() : null;
    }

    /**
     * Runs the decoder over the signal, recording the broadcast symbols and decoded messages, and the symbol traces
     * when requested.
     * @param toggle when more than zero, removes and registers the sample listener every toggle buffers.
     */
    static Output run(Supplier<Decoder> factory, float[][] signal, boolean samples, int toggle, double sampleRate)
    {
        Decoder decoder = factory.get();
        List<Float> symbols = new ArrayList<>();
        Output output = new Output(null, new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>(), new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        decoder.decoder().setSymbolListener(symbols::add);
        decoder.decoder().setMessageListener(message -> output.messages().add(message.toString()));
        ISymbolSampleListener sampleListener = new ISymbolSampleListener()
        {
            @Override
            public void modulation(SymbolModulation modulation)
            {
                output.modulations().add(modulation);
            }

            @Override
            public void receive(float symbol, float[] deviation, float[] magnitude, float[] i, float[] q)
            {
                assertEquals(TRACE_POINTS + 1, deviation.length);
                assertEquals(TRACE_POINTS + 1, magnitude.length);
                output.sampleSymbols().add(symbol);
                output.deviation().add(copy(deviation));
                output.magnitude().add(copy(magnitude));
                output.i().add(copy(i));
                output.q().add(copy(q));
                output.gaps().add(Float.NaN);
            }

            @Override
            public void gap(float missing)
            {
                output.sampleSymbols().add(Float.NaN);
                output.deviation().add(null);
                output.magnitude().add(null);
                output.i().add(null);
                output.q().add(null);
                output.gaps().add(missing);
            }
        };

        if(samples)
        {
            decoder.decoder().setSymbolSampleListener(sampleListener);
        }

        decoder.decoder().start();
        decoder.events().receive(SourceEvent.sampleRateChange(sampleRate, false, "Test"));
        int length = signal[0].length / BUFFER_SIZE * BUFFER_SIZE;

        for(int offset = 0; offset < length; offset += BUFFER_SIZE)
        {
            if(samples && toggle > 0 && (offset / BUFFER_SIZE) % toggle == 0)
            {
                if(decoder.decoder().hasSymbolSampleListener())
                {
                    decoder.decoder().removeSymbolSampleListener();
                }
                else
                {
                    decoder.decoder().setSymbolSampleListener(sampleListener);
                }
            }

            float[] i = new float[BUFFER_SIZE];
            float[] q = new float[BUFFER_SIZE];
            System.arraycopy(signal[0], offset, i, 0, BUFFER_SIZE);
            System.arraycopy(signal[1], offset, q, 0, BUFFER_SIZE);
            decoder.samples().receive(new ComplexSamples(i, q, (long)(offset * 1000.0 / sampleRate)));
        }

        decoder.stop().run();

        if(samples && toggle == 0)
        {
            List<Float> withoutGaps = output.sampleSymbols().stream().filter(v -> !Float.isNaN(v)).toList();
            assertEquals(symbols, withoutGaps, "Both listeners receive the same symbols");
        }

        float[] symbolArray = new float[symbols.size()];

        for(int x = 0; x < symbolArray.length; x++)
        {
            symbolArray[x] = symbols.get(x);
        }

        return new Output(symbolArray, output.sampleSymbols(), output.deviation(), output.magnitude(), output.i(),
                output.q(),
                output.gaps(), output.modulations(), output.messages());
    }

    @TestFactory
    public Stream<DynamicTest> tracesDoNotChangeDecoding()
    {
        return Stream.concat(decoders(), Stream.of(tetra())).map(c -> DynamicTest.dynamicTest(c.label(), () -> {
            Output without = run(c.factory(), c.signal(), false);
            Output with = run(c.factory(), c.signal(), true);
            assertTrue(without.symbols().length > 1000, c.label() + ": symbols are broadcast");
            assertArrayEquals(without.symbols(), with.symbols(), c.label() + ": symbols are the same with traces");
            assertEquals(without.messages(), with.messages(), c.label() + ": messages are the same with traces");
            assertEquals(0, without.deviation().size(), c.label() + ": no traces without the listener");
            assertEquals(1, with.modulations().size(), c.label() + ": modulation sent once");
            SymbolModulation modulation = with.modulations().get(0);
            boolean differential = c.label().contains("LSM") || c.label().contains("Phase 2") ||
                    c.label().equals("TETRA");
            assertEquals(differential, modulation.differential(), c.label() + ": differential modulation");
            int traces = 0;

            for(int x = 0; x < with.deviation().size(); x++)
            {
                if(with.deviation().get(x) != null)
                {
                    traces++;
                    assertEquals(differential, with.i().get(x) != null, c.label() + ": complex samples");

                    if(x > SETTLE_SYMBOLS)
                    {
                        assertTrue(with.magnitude().get(x)[TRACE_POINTS] > 0.0f, c.label() + ": signal magnitude");
                    }
                }
            }

            assertEquals(with.symbols().length, traces, c.label() + ": a trace for each symbol");
        }));
    }

    /**
     * The sample listener coming and going mid-stream, as when the user switches tabs, doesn't change the symbols or
     * messages, and the modulation is sent again to the registered listener.
     */
    @TestFactory
    public Stream<DynamicTest> sampleListenerChurnDoesNotChangeDecoding()
    {
        return Stream.concat(decoders(), Stream.of(tetra())).map(c -> DynamicTest.dynamicTest(c.label(), () -> {
            Output without = run(c.factory(), c.signal(), false);
            Output toggled = run(c.factory(), c.signal(), true, 3, SAMPLE_RATE);
            assertArrayEquals(without.symbols(), toggled.symbols(), c.label() + ": symbols are the same");
            assertEquals(without.messages(), toggled.messages(), c.label() + ": messages are the same");
            long traces = toggled.deviation().stream().filter(t -> t != null).count();
            assertTrue(traces > 0 && traces < toggled.symbols().length,
                    c.label() + ": traces only while the listener is registered");
        }));
    }

    /**
     * Measurements over the symbols after the settling period, from the deviation at each symbol instant.
     */
    static ModulationMeasurement.Result measure(Output output)
    {
        List<Float> deviations = new ArrayList<>();
        List<Byte> levels = new ArrayList<>();

        for(int x = SETTLE_SYMBOLS; x < output.deviation().size(); x++)
        {
            float[] deviation = output.deviation().get(x);

            if(deviation != null)
            {
                deviations.add(deviation[TRACE_POINTS]);
                levels.add(ModulationMeasurement.level(output.sampleSymbols().get(x)));
            }
        }

        float[] deviationArray = new float[deviations.size()];
        byte[] levelArray = new byte[levels.size()];

        for(int x = 0; x < deviationArray.length; x++)
        {
            deviationArray[x] = deviations.get(x);
            levelArray[x] = levels.get(x);
        }

        return ModulationMeasurement.measure(deviationArray, levelArray, deviationArray.length);
    }

    /**
     * Framed signals at each protocol's nominal deviation (P25 C4FM through both P25 Phase 1 decoders), on frequency
     * and with a carrier offset: the deviation at the decoder's symbol instants measures the nominal symbol deviation
     * in Hertz, with the carrier offset as the frequency error.  The differential demodulators remove a coarse carrier
     * offset ahead of the symbol processor, so this also covers adding it back.
     */
    @TestFactory
    public Stream<DynamicTest> deviationMeasuresTheSignal()
    {
        return framed().flatMap(c -> Stream.of(0.0, CARRIER_OFFSET).map(offset ->
            DynamicTest.dynamicTest(c.label() + " " + offset + " Hz", () -> {
                Output output = run(c, offset == 0.0 ? c.signal() : shift(c.signal(), offset, c.sampleRate()));
                ModulationMeasurement.Result result = measure(output);
                double nominal = output.modulations().get(0).outerDeviation();
                System.out.printf("%s, %.0f Hz offset: frequency error %.1f Hz, symbol deviation %.1f Hz " +
                        "(nominal %.0f), fidelity %.2f%%, %d symbols%n", c.label(), offset, result.frequencyError(),
                        result.symbolDeviation(), nominal, result.fidelity(), result.count());
                assertTrue(result.count() > 1000, c.label() + ": symbols measured " + result.count());
                assertEquals(offset, result.frequencyError(), 0.01 * nominal, c.label() + ": frequency error");
                assertEquals(nominal, result.symbolDeviation(), 0.02 * nominal, c.label() + ": symbol deviation");
                assertTrue(result.fidelity() < 5.0, c.label() + ": modulation fidelity " + result.fidelity());
            })));
    }

    /**
     * I/Q EVM of the derotated complex samples at the given trace point, after the settling period, with the carrier
     * tracker's rate hint from the measured frequency error.
     */
    static double evm(Output output, int point)
    {
        ModulationMeasurement.Result result = measure(output);
        double rateHint = 2.0 * Math.PI * result.frequencyError() / output.modulations().get(0).symbolRate();
        CoherentCarrierTracker tracker = new CoherentCarrierTracker();
        float[] derotated = new float[2];
        List<Float> i = new ArrayList<>();
        List<Float> q = new ArrayList<>();

        for(int x = 0; x < output.i().size(); x++)
        {
            if(output.i().get(x) == null)
            {
                tracker.gap(output.gaps().get(x));
            }
            else if(tracker.process(output.sampleSymbols().get(x), output.i().get(x)[point],
                    output.q().get(x)[point], rateHint, derotated) && x >= SETTLE_SYMBOLS)
            {
                i.add(derotated[0]);
                q.add(derotated[1]);
            }
        }

        float[] iArray = new float[i.size()];
        float[] qArray = new float[q.size()];

        for(int x = 0; x < iArray.length; x++)
        {
            iArray[x] = i.get(x);
            qArray[x] = q.get(x);
        }

        assertTrue(iArray.length > 500, "Enough points: " + iArray.length);
        return ModulationMeasurement.evm(iArray, qArray, iArray.length);
    }

    /**
     * P25 C4FM as transmitted: raised cosine frequency pulses followed by the inverse sinc shaping filter, so that the
     * phase change across each symbol period is exactly +/- PI/4 or +/- 3PI/4 (the same as LSM) at 600 Hz deviation per
     * level.  The frames are the same as P25P1ChannelFilterTest.
     */
    private static float[][] p25c4fm(double sampleRate)
    {
        return p25c4fm(sampleRate, 0.0);
    }

    /**
     * P25 C4FM as p25c4fm(double), with amplitude modulation that follows the frequency: magnitude 1 + am * level / 3,
     * so the magnitude at each symbol instant identifies the symbol.
     */
    private static float[][] p25c4fm(double sampleRate, double am)
    {
        List<Dibit> dibits = P25P1ChannelFilterTest.getDibits(21);
        double[] levels = new double[dibits.size()];

        for(int x = 0; x < levels.length; x++)
        {
            levels[x] = switch(dibits.get(x))
            {
                case D01_PLUS_3 -> 3.0;
                case D00_PLUS_1 -> 1.0;
                case D10_MINUS_1 -> -1.0;
                default -> -3.0;
            };
        }

        double[] raisedCosine = shape(levels, sampleRate, 4800.0, 0.2);

        //Inverse sinc: (PI f T) / sin(PI f T) through the raised cosine passband (2880 Hz), by frequency sampling with a
        //Blackman window
        int taps = 257;
        int half = taps / 2;
        double[] filter = new double[taps];

        for(int n = 0; n < taps; n++)
        {
            double sum = 0.0;

            for(int k = -512; k < 512; k++)
            {
                double frequency = k * sampleRate / 1024.0;
                double x = Math.PI * Math.min(Math.abs(frequency), 2880.0) / 4800.0;
                double response = x == 0.0 ? 1.0 : x / Math.sin(x);
                sum += response * Math.cos(2.0 * Math.PI * k * (n - half) / 1024.0);
            }

            double window = 0.42 - 0.5 * Math.cos(2.0 * Math.PI * n / (taps - 1)) +
                    0.08 * Math.cos(4.0 * Math.PI * n / (taps - 1));
            filter[n] = sum / 1024.0 * window;
        }

        float[] i = new float[raisedCosine.length];
        float[] q = new float[raisedCosine.length];
        double phase = 0.0;

        for(int n = 0; n < raisedCosine.length; n++)
        {
            double frequency = 0.0;

            for(int t = 0; t < taps; t++)
            {
                int index = n - t + half;

                if(index >= 0 && index < raisedCosine.length)
                {
                    frequency += filter[t] * raisedCosine[index];
                }
            }

            phase += 2.0 * Math.PI * frequency * 600.0 / sampleRate;
            double magnitude = 1.0 + am * frequency / 3.0;
            i[n] = (float)(magnitude * Math.cos(phase));
            q[n] = (float)(magnitude * Math.sin(phase));
        }

        return new float[][]{i, q};
    }

    /**
     * The complex samples at the decoders' symbol instants are tight around the eight positions for LSM, Phase 2 and
     * TETRA, on frequency and with a carrier offset, and they spread half a symbol away from the symbol instants (the
     * middle of the trace).  C4FM through the LSM decoder shows the eight positions with a wider spread, since the C4FM
     * phase changes aren't exact; half a symbol away it shows eight positions rotated by PI/8, so it isn't checked.
     */
    @TestFactory
    public Stream<DynamicTest> complexSamplesAreAtTheDecoderSymbolInstants()
    {
        return framed().filter(c -> !c.label().contains("C4FM decoder"))
            .flatMap(c -> Stream.of(0.0, CARRIER_OFFSET).map(offset ->
            DynamicTest.dynamicTest(c.label() + " " + offset + " Hz", () -> {
                Output output = run(c, offset == 0.0 ? c.signal() : shift(c.signal(), offset, c.sampleRate()));
                double aligned = evm(output, TRACE_POINTS);
                double halfSymbol = evm(output, TRACE_POINTS / 2);
                System.out.printf("%s, %.0f Hz offset: I/Q EVM %.2f%% at the symbol instants, %.2f%% half a symbol " +
                        "away%n", c.label(), offset, aligned, halfSymbol);

                if(c.label().contains("C4FM"))
                {
                    assertTrue(aligned < C4FM_IQ_EVM, c.label() + ": EVM " + aligned);
                }
                else
                {
                    assertTrue(aligned < IQ_EVM, c.label() + ": EVM " + aligned);
                    assertTrue(halfSymbol > 4.0 * aligned, c.label() + ": EVM " + halfSymbol + " half a symbol away");
                }
            })));
    }

    /**
     * The signal magnitude from an FM decoder is at the decoder's symbol instants (delayed across the FM demodulator
     * and receive filter): with amplitude modulation that follows the frequency (about 10% per level), the magnitude at
     * each decided symbol instant tracks the decided level.  The differential decoders take the magnitude from the
     * complex samples, which complexSamplesAreAtTheDecoderSymbolInstants() covers.
     */
    @TestFactory
    public Stream<DynamicTest> magnitudeIsAtTheDecoderSymbolInstants()
    {
        float[][] signal = p25c4fm(SAMPLE_RATE, 0.3);
        return Stream.of(
            new Case("P25 C4FM decoder", SymbolSampleBroadcastTest::c4fm, signal)
        ).map(c -> DynamicTest.dynamicTest(c.label(), () -> {
            Output output = run(c, c.signal());
            double sumLevel = 0, sumMagnitude = 0, sumLevelMagnitude = 0, sumLevel2 = 0, sumMagnitude2 = 0;
            List<Float> magnitudes = new ArrayList<>();
            int n = 0;

            for(int x = SETTLE_SYMBOLS; x < output.magnitude().size(); x++)
            {
                if(output.magnitude().get(x) != null)
                {
                    double level = ModulationMeasurement.level(output.sampleSymbols().get(x));
                    double magnitude = output.magnitude().get(x)[TRACE_POINTS];
                    sumLevel += level;
                    sumMagnitude += magnitude;
                    sumLevelMagnitude += level * magnitude;
                    sumLevel2 += level * level;
                    sumMagnitude2 += magnitude * magnitude;
                    magnitudes.add((float)magnitude);
                    n++;
                }
            }

            double covariance = sumLevelMagnitude / n - sumLevel / n * sumMagnitude / n;
            double correlation = covariance / Math.sqrt((sumLevel2 / n - Math.pow(sumLevel / n, 2)) *
                    (sumMagnitude2 / n - Math.pow(sumMagnitude / n, 2)));
            float[] magnitudeArray = new float[magnitudes.size()];

            for(int x = 0; x < magnitudeArray.length; x++)
            {
                magnitudeArray[x] = magnitudes.get(x);
            }

            //Levels +/-1 and +/-3 at about 10% per level: RMS about sqrt(5) * 10% = 22.4%
            double magnitudeError = ModulationMeasurement.magnitudeError(magnitudeArray, magnitudeArray.length);
            System.out.printf("%s: magnitude to level correlation %.3f, magnitude error %.1f%%, %d symbols%n",
                    c.label(), correlation, magnitudeError, n);
            assertTrue(n > 1000, c.label() + ": symbols " + n);
            assertTrue(correlation > 0.97, c.label() + ": magnitude to level correlation " + correlation);
            assertEquals(22.4, magnitudeError, 4.0, c.label() + ": magnitude error");
        }));
    }

    @Test
    public void modulationIsSentBeforeTheFirstSymbolAndOnChange()
    {
        P25P1DecoderLSM decoder = new P25P1DecoderLSM();
        List<Float> symbols = new ArrayList<>();
        List<Object> events = new ArrayList<>();
        ISymbolSampleListener listener = new ISymbolSampleListener()
        {
            @Override
            public void modulation(SymbolModulation modulation)
            {
                events.add(modulation);
            }

            @Override
            public void receive(float symbol, float[] deviation, float[] magnitude, float[] i, float[] q)
            {
                events.add(symbol);
            }
        };
        SymbolModulation p25 = new SymbolModulation(4800, 1800, true);
        SymbolModulation p2 = new SymbolModulation(6000, 2250, true);
        float[] trace = new float[TRACE_POINTS + 1];
        assertFalse(decoder.hasSymbolSampleListener());
        decoder.setSymbolListener(symbols::add);
        decoder.broadcastSymbolSample(p25, 0.5f, trace, trace, null, null);
        decoder.setSymbolSampleListener(listener);
        assertTrue(decoder.hasSymbolSampleListener());
        decoder.broadcast(1.0f);
        decoder.broadcastSymbolSample(p25, 1.0f, trace, trace, null, null);
        decoder.broadcastSymbolSample(p25, 2.0f, trace, trace, trace, trace);
        decoder.broadcastSymbolSample(p2, 3.0f, trace, trace, trace, trace);
        decoder.removeSymbolSampleListener();
        decoder.broadcastSymbolSample(p2, 4.0f, trace, trace, null, null);
        decoder.setSymbolSampleListener(listener);
        decoder.broadcastSymbolSample(p2, 5.0f, trace, trace, null, null);
        assertEquals(List.of(p25, 1.0f, 2.0f, p2, 3.0f, p2, 5.0f), events);
        assertEquals(List.of(1.0f), symbols, "Only broadcast() sends to the symbol listener");
        decoder.removeSymbolSampleListener();
        assertNull(decoder.getSymbolSamples(new float[1], new float[1]));
        decoder.setSymbolSampleListener(listener);
        assertNotNull(decoder.getSymbolSamples(new float[1], new float[1]));
    }
}
