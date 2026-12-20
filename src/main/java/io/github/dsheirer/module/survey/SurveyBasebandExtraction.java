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

import io.github.dsheirer.dsp.filter.resample.RealResampler;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.channel.TunerChannelSource;
import io.github.dsheirer.source.tuner.recording.RecordingTuner;
import io.github.dsheirer.source.wave.ReplayGate;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Extracts a signal's channel from a tuner's sample stream to a baseband recording: 16-bit complex samples at
 * exactly 50 kHz, in a wave file in the survey's baseband folder.  The tuner's channelizer delivers the channel at a
 * rate of at least 50 kHz that depends on the tuner's rate, so the channel is resampled to 50 kHz.
 *
 * The file is named like sdrtrunk's channel baseband recordings, yyyyMMdd_HHmmss_FREQUENCY_extract_baseband.wav, so a
 * survey of a recording and the recording tuner can read it.
 *
 * start() and stop() can be called from any thread; the samples are processed on the channel's thread.
 */
public class SurveyBasebandExtraction
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyBasebandExtraction.class);
    /**
     * Sample rate of the extracted recording
     */
    public static final double SAMPLE_RATE = 50_000.0;
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    private static final int RESAMPLER_BUFFER = 1 << 18;
    private static final int RESAMPLER_OUTPUT_LENGTH = 2500;
    //A recording's extraction waits this long, once the replay ends, for the channel to process its queued samples
    private static final long DRAIN_QUIET_MILLIS = 500;
    private static final long DRAIN_MAXIMUM_MILLIS = 10_000;
    //How often a windowed extraction checks whether its window is written
    private static final long WINDOW_POLL_MILLIS = 50;

    private final Tuner mTuner;
    private final long mFrequency;
    private final Path mFile;
    private final Deque<float[]> mResampledI = new ArrayDeque<>();
    private final Deque<float[]> mResampledQ = new ArrayDeque<>();
    private TunerChannelSource mSource;
    private WaveWriter mWriter;
    private RealResampler mResamplerI;
    private RealResampler mResamplerQ;
    private double mChannelRate;
    private long mChannelSamples;
    //Output samples produced, written or not, and written to the file
    private long mOutputSamples;
    private long mWrittenSamples;
    //Window of the output that is written, in output samples: from the skip, for the limit when it's above 0
    private long mSkipSamples;
    private long mLimitSamples;
    private volatile boolean mWindowComplete;
    private volatile long mReceivedSamples;
    private boolean mEnded;
    private String mError;

    /**
     * Result of an extraction
     * @param file written, or null when nothing was written
     * @param durationMillis of the recording
     * @param error that stopped the extraction, or null
     */
    public record Result(Path file, long durationMillis, String error)
    {
    }

    /**
     * Constructs an instance
     * @param tuner to extract the channel from
     * @param frequency of the channel in Hertz
     * @param file to write
     */
    public SurveyBasebandExtraction(Tuner tuner, long frequency, Path file)
    {
        mTuner = tuner;
        mFrequency = frequency;
        mFile = file;
    }

    /**
     * File for an extraction in the survey's baseband folder, with a number added when a file of that name exists
     * @param surveyFolder of the survey
     * @param frequency of the channel in Hertz
     * @param start time of the first sample, in milliseconds since the epoch
     */
    public static Path getFile(Path surveyFolder, long frequency, long start)
    {
        Path folder = surveyFolder.resolve(SurveyChannelCapture.FOLDER);
        String time = LocalDateTime.ofInstant(Instant.ofEpochMilli(start), ZoneId.systemDefault()).format(FILE_TIME);
        Path file = folder.resolve(time + "_" + frequency + "_extract_baseband.wav");

        for(int x = 2; Files.exists(file); x++)
        {
            file = folder.resolve(time + "_" + frequency + "_extract_" + x + "_baseband.wav");
        }

        return file;
    }

    /**
     * Frequency of the channel in Hertz
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * File being written
     */
    public Path getFile()
    {
        return mFile;
    }

    /**
     * Obtains the channel from the tuner and starts writing it
     * @return null when started, or why it couldn't start
     */
    public String start()
    {
        TunerChannelSource source;

        try
        {
            Files.createDirectories(mFile.getParent());
            source = mTuner.getChannelSourceManager().getSource(new TunerChannel(mFrequency,
                LiveSignalAnalysis.CHANNEL_BANDWIDTH), LiveSignalAnalysis.CHANNEL_SPECIFICATION,
                "sdrtrunk survey extraction");
        }
        catch(Exception e)
        {
            mLog.error("Unable to start the baseband extraction at " + mFrequency, e);
            return e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
        }

        if(source == null)
        {
            return "The tuner has no channel available at this frequency";
        }

        synchronized(this)
        {
            try
            {
                mWriter = new WaveWriter(new AudioFormat((float)SAMPLE_RATE, 16, 2, true, false), mFile);
            }
            catch(IOException e)
            {
                mLog.error("Unable to create the baseband extraction " + mFile, e);
                source.stop();
                return e.getMessage();
            }

            mSource = source;
            mChannelRate = source.getSampleRate();

            if(mChannelRate != SAMPLE_RATE)
            {
                mResamplerI = new RealResampler(mChannelRate, SAMPLE_RATE, RESAMPLER_BUFFER, RESAMPLER_OUTPUT_LENGTH);
                mResamplerQ = new RealResampler(mChannelRate, SAMPLE_RATE, RESAMPLER_BUFFER, RESAMPLER_OUTPUT_LENGTH);
                mResamplerI.setListener(mResampledI::addLast);
                mResamplerQ.setListener(mResampledQ::addLast);
            }
        }

        source.setListener(this::receive);
        source.start();
        return null;
    }

    /**
     * Writes only a window of the channel: the samples from a time after the extraction starts, for a duration.
     * Call before start().
     * @param skipMillis of the channel left out at the start
     * @param maxMillis of the channel written after the skipped part, or 0 for all of the rest
     */
    public synchronized void setWindow(long skipMillis, long maxMillis)
    {
        mSkipSamples = Math.max(0, Math.round(skipMillis * SAMPLE_RATE / 1000.0));
        mLimitSamples = Math.max(0, Math.round(maxMillis * SAMPLE_RATE / 1000.0));
    }

    /**
     * Indicates that the window set by setWindow() with a duration is written
     */
    public boolean isWindowComplete()
    {
        return mWindowComplete;
    }

    /**
     * Channel samples received so far
     */
    public long getReceivedSamples()
    {
        return mReceivedSamples;
    }

    /**
     * Processes channel samples on the channel's thread
     */
    private synchronized void receive(ComplexSamples samples)
    {
        if(mEnded || mWriter == null)
        {
            return;
        }

        mChannelSamples += samples.i().length;
        mReceivedSamples = mChannelSamples;

        if(mResamplerI == null)
        {
            write(samples.i(), samples.q());
            return;
        }

        mResamplerI.resample(samples.i());
        mResamplerQ.resample(samples.q());
        writeResampled();
    }

    /**
     * Writes the resampled I and Q buffers in pairs.  The two resamplers get the same input lengths, so they produce
     * their buffers in step.  The samples past the resampled length, the zero padding of the last buffers, are left
     * out.  Called while synchronized.
     */
    private void writeResampled()
    {
        long expected = Math.round(mChannelSamples * SAMPLE_RATE / mChannelRate);

        while(!mResampledI.isEmpty() && !mResampledQ.isEmpty())
        {
            float[] i = mResampledI.removeFirst();
            float[] q = mResampledQ.removeFirst();
            int length = (int)Math.max(0, Math.min(i.length, expected - mOutputSamples));

            if(length > 0)
            {
                write(length < i.length ? Arrays.copyOf(i, length) : i, length < q.length ? Arrays.copyOf(q, length) : q);
            }
        }
    }

    /**
     * Writes the part of the output samples inside the window to the file.  Called while synchronized.
     */
    private void write(float[] i, float[] q)
    {
        long position = mOutputSamples;
        mOutputSamples += i.length;
        int from = (int)Math.min(i.length, Math.max(0, mSkipSamples - position));
        int to = i.length;

        if(mLimitSamples > 0)
        {
            long end = mSkipSamples + mLimitSamples;
            to = (int)Math.max(from, Math.min(i.length, end - position));

            if(mOutputSamples >= end)
            {
                mWindowComplete = true;
            }
        }

        if(to <= from)
        {
            return;
        }

        if(from > 0 || to < i.length)
        {
            i = Arrays.copyOfRange(i, from, to);
            q = Arrays.copyOfRange(q, from, to);
        }

        try
        {
            mWriter.writeData(ConversionUtils.convertToSigned16BitSamples(new ComplexSamples(i, q, 0)));
            mWrittenSamples += i.length;
        }
        catch(IOException e)
        {
            mLog.error("Unable to write the baseband extraction " + mFile, e);
            mError = e.getMessage();
            mEnded = true;
        }
    }

    /**
     * Stops the extraction, releases the channel and closes the file
     * @return result of the extraction
     */
    public Result stop()
    {
        TunerChannelSource source;

        synchronized(this)
        {
            source = mSource;
            mSource = null;
        }

        if(source != null)
        {
            source.setListener(null);
            source.stop();
        }

        synchronized(this)
        {
            if(mWriter == null)
            {
                return new Result(null, 0, mError != null ? mError : "Not started");
            }

            if(!mEnded && mResamplerI != null)
            {
                mResamplerI.flush();
                mResamplerQ.flush();
                writeResampled();
            }

            mEnded = true;

            try
            {
                mWriter.close();
            }
            catch(IOException e)
            {
                mLog.error("Unable to close the baseband extraction " + mFile, e);

                if(mError == null)
                {
                    mError = e.getMessage();
                }
            }

            mWriter = null;
            return new Result(mFile, Math.round(mWrittenSamples * 1000.0 / SAMPLE_RATE), mError);
        }
    }

    /**
     * Extracts the channel from the whole recording, replayed once as fast as the extraction keeps up: the replay
     * waits for the channel rather than dropping samples.  Blocks until the recording is extracted.
     * @param tuner for the recording, not started
     * @param frequency of the channel in Hertz
     * @param file to write
     * @return result of the extraction
     */
    public static Result extractRecording(RecordingTuner tuner, long frequency, Path file) throws InterruptedException
    {
        return extractRecording(tuner, frequency, file, 0, 0);
    }

    /**
     * Extracts a window of the channel from the recording, as extractRecording(tuner, frequency, file) does, stopping
     * the replay once the window is written.  The replay still runs through the skipped part, as fast as it can.
     * @param tuner for the recording, not started
     * @param frequency of the channel in Hertz
     * @param file to write
     * @param skipMillis of the recording left out at its start
     * @param maxMillis of the recording written after the skipped part, or 0 for the rest of the recording
     * @return result of the extraction: a window that runs past the recording's end is cut short
     */
    public static Result extractRecording(RecordingTuner tuner, long frequency, Path file, long skipMillis,
                                          long maxMillis) throws InterruptedException
    {
        CountDownLatch attached = new CountDownLatch(1);
        CountDownLatch ended = new CountDownLatch(1);

        //The replay reads nothing until the channel is attached, then reads freely: it waits for its consumers
        ReplayGate gate = framesSent -> {
            attached.await();
            return Long.MAX_VALUE;
        };

        tuner.getTunerController().setFastPlayOnce(ended::countDown, gate, 0);
        SurveyBasebandExtraction extraction = new SurveyBasebandExtraction(tuner, frequency, file);
        extraction.setWindow(skipMillis, maxMillis);

        try
        {
            tuner.start();

            if(tuner.getTunerController().getSampleRate() <= 0)
            {
                return new Result(null, 0, "Unable to read the recording");
            }

            String error = extraction.start();

            if(error != null)
            {
                return new Result(null, 0, error);
            }

            attached.countDown();

            //Until the replay ends, or the window is written
            while(!ended.await(WINDOW_POLL_MILLIS, TimeUnit.MILLISECONDS))
            {
                if(extraction.isWindowComplete())
                {
                    return extraction.stop();
                }
            }

            //Let the channel process the samples still queued: wait until it receives none for a moment
            long last = -1;
            long deadline = System.currentTimeMillis() + DRAIN_MAXIMUM_MILLIS;

            while(System.currentTimeMillis() < deadline && !extraction.isWindowComplete())
            {
                long received = extraction.getReceivedSamples();

                if(received == last)
                {
                    break;
                }

                last = received;
                TimeUnit.MILLISECONDS.sleep(DRAIN_QUIET_MILLIS);
            }

            return extraction.stop();
        }
        catch(Exception e)
        {
            if(e instanceof InterruptedException ie)
            {
                extraction.stop();
                throw ie;
            }

            mLog.error("Error extracting baseband from the recording at " + frequency, e);
            Result result = extraction.stop();
            return new Result(result.file(), result.durationMillis(), e.getMessage());
        }
        finally
        {
            attached.countDown();

            try
            {
                tuner.stop();
            }
            catch(Exception e)
            {
                mLog.debug("Error stopping the extraction's recording tuner", e);
            }
        }
    }
}
