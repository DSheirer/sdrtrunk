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

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.module.analyze.LiveSignalAnalysis;
import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.record.wave.WaveWriter;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.tuner.Tuner;
import io.github.dsheirer.source.tuner.TunerController;
import io.github.dsheirer.source.tuner.channel.TunerChannel;
import io.github.dsheirer.source.tuner.channel.TunerChannelSource;
import io.github.dsheirer.util.ThreadPool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Captures a signal's channel baseband to disk while the signal is on the air, so that the survey analyzes every
 * transmission it detects, however short, from the files instead of a live time slice.  The channel is the same
 * unfiltered 50 kHz channel that the signal analyzer uses.
 *
 * Only on-air samples are written, and the transmissions follow each other in a chunk file until the chunk holds the
 * chunk length of signal.  The last second before the signal is reported on the air is kept in memory and written
 * first, so that the detection delay doesn't cut the start of each transmission.  The transmission that started the
 * capture began before the capture's channel did: its start comes from the tuner samples that the survey keeps, see
 * {@link SurveyPreTrigger}.  A tuner snapshot around the signal is measured when the capture starts, for the analysis of signals wider than the channel.
 */
public class SurveyChannelCapture
{
    private static final Logger mLog = LoggerFactory.getLogger(SurveyChannelCapture.class);
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");
    /**
     * Folder in the survey folder that holds the baseband recordings
     */
    public static final String FOLDER = "baseband";
    /**
     * Bytes per complex sample: 16-bit I and Q
     */
    public static final int BYTES_PER_SAMPLE = 4;
    private static final int WAVE_HEADER_BYTES = 44;
    /**
     * Samples kept in memory while the signal is off the air, to cover the delay of detecting it
     */
    private static final long LEAD_IN_MILLIS = 1000;

    private final Tuner mTuner;
    private final long mFrequency;
    private final Path mSurveyFolder;
    private final long mTimeOffset;
    private final long mChunkMillis;
    private final Deque<ComplexSamples> mLeadIn = new ArrayDeque<>();
    private final List<Chunk> mChunks = new ArrayList<>();
    private TunerChannelSource mSource;
    private double mSampleRate;
    private int mLeadInSamples;
    private volatile boolean mOnAir;
    //Time of the last look that found the signal active: samples up to it are written, and later samples wait for the
    //next look.  By the samples' time, since the channel can be behind the survey, e.g. in a fast replay.
    private volatile long mActiveUntil;
    //Start of the transmission that started the capture, until it's joined to the channel's samples
    private volatile SurveyPreTrigger.Segment mPreTrigger;
    private boolean mEnded;
    private WaveWriter mWriter;
    private Path mFile;
    private long mChunkStart;
    private long mChunkSamples;
    private long mPendingBytes;
    private WidebandSurvey mWideband;
    private WidebandSurvey mShared;
    private long mWidebandOffset;
    private WidebandSurvey.Result mWidebandResult;
    private Listener<INativeBuffer> mWidebandListener;

    /**
     * A finished chunk file
     * @param file of the chunk
     * @param start time of its first sample, in milliseconds since the epoch
     * @param durationMillis of signal in the chunk
     * @param bytes of the file
     * @param sampleRate of the chunk
     */
    public record Chunk(Path file, long start, long durationMillis, long bytes, double sampleRate)
    {
    }

    /**
     * Constructs an instance
     * @param tuner reserved by the survey
     * @param frequency of the signal in Hertz
     * @param surveyFolder that holds the baseband folder
     * @param timeOffset added to the samples' time for the chunk times, e.g. to give a recording replayed in real time
     * its own time
     * @param chunkMillis of signal in each chunk
     */
    public SurveyChannelCapture(Tuner tuner, long frequency, Path surveyFolder, long timeOffset, long chunkMillis)
    {
        mTuner = tuner;
        mFrequency = frequency;
        mSurveyFolder = surveyFolder;
        mTimeOffset = timeOffset;
        mChunkMillis = chunkMillis;
    }

    /**
     * Frequency of the captured signal, in Hertz
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * Expected size of a chunk of the duration, in bytes
     */
    public static long estimateBytes(long durationMillis)
    {
        return Math.round(LiveSignalAnalysis.CHANNEL_SPECIFICATION.getMinimumSampleRate() * BYTES_PER_SAMPLE *
            durationMillis / 1000.0) + WAVE_HEADER_BYTES;
    }

    /**
     * Obtains the channel and starts capturing
     * @return true if capturing
     */
    public boolean start()
    {
        return start(null);
    }

    boolean start(SurveyWideband shared)
    {
        return start(shared, null);
    }

    /**
     * Obtains the channel and starts capturing
     * @param shared wideband measurement, or null to measure for this capture
     * @param preTrigger tuner samples from the start of the signal's transmission, or null
     * @return true if capturing
     */
    boolean start(SurveyWideband shared, SurveyPreTrigger.Segment preTrigger)
    {
        TunerChannelSource source;

        try
        {
            source = mTuner.getChannelSourceManager().getSource(new TunerChannel(mFrequency,
                LiveSignalAnalysis.CHANNEL_BANDWIDTH), LiveSignalAnalysis.CHANNEL_SPECIFICATION,
                "sdrtrunk survey capture");
            Files.createDirectories(mSurveyFolder.resolve(FOLDER));
        }
        catch(Exception e)
        {
            mLog.error("Unable to start the survey capture at " + mFrequency, e);
            return false;
        }

        if(source == null)
        {
            return false;
        }

        synchronized(this)
        {
            mSource = source;
            mSampleRate = source.getSampleRate();
            mPreTrigger = preTrigger;
        }

        if(shared == null)
        {
            startWideband();
        }
        else
        {
            mShared = shared.request();
            mWidebandOffset = mFrequency - shared.center();
        }

        source.setListener(this::receive);
        source.start();
        return true;
    }

    /**
     * Tells the capture whether the signal was on the air since the survey's last look
     * @param onAir true when it was active
     * @param time of the look, by the clock of the samples' timestamps
     */
    public void setOnAir(boolean onAir, long time)
    {
        if(onAir)
        {
            mActiveUntil = time;
        }

        mOnAir = onAir;
    }

    /**
     * Chunks finished since the last call
     */
    public synchronized List<Chunk> takeChunks()
    {
        List<Chunk> chunks = new ArrayList<>(mChunks);
        mChunks.clear();
        return chunks;
    }

    /**
     * Bytes written to the chunk being captured
     */
    public synchronized long getPendingBytes()
    {
        return mPendingBytes;
    }

    /**
     * Tuner snapshot around the signal, or null when not measured
     */
    public synchronized WidebandSurvey.Result getWideband()
    {
        if(mShared != null && mShared.isComplete())
        {
            mWidebandResult = mShared.measure(mWidebandOffset);
            mShared = null;
        }

        return mWidebandResult;
    }

    /**
     * Processes channel samples on the channel's thread
     */
    private void receive(ComplexSamples samples)
    {
        SurveyPreTrigger.Segment preTrigger = mPreTrigger;

        if(preTrigger != null)
        {
            samples = join(preTrigger, samples);

            if(samples == null)
            {
                return;
            }
        }

        synchronized(this)
        {
            if(mEnded)
            {
                return;
            }

            mLeadIn.addLast(samples);
            mLeadInSamples += samples.i().length;
            writeLeadIn(false);

            //While the signal is off the air, keep the last moments before it's reported on the air
            while(!mOnAir && mLeadIn.size() > 1 && mLeadInSamples - mLeadIn.peekFirst().i().length >=
                mSampleRate * LEAD_IN_MILLIS / 1000.0)
            {
                mLeadInSamples -= mLeadIn.removeFirst().i().length;
            }
        }
    }

    /**
     * Writes the waiting samples up to the last look that found the signal active.  Called while synchronized.
     * @param all true to write every waiting sample
     */
    private void writeLeadIn(boolean all)
    {
        while(!mEnded && !mLeadIn.isEmpty() && (all || getTime(mLeadIn.peekFirst()) <= mActiveUntil))
        {
            ComplexSamples samples = mLeadIn.removeFirst();
            mLeadInSamples -= samples.i().length;
            write(samples);

            if(mChunkSamples >= mSampleRate * mChunkMillis / 1000.0)
            {
                closeChunk();
            }
        }
    }

    private static long getTime(ComplexSamples samples)
    {
        return samples.timestamp() > 0 ? samples.timestamp() : System.currentTimeMillis();
    }

    /**
     * Collects the channel's first samples, until there are enough to join them to the start of the transmission.
     * Channel thread.
     * @return the samples from the start of the transmission on, or the samples collected when they can't be joined, or
     * null until enough samples are collected
     */
    private ComplexSamples join(SurveyPreTrigger.Segment preTrigger, ComplexSamples samples)
    {
        ComplexSamples first;

        synchronized(this)
        {
            if(mEnded)
            {
                return null;
            }

            mLeadIn.addLast(samples);
            mLeadInSamples += samples.i().length;

            if(mLeadInSamples < mSampleRate * SurveyPreTrigger.JOIN_MILLIS / 1000.0)
            {
                return null;
            }

            first = merge(mLeadIn, mLeadInSamples);
            mLeadIn.clear();
            mLeadInSamples = 0;
        }

        ComplexSamples joined = null;

        try
        {
            //Not while synchronized: it takes a moment, and the survey looks at the capture meanwhile
            joined = preTrigger.join(mFrequency, first, mSampleRate);
        }
        catch(Exception e)
        {
            mLog.error("Error extracting the start of the signal at " + mFrequency, e);
        }

        mPreTrigger = null;

        if(joined == null)
        {
            mLog.debug("The start of the signal at " + mFrequency + " doesn't match its channel - left out");
            return first;
        }

        return joined;
    }

    private static ComplexSamples merge(Deque<ComplexSamples> buffers, int length)
    {
        float[] i = new float[length];
        float[] q = new float[length];
        int position = 0;

        for(ComplexSamples samples: buffers)
        {
            System.arraycopy(samples.i(), 0, i, position, samples.i().length);
            System.arraycopy(samples.q(), 0, q, position, samples.q().length);
            position += samples.i().length;
        }

        return new ComplexSamples(i, q, buffers.peekFirst().timestamp());
    }

    /**
     * Writes samples to the chunk, opening one as needed.  Called while synchronized.
     */
    private void write(ComplexSamples samples)
    {
        try
        {
            if(mWriter == null)
            {
                //The samples' time: a recording replayed as fast as possible is ahead of the clock
                mChunkStart = getTime(samples) + mTimeOffset;
                mFile = getChunkFile(mSurveyFolder.resolve(FOLDER), mFrequency, mChunkStart);
                mWriter = new WaveWriter(new AudioFormat((float)mSampleRate, 16, 2, true, false), mFile);
                mChunkSamples = 0;
                mPendingBytes = WAVE_HEADER_BYTES;
            }

            mWriter.writeData(ConversionUtils.convertToSigned16BitSamples(samples));
            mChunkSamples += samples.i().length;
            mPendingBytes += (long)samples.i().length * BYTES_PER_SAMPLE;
        }
        catch(IOException e)
        {
            mLog.error("Unable to write the survey capture at " + mFrequency + " - stopping it", e);
            mEnded = true;
            abandonChunk();
        }
    }

    /**
     * File for a chunk: RF_frequency_date_time.wav, with a number added when a file of that name exists, e.g. a chunk
     * that starts in the same second as the last one
     * @param folder for the chunk
     * @param frequency of the signal in Hertz
     * @param start time of the chunk, in milliseconds since the epoch
     */
    static Path getChunkFile(Path folder, long frequency, long start)
    {
        String base = "RF_" + frequency + "_" +
            LocalDateTime.ofInstant(Instant.ofEpochMilli(start), ZoneId.systemDefault()).format(FILE_TIME);
        Path file = folder.resolve(base + ".wav");

        for(int x = 2; Files.exists(file); x++)
        {
            file = folder.resolve(base + "_" + x + ".wav");
        }

        return file;
    }

    /**
     * Closes the chunk being written and adds it to the finished chunks.  Called while synchronized.
     */
    private void closeChunk()
    {
        if(mWriter == null)
        {
            return;
        }

        try
        {
            mWriter.close();
            mChunks.add(new Chunk(mFile, mChunkStart, Math.round(mChunkSamples / mSampleRate * 1000.0),
                mPendingBytes, mSampleRate));
        }
        catch(IOException e)
        {
            mLog.error("Unable to close the survey capture " + mFile, e);
        }

        mWriter = null;
        mFile = null;
        mPendingBytes = 0;
    }

    /**
     * Closes and deletes the chunk being written.  Called while synchronized.
     */
    private void abandonChunk()
    {
        if(mWriter != null)
        {
            try
            {
                mWriter.close();
                Files.deleteIfExists(mFile);
            }
            catch(IOException e)
            {
                mLog.debug("Unable to remove the survey capture " + mFile, e);
            }

            mWriter = null;
            mFile = null;
            mPendingBytes = 0;
        }
    }

    /**
     * Stops capturing and releases the channel.  The chunk being written is finished: take it with takeChunks().
     */
    public void stop()
    {
        TunerChannelSource source;

        synchronized(this)
        {
            if(mEnded && mSource == null)
            {
                return;
            }

            //Samples already received, up to the last look, or all of them when the signal is still on the air
            if(mPreTrigger == null)
            {
                writeLeadIn(mOnAir);
            }

            mEnded = true;
            source = mSource;
            mSource = null;
        }

        stopWideband();
        SurveyPreTrigger.Segment preTrigger = mPreTrigger;

        if(preTrigger != null)
        {
            mPreTrigger = null;
            preTrigger.discard();
        }

        if(source != null)
        {
            source.setListener(null);
            source.stop();
        }

        synchronized(this)
        {
            closeChunk();
            mLeadIn.clear();
        }
    }

    /**
     * Measures the tuner's bandwidth around the signal, from a fraction of a second of tuner samples
     */
    private void startWideband()
    {
        TunerController controller = mTuner.getTunerController();

        if(controller == null || controller.getSampleRate() <= 0)
        {
            return;
        }

        synchronized(this)
        {
            mWideband = new WidebandSurvey(controller.getSampleRate(), mFrequency - controller.getFrequency());
            mWidebandListener = this::receiveTunerBuffer;
        }

        controller.addBufferListener(mWidebandListener);
    }

    /**
     * Processes tuner samples for the wideband measurement, on the tuner's thread
     */
    private void receiveTunerBuffer(INativeBuffer buffer)
    {
        WidebandSurvey survey;

        synchronized(this)
        {
            survey = mWideband;
        }

        if(survey == null || survey.isComplete())
        {
            return;
        }

        Iterator<ComplexSamples> iterator = buffer.iterator();

        while(iterator.hasNext() && !survey.isComplete())
        {
            survey.receive(iterator.next());
        }

        if(survey.isComplete())
        {
            WidebandSurvey.Result result = survey.measure();

            synchronized(this)
            {
                mWidebandResult = result;
            }

            //Not on the tuner's own thread, which is broadcasting to the listeners
            ThreadPool.CACHED.execute(this::stopWideband);
        }
    }

    private void stopWideband()
    {
        Listener<INativeBuffer> listener;

        synchronized(this)
        {
            listener = mWidebandListener;
            mWidebandListener = null;
            mWideband = null;
        }

        if(listener != null && mTuner.getTunerController() != null)
        {
            mTuner.getTunerController().removeBufferListener(listener);
        }
    }
}
