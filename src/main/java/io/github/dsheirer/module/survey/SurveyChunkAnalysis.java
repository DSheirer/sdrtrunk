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

import io.github.dsheirer.dsp.fft.ComplexFFT;
import io.github.dsheirer.dsp.fft.ComplexFFTFactory;
import io.github.dsheirer.dsp.window.WindowFactory;
import io.github.dsheirer.dsp.window.WindowType;
import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.SignalAnalyzer;
import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

/**
 * Analyzes a captured chunk of a signal's channel baseband from its file, as fast as the processor allows
 */
public final class SurveyChunkAnalysis
{
    /**
     * Complex samples per buffer given to the analyzer
     */
    private static final int BUFFER_SAMPLES = 4096;
    /**
     * The last buffer is cut to a multiple of this: the decoders' decimation filters don't take other lengths
     */
    private static final int LENGTH_MULTIPLE = 64;

    private SurveyChunkAnalysis()
    {
    }

    /**
     * Farthest channel from the capture's center that is analyzed again when the analysis finds nothing at the center:
     * half a 25 kHz channel, beyond which a channel's signal is mostly outside the capture
     */
    private static final double SHIFT_LIMIT_HZ = 12_500;

    /**
     * Analyzes the chunk at its captured frequency.
     * @param file of the chunk: 16-bit complex samples
     * @param frequency of the signal in Hertz
     * @param start time of the chunk's first sample
     * @param wideband tuner snapshot around the signal, or null
     * @param cancelled tells when to give up
     */
    public static AnalysisSnapshot analyze(Path file, long frequency, long start, WidebandSurvey.Result wideband,
                                           BooleanSupplier cancelled) throws Exception
    {
        return analyzePass(new ChunkSamples(file, false), frequency, 0, 0.0, start, wideband, cancelled);
    }

    /**
     * When the analysis neither finds the signal nor identifies a protocol, the chunk is analyzed
     * again centered on each nearby channel, nearest first, until one identifies a protocol.  The capture is centered on
     * the middle of the activity that the survey saw, which isn't a channel when signals on adjacent channels touch,
     * e.g. a TETRA carrier beside narrowband carriers: then no noise floor shows beside the signals to center on, and the
     * decoders see the signals off center.
     * @param file of the chunk: 16-bit complex samples
     * @param frequency of the signal in Hertz
     * @param searchBandwidth in Hertz, or 0 for the channels within half a 25 kHz channel
     * @param start time of the chunk's first sample, for the sample timestamps
     * @param wideband tuner snapshot around the signal, or null
     * @param cancelled tells when to give up
     * @return the final analysis snapshot: the first that identified a protocol, or else the one at the center
     */
    public static AnalysisSnapshot analyze(Path file, long frequency, double searchBandwidth, long start,
                                           WidebandSurvey.Result wideband, BooleanSupplier cancelled) throws Exception
    {
        return analyze(file, frequency, searchBandwidth, 0.0, start, wideband, cancelled, null);
    }

    /**
     * Analyzes the chunk without measuring a stronger neighboring signal in the same capture
     * @param searchLimit most distance in Hertz from the capture's center to look for the signal, in every pass, or 0
     * for no limit
     * @param previousProtocol recently identified at the frequency, or null
     */
    static AnalysisSnapshot analyze(Path file, long frequency, double searchBandwidth, double searchLimit, long start,
                                    WidebandSurvey.Result wideband, BooleanSupplier cancelled,
                                    String previousProtocol) throws Exception
    {
        ChunkSamples chunk = new ChunkSamples(file);
        chunk.mPreviousProtocol = previousProtocol;
        AnalysisSnapshot centered = analyzePass(chunk, frequency, 0, searchLimit, start, wideband, cancelled);

        if(centered == null || centered.state() != AnalysisState.COMPLETE || SurveyFingerprint.hasSignal(centered) ||
           isIdentified(centered))
        {
            return centered;
        }

        double shiftLimit = searchBandwidth > 0 ? searchBandwidth / 2.0 : SHIFT_LIMIT_HZ;
        List<Long> shifts = getShifts(frequency, searchLimit > 0 ? Math.min(shiftLimit, searchLimit) : shiftLimit);

        if(chunk.mStaged && chunk.mCached && !cancelled.getAsBoolean())
        {
            prioritizeShift(shifts, chunk.mBlocks, chunk.mSampleRate);
        }

        for(long offset: shifts)
        {
            if(cancelled.getAsBoolean())
            {
                break;
            }

            //What's left of the limit on the neighbor's side.  0 is no limit, so it's at least 1.
            double remaining = searchLimit > 0 ? Math.max(1.0, searchLimit - Math.abs(offset)) : 0.0;
            AnalysisSnapshot shifted = analyzePass(chunk, frequency, offset, remaining, start, wideband, cancelled);

            if(shifted != null && shifted.state() == AnalysisState.COMPLETE && isIdentified(shifted))
            {
                return shifted;
            }
        }

        return centered;
    }

    /**
     * Indicates if the analysis identified a protocol
     */
    static boolean isIdentified(AnalysisSnapshot snapshot)
    {
        CandidateResult best = snapshot.getBestProtocol();
        return best != null && best.score() >= SurveyFingerprint.POSSIBLE_SCORE && best.validMessages() > 0;
    }

    /**
     * Offsets from the capture's center of the channels to analyze again, nearest first: the channel raster's channels
     * within half a 25 kHz channel, in steps of at least 5 kHz (6.25 kHz above 300 MHz).  A decoder tolerates a few kHz
     * of offset, so the center's own analysis covers the channels nearer than half a step.
     * @param frequency of the capture's center in Hertz
     */
    static List<Long> getShifts(long frequency)
    {
        return getShifts(frequency, SHIFT_LIMIT_HZ);
    }

    /**
     * Offsets of the channels to analyze again within a limit of the capture's center, nearest first
     * @param frequency of the capture's center in Hertz
     * @param limit of the offsets in Hertz
     */
    static List<Long> getShifts(long frequency, double limit)
    {
        double step = frequency < 300_000_000L ? 5000.0 : 6250.0;
        List<Long> shifts = new ArrayList<>();

        for(long channel = (long)(Math.floor((frequency - limit) / step) * step);
            channel <= frequency + limit; channel += (long)step)
        {
            long offset = channel - frequency;

            if(Math.abs(offset) > step / 2.0 && Math.abs(offset) <= limit)
            {
                shifts.add(offset);
            }
        }

        shifts.sort(Comparator.comparingLong(Math::abs));
        return shifts;
    }

    /**
     * Compare power in the central 5 kHz of each allowed channel. Promote only an isolated winner,
     * retaining nearest-first order for ambiguous neighbors and every remaining fallback.
     */
    static void prioritizeShift(List<Long> shifts, List<float[]> blocks, double rate)
    {
        if(shifts.size() < 2 || blocks.isEmpty() || rate <= 0)
        {
            return;
        }

        int size = 256;
        ComplexFFT fft = ComplexFFTFactory.getComplexFFT(size);
        float[] window = WindowFactory.getWindow(WindowType.HANN, size);
        float[] i = new float[size];
        float[] q = new float[size];
        double[] power = new double[size];

        //Sample at most 32 frames spread across the recording, leaving cached IQ untouched.
        for(int block = 0; block < blocks.size(); block += (blocks.size() + 31) / 32)
        {
            float[] iq = blocks.get(block);

            if(iq.length < size * 2)
            {
                continue;
            }

            for(int x = 0; x < size; x++)
            {
                i[x] = iq[2 * x] * window[x];
                q[x] = iq[2 * x + 1] * window[x];
            }

            fft.forward(i, q);

            for(int x = 0; x < size; x++)
            {
                power[x] += i[x] * i[x] + q[x] * q[x];
            }
        }

        double best = 0;
        double second = 0;
        int winner = 0;

        for(int index = 0; index < shifts.size(); index++)
        {
            long offset = shifts.get(index);
            double sum = 0;

            for(int bin = -size / 2; bin < size / 2; bin++)
            {
                if(Math.abs(bin * rate / size - offset) < 2500)
                {
                    sum += power[Math.floorMod(bin, size)];
                }
            }

            if(sum > best)
            {
                second = best;
                best = sum;
                winner = index;
            }
            else
            {
                second = Math.max(second, sum);
            }
        }

        if(winner > 0 && best > 4 * second)
        {
            shifts.add(0, shifts.remove(winner));
        }
    }

    /**
     * Retains converted IQ for shifted passes on short recordings. Publish the cache only at EOF,
     * so cancellation or decoder failure never leaves a partial recording available for replay.
     */
    static class ChunkSamples implements AutoCloseable
    {
        //Four MiB per analysis covers ten seconds of complex floats at 50 ksps.
        private static final int MAX_FRAMES = 4 * 1024 * 1024 / (2 * Float.BYTES);
        private final Path mFile;
        private final boolean mStaged = Boolean.getBoolean("sdrtrunk.survey.staged");
        private String mPreviousProtocol;
        private final boolean mAllowReplay;
        private final byte[] mBuffer = new byte[BUFFER_SAMPLES * SurveyChannelCapture.BYTES_PER_SAMPLE];
        private final List<float[]> mBlocks = new ArrayList<>();
        private AudioInputStream mAudio;
        private double mSampleRate;
        private boolean mCached;
        private boolean mCacheable;
        private int mIndex;

        ChunkSamples(Path file)
        {
            this(file, true);
        }

        private ChunkSamples(Path file, boolean allowReplay)
        {
            mFile = file;
            mAllowReplay = allowReplay;
        }

        ChunkSamples open() throws IOException, UnsupportedAudioFileException
        {
            mIndex = 0;

            if(!mCached)
            {
                mBlocks.clear();
                mAudio = AudioSystem.getAudioInputStream(mFile.toFile());
                mSampleRate = mAudio.getFormat().getSampleRate();
                long frames = mAudio.getFrameLength();
                mCacheable = mAllowReplay && frames >= 0 && frames <= MAX_FRAMES &&
                    mAudio.getFormat().getFrameSize() == SurveyChannelCapture.BYTES_PER_SAMPLE;
            }

            return this;
        }

        @Override
        public void close() throws IOException
        {
            if(mAudio != null)
            {
                mAudio.close();
                mAudio = null;
            }
        }

        float[] next() throws IOException
        {
            if(mCached)
            {
                return mIndex < mBlocks.size() ? mBlocks.get(mIndex++) : null;
            }

            int frames = mAudio.readNBytes(mBuffer, 0, mBuffer.length) / SurveyChannelCapture.BYTES_PER_SAMPLE;

            if(frames == 0)
            {
                mCached = mCacheable;
                return null;
            }

            float[] block = ConversionUtils.convertFromSigned16BitSamples(ByteBuffer.wrap(mBuffer, 0,
                frames * SurveyChannelCapture.BYTES_PER_SAMPLE).slice());

            if(mCacheable)
            {
                mBlocks.add(block);
            }

            return block;
        }
    }

    /**
     * Analyzes the chunk centered at an offset from the capture's center
     * @param offset of the analyzed center from the capture's center, in Hertz
     * @param searchLimit most distance in Hertz from the analyzed center to look for the signal, or 0 for no limit
     */
    private static AnalysisSnapshot analyzePass(ChunkSamples chunk, long frequency, long offset, double searchLimit,
                                            long start, WidebandSurvey.Result wideband, BooleanSupplier cancelled)
        throws Exception
    {
        try(ChunkSamples samplesIn = chunk.open())
        {
            double sampleRate = samplesIn.mSampleRate;
            SignalAnalyzer analyzer = new SignalAnalyzer(sampleRate,
                sampleRate * LiveSignalAnalysis.USABLE_BANDWIDTH_SHARE, searchLimit, chunk.mStaged,
                SignalAnalyzer.SnapshotMode.FINAL_ONLY);

            if(offset == 0)
            {
                analyzer.setPreviousProtocol(chunk.mPreviousProtocol);
            }

            analyzer.setFrequency(frequency + offset);
            //Mixes the analyzed center down to zero
            double radians = -2.0 * Math.PI * offset / sampleRate;
            double stepI = Math.cos(radians);
            double stepQ = Math.sin(radians);
            double phasorI = 1.0;
            double phasorQ = 0.0;

            if(wideband != null)
            {
                analyzer.setWideband(wideband);
            }

            long samples = 0;

            while(!cancelled.getAsBoolean() && analyzer.getState() != AnalysisState.ERROR)
            {
                float[] interleaved = samplesIn.next();

                if(interleaved == null)
                {
                    break;
                }

                int frames = interleaved.length / 2;
                frames -= frames % LENGTH_MULTIPLE;

                if(frames == 0)
                {
                    break;
                }

                float[] i = new float[frames];
                float[] q = new float[frames];

                for(int x = 0; x < frames; x++)
                {
                    double inI = interleaved[2 * x];
                    double inQ = interleaved[2 * x + 1];

                    if(offset == 0)
                    {
                        i[x] = (float)inI;
                        q[x] = (float)inQ;
                    }
                    else
                    {
                        i[x] = (float)(inI * phasorI - inQ * phasorQ);
                        q[x] = (float)(inI * phasorQ + inQ * phasorI);
                        double nextI = phasorI * stepI - phasorQ * stepQ;
                        phasorQ = phasorI * stepQ + phasorQ * stepI;
                        phasorI = nextI;
                    }
                }

                if(offset != 0)
                {
                    //Keeps the phasor's magnitude at 1 against rounding
                    double magnitude = Math.sqrt(phasorI * phasorI + phasorQ * phasorQ);
                    phasorI /= magnitude;
                    phasorQ /= magnitude;
                }

                analyzer.receive(new ComplexSamples(i, q, start + Math.round(samples * 1000.0 / sampleRate)));
                samples += frames;
            }

            analyzer.complete();
            return analyzer.getSnapshot();
        }
    }
}
