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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.settings.Settings;
import io.github.dsheirer.settings.source.ChannelizerType;
import io.github.dsheirer.source.tuner.recording.RecordingTuner;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Captures of short transmissions, from their start
 */
public class SurveyPreTriggerTest
{
    private static final long CENTER = 460_000_000L;
    private static final int RATE = 400_000;
    private static final int CHANNEL_RATE = 50_000;
    private static final long START = 1_700_000_000_000L;

    @TempDir
    Path mFolder;

    /**
     * Phase of a random 4800 baud 4-level FSK signal, the same for the same seed
     * @param rate of the samples
     */
    private static double[] createPhase(long seed, double seconds, int rate)
    {
        Random random = new Random(seed);
        double[] phase = new double[(int)(seconds * rate)];
        double start = 0;
        int symbol = 0;
        double step = nextStep(random);

        //From the time, not summed over the samples, so that every sample rate gives the same signal
        for(int x = 0; x < phase.length; x++)
        {
            double position = (double)x * 4800 / rate;

            while(position >= symbol + 1)
            {
                start += step;
                step = nextStep(random);
                symbol++;
            }

            phase[x] = start + step * (position - symbol);
        }

        return phase;
    }

    /**
     * Phase that a symbol turns: a deviation of 600 or 1800 Hz either way
     */
    private static double nextStep(Random random)
    {
        return 2.0 * Math.PI * (random.nextInt(4) * 2 - 3) * 600.0 / 4800.0;
    }

    @Test
    void shortTransmissionsAreCapturedWholePolyphase() throws Exception
    {
        verifyShortTransmissions(ChannelizerType.POLYPHASE);
    }

    @Test
    void shortTransmissionsAreCapturedWholeHeterodyne() throws Exception
    {
        verifyShortTransmissions(ChannelizerType.HETERODYNE);
    }

    @Test
    void shortTransmissionsAreCapturedWholeFastConvolution() throws Exception
    {
        verifyShortTransmissions(ChannelizerType.FAST_CONVOLUTION);
    }

    /**
     * Verifies that a transmission of 600 ms is captured whole, wherever it falls between the survey's looks: the capture matches the transmitted signal from its start to its end, without a gap, a repeat or a
     * phase jump where the kept samples join the channel's.
     */
    private void verifyShortTransmissions(ChannelizerType channelizer) throws Exception
    {
        double burst = 0.6;
        //Start times that fall on different phases of the half second looks, on channels too far apart to be in each
        //other's captures
        long[] offsets = {-131_250, -12_500, 118_750};
        double[] starts = {2.03, 2.21, 2.43};
        float[] samples = new float[RATE * 5 * 2];
        Random noise = new Random(1);

        for(int x = 0; x < samples.length; x++)
        {
            samples[x] = (float)(noise.nextGaussian() * 0.002);
        }

        for(int b = 0; b < offsets.length; b++)
        {
            double[] phase = createPhase(b, burst, RATE);
            int from = (int)(starts[b] * RATE);

            for(int x = 0; x < phase.length; x++)
            {
                double angle = phase[x] + 2.0 * Math.PI * offsets[b] * x / RATE;
                samples[2 * (from + x)] += (float)(0.1 * Math.cos(angle));
                samples[2 * (from + x) + 1] += (float)(0.1 * Math.sin(angle));
            }
        }

        SurveyModel model = survey(samples, channelizer);

        for(int b = 0; b < offsets.length; b++)
        {
            Integer id = model.findEntry(CENTER + offsets[b]);
            assertNotNull(id, "Transmission " + b + " found");
            SurveyEntry entry = model.getEntry(id);
            assertTrue(!entry.getRecordings().isEmpty(), "Transmission " + b + " captured");
            Path file = model.getFolder().resolve(entry.getRecordings().getFirst().path());
            int rate = getRate(file);
            double match = match(read(file), createPhase(b, burst, rate), SurveyRecordings.getCenterFrequency(file) -
                CENTER - offsets[b], rate);
            assertTrue(match > 0.98, "Transmission " + b + " matches " + match);
            //The chunk's time is that of its first sample, before the transmission
            long lead = START + Math.round(starts[b] * 1000) - entry.getRecordings().getFirst().start();
            assertTrue(lead > 50 && lead < 700, "Transmission " + b + " starts " + lead + " ms into the capture");
        }
    }

    /**
     * Surveys the samples as a recording replayed as fast as possible, keeping the captures
     */
    private SurveyModel survey(float[] samples, ChannelizerType channelizer) throws Exception
    {
        Path file = mFolder.resolve("TUNER_" + CENTER + "_baseband_20231114_221320.wav");
        WaveWriter writer = new WaveWriter(new AudioFormat(RATE, 16, 2, true, false), file);
        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();

        SurveyConfiguration configuration = new SurveyConfiguration();
        configuration.setSource(SurveyConfiguration.Source.RECORDING);
        configuration.setRecordingPath(file.toString());
        configuration.setKeepIdentifiedBaseband(true);
        configuration.setKeepUnknownBaseband(true);
        SurveyModel model = SurveyModel.create(mFolder.resolve("survey"), configuration);
        Settings settings = new Settings();
        settings.getTunerSettings().setChannelizerType(channelizer);
        RecordingTuner tuner = new SurveyManager(null, settings, null).createPlaybackTuner(file, null);
        SurveyEngine engine = new SurveyEngine(tuner, model);
        engine.setRecording("Test", START);
        SurveyReplayPacer pacer = engine.setFastReplay(5_000);
        tuner.getTunerController().setFastPlayOnce(engine::sourceEnded, pacer, START);
        CountDownLatch done = new CountDownLatch(1);
        engine.addCompletionListener(e -> done.countDown());

        try
        {
            tuner.start();
            engine.start();
            assertTrue(done.await(60, TimeUnit.SECONDS));
        }
        finally
        {
            engine.stopAndWait(5000);
            tuner.stop();
        }

        return model;
    }

    /**
     * Share of the capture's power, at the best delay, that matches the whole transmission coherently: a gap, repeat or
     * phase jump of the capture anywhere in the transmission lowers it
     * @param offset of the capture's center from the transmission's, in Hertz
     * @param rate of the capture
     */
    private static double match(float[] captured, double[] phase, double offset, int rate)
    {
        //A sample of each symbol or so is enough to tell
        int step = rate / 5_000;
        int count = (phase.length + step - 1) / step;
        float[] cos = new float[count];
        float[] sin = new float[count];

        for(int x = 0; x < count; x++)
        {
            double angle = phase[x * step] - 2.0 * Math.PI * offset * x * step / rate;
            cos[x] = (float)Math.cos(angle);
            sin[x] = (float)Math.sin(angle);
        }

        double best = 0;

        for(int delay = 0; delay + phase.length <= captured.length / 2; delay++)
        {
            double sumI = 0;
            double sumQ = 0;
            double power = 0;

            for(int x = 0; x < count; x++)
            {
                float i = captured[2 * (delay + x * step)];
                float q = captured[2 * (delay + x * step) + 1];
                sumI += i * cos[x] + q * sin[x];
                sumQ += q * cos[x] - i * sin[x];
                power += i * i + q * q;
            }

            best = Math.max(best, power > 0 ? (sumI * sumI + sumQ * sumQ) / (power * count) : 0);
        }

        return best;
    }

    private static int getRate(Path file) throws Exception
    {
        return Math.round(AudioSystem.getAudioFileFormat(file.toFile()).getFormat().getSampleRate());
    }

    private static float[] read(Path file) throws Exception
    {
        try(AudioInputStream audio = AudioSystem.getAudioInputStream(file.toFile()))
        {
            return ConversionUtils.convertFromSigned16BitSamples(ByteBuffer.wrap(audio.readAllBytes()));
        }
    }

    /**
     * Test: samples that don't come from the same signal aren't joined
     */
    @Test
    void unrelatedSamplesAreNotJoined()
    {
        Random random = new Random(2);
        float[][] noise = new float[4][10_000];

        for(float[] values: noise)
        {
            for(int x = 0; x < values.length; x++)
            {
                values[x] = (float)random.nextGaussian();
            }
        }

        assertNull(SurveyPreTrigger.join(noise[0], noise[1], new ComplexSamples(noise[2], noise[3], START),
            CHANNEL_RATE, 5_000));
    }

    /**
     * Test: the join finds the channel's delay, phase and gain, and its samples follow the extracted ones exactly, at a
     * length that the decoders take
     */
    @Test
    void joinsAtTheExactSample()
    {
        double[] phase = createPhase(3, 0.6, CHANNEL_RATE);
        float[] i = new float[20_000];
        float[] q = new float[20_000];
        float[] firstI = new float[4_096];
        float[] firstQ = new float[4_096];
        int delay = 12_345;

        for(int x = 0; x < i.length; x++)
        {
            i[x] = (float)Math.cos(phase[x]);
            q[x] = (float)Math.sin(phase[x]);
        }

        for(int x = 0; x < firstI.length; x++)
        {
            firstI[x] = (float)(0.5 * Math.cos(phase[delay + x] + 1.0));
            firstQ[x] = (float)(0.5 * Math.sin(phase[delay + x] + 1.0));
        }

        //The timestamps put the channel's start 60 ms late
        ComplexSamples joined = SurveyPreTrigger.join(i, q, new ComplexSamples(firstI, firstQ, START), CHANNEL_RATE,
            delay + 3_000);
        assertNotNull(joined);
        assertEquals(0, joined.length() % SurveyPreTrigger.LENGTH_MULTIPLE);
        int skipped = delay + firstI.length - joined.length();
        assertTrue(skipped >= 0 && skipped < SurveyPreTrigger.LENGTH_MULTIPLE);
        assertEquals(START - Math.round((delay - skipped) * 1000.0 / CHANNEL_RATE), joined.timestamp());

        for(int x = 0; x < joined.length(); x++)
        {
            assertEquals(0.5 * Math.cos(phase[skipped + x] + 1.0), joined.i()[x], 1E-3);
            assertEquals(0.5 * Math.sin(phase[skipped + x] + 1.0), joined.q()[x], 1E-3);
        }
    }

    /**
     * Test: a chunk of any length is analyzed: the decoders don't take every buffer length
     */
    @Test
    void analyzesAnyLength() throws Exception
    {
        double[] phase = createPhase(4, 3.0, CHANNEL_RATE);
        Random noise = new Random(4);
        float[] samples = new float[2 * (phase.length - 1)];

        for(int x = 0; x < samples.length / 2; x++)
        {
            samples[2 * x] = (float)(0.1 * Math.cos(phase[x]) + noise.nextGaussian() * 0.002);
            samples[2 * x + 1] = (float)(0.1 * Math.sin(phase[x]) + noise.nextGaussian() * 0.002);
        }

        Path file = mFolder.resolve("RF_" + CENTER + "_20231114_221320.wav");
        WaveWriter writer = new WaveWriter(new AudioFormat(CHANNEL_RATE, 16, 2, true, false), file);
        writer.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
        writer.close();
        assertEquals(AnalysisState.COMPLETE,
            SurveyChunkAnalysis.analyze(file, CENTER, START, null, () -> false).state());
    }

    /**
     * Test: only the last moments are kept, and an onset from before them has no segment
     */
    @Test
    void keepsTheLastMoments()
    {
        SurveyPreTrigger preTrigger = new SurveyPreTrigger(100_000, CENTER);

        for(int x = 0; x < 100; x++)
        {
            preTrigger.receive(new FloatNativeBuffer(new float[10_000], START + x * 50, 100));
        }

        assertEquals(500_000, preTrigger.getPosition());
        assertNull(preTrigger.open(500_000 - 160_000, 250), "Older than kept");
        assertNull(preTrigger.open(500_000, 250), "Not received yet");

        for(long onset: List.of(500_000L - 149_000, 499_999L))
        {
            SurveyPreTrigger.Segment segment = preTrigger.open(onset, 250);
            assertNotNull(segment);
            segment.discard();
        }
    }
}
