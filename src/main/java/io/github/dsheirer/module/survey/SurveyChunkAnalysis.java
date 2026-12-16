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

import io.github.dsheirer.module.analyze.AnalysisSnapshot;
import io.github.dsheirer.module.analyze.AnalysisState;
import io.github.dsheirer.module.analyze.CandidateResult;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.SignalAnalyzer;
import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * Analyzes a captured chunk of a signal's channel baseband from its file, as fast as the processor allows
 */
public final class SurveyChunkAnalysis
{
    /**
     * Complex samples per buffer given to the analyzer
     */
    private static final int BUFFER_SAMPLES = 4096;

    private SurveyChunkAnalysis()
    {
    }

    /**
     * Farthest channel from the capture's center that is analyzed again when the analysis finds nothing at the center:
     * half a 25 kHz channel, beyond which a channel's signal is mostly outside the capture
     */
    private static final double SHIFT_LIMIT_HZ = 12_500;

    /**
     * Analyzes the chunk.  When the analysis neither finds the signal nor identifies a protocol, the chunk is analyzed
     * again centered on each nearby channel, nearest first, until one identifies a protocol.  The capture is centered on
     * the middle of the activity that the survey saw, which isn't a channel when signals on adjacent channels touch,
     * e.g. a TETRA carrier beside narrowband carriers: then no noise floor shows beside the signals to center on, and the
     * decoders see the signals off center.
     * @param file of the chunk: 16-bit complex samples
     * @param frequency of the signal in Hertz
     * @param start time of the chunk's first sample, for the sample timestamps
     * @param wideband tuner snapshot around the signal, or null
     * @param cancelled tells when to give up
     * @return the final analysis snapshot: the first that identified a protocol, or else the one at the center
     */
    public static AnalysisSnapshot analyze(Path file, long frequency, long start, WidebandSurvey.Result wideband,
                                           BooleanSupplier cancelled) throws Exception
    {
        return analyze(file, frequency, 0, start, wideband, cancelled);
    }

    /**
     * Analyzes the chunk, as analyze(file, frequency, start, wideband, cancelled) does, analyzing it again only on the
     * channels within a width around the capture's center, e.g. the gap between identified signals beside it
     * @param searchBandwidth in Hertz, or 0 for the channels within half a 25 kHz channel
     */
    public static AnalysisSnapshot analyze(Path file, long frequency, double searchBandwidth, long start,
                                           WidebandSurvey.Result wideband, BooleanSupplier cancelled) throws Exception
    {
        AnalysisSnapshot centered = analyze(file, frequency, 0, start, wideband, cancelled);

        if(centered == null || centered.state() != AnalysisState.COMPLETE || SurveyFingerprint.hasSignal(centered) ||
           isIdentified(centered))
        {
            return centered;
        }

        for(long offset: getShifts(frequency, searchBandwidth > 0 ? searchBandwidth / 2.0 : SHIFT_LIMIT_HZ))
        {
            if(cancelled.getAsBoolean())
            {
                break;
            }

            AnalysisSnapshot shifted = analyze(file, frequency, offset, start, wideband, cancelled);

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
    private static boolean isIdentified(AnalysisSnapshot snapshot)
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
     * Analyzes the chunk centered at an offset from the capture's center
     * @param offset of the analyzed center from the capture's center, in Hertz
     */
    private static AnalysisSnapshot analyze(Path file, long frequency, long offset, long start,
                                            WidebandSurvey.Result wideband, BooleanSupplier cancelled) throws Exception
    {
        try(InputStream in = new BufferedInputStream(Files.newInputStream(file));
            AudioInputStream audio = AudioSystem.getAudioInputStream(in))
        {
            double sampleRate = audio.getFormat().getSampleRate();
            SignalAnalyzer analyzer = new SignalAnalyzer(sampleRate,
                sampleRate * LiveSignalAnalysis.USABLE_BANDWIDTH_SHARE);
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

            byte[] buffer = new byte[BUFFER_SAMPLES * SurveyChannelCapture.BYTES_PER_SAMPLE];
            long samples = 0;

            while(!cancelled.getAsBoolean() && analyzer.getState() != AnalysisState.ERROR)
            {
                int read = audio.readNBytes(buffer, 0, buffer.length);
                int frames = read / SurveyChannelCapture.BYTES_PER_SAMPLE;

                if(frames == 0)
                {
                    break;
                }

                float[] interleaved = ConversionUtils.convertFromSigned16BitSamples(
                    java.nio.ByteBuffer.wrap(buffer, 0, frames * SurveyChannelCapture.BYTES_PER_SAMPLE).slice());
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
