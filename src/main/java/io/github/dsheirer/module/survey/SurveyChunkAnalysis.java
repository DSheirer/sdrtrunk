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
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.SignalAnalyzer;
import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.BufferedInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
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
     * Analyzes the chunk
     * @param file of the chunk: 16-bit complex samples
     * @param frequency of the signal in Hertz
     * @param start time of the chunk's first sample, for the sample timestamps
     * @param wideband tuner snapshot around the signal, or null
     * @param cancelled tells when to give up
     * @return the final analysis snapshot
     */
    public static AnalysisSnapshot analyze(Path file, long frequency, long start, WidebandSurvey.Result wideband,
                                           BooleanSupplier cancelled) throws Exception
    {
        try(InputStream in = new BufferedInputStream(Files.newInputStream(file));
            AudioInputStream audio = AudioSystem.getAudioInputStream(in))
        {
            double sampleRate = audio.getFormat().getSampleRate();
            SignalAnalyzer analyzer = new SignalAnalyzer(sampleRate,
                sampleRate * LiveSignalAnalysis.USABLE_BANDWIDTH_SHARE);
            analyzer.setFrequency(frequency);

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
                    i[x] = interleaved[2 * x];
                    q[x] = interleaved[2 * x + 1];
                }

                analyzer.receive(new ComplexSamples(i, q, start + Math.round(samples * 1000.0 / sampleRate)));
                samples += frames;
            }

            analyzer.complete();
            return analyzer.getSnapshot();
        }
    }
}
