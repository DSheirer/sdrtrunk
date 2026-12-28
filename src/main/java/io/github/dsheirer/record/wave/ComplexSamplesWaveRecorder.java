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
package io.github.dsheirer.record.wave;

import io.github.dsheirer.dsp.squelch.AdaptiveSquelch;
import io.github.dsheirer.dsp.squelch.BasebandSquelchDetector;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.record.BasebandRecordFormat;
import io.github.dsheirer.record.BasebandRecordMode;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.util.Dispatcher;
import io.github.dsheirer.util.ThreadPool;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;

/**
 * Baseband recorder module for recording complex (I&Q) samples to a wave (.wav) or SDRSharp raw I/Q (.iq) file.
 *
 * The recording file is created when the first samples are written so that the file name reflects the current
 * sample rate and no empty file is left behind when a sample rate change restarts the recorder.
 */
public class ComplexSamplesWaveRecorder extends Module implements IComplexSamplesListener,
        Listener<ComplexSamples>, ISourceEventListener
{
    private final static Logger mLog = LoggerFactory.getLogger(ComplexSamplesWaveRecorder.class);

    private Dispatcher<ComplexSamples> mBufferProcessor = new Dispatcher<>("sdrtrunk complex baseband recorder", 250);
    private AtomicBoolean mRunning = new AtomicBoolean();
    private final Object mWriterLock = new Object();
    private final BasebandRecordFormat mRecordFormat;
    private final IRecordingPathProvider mPathProvider;
    private IBasebandRecordingWriter mWriter;
    private Path mFile;
    private AudioFormat mAudioFormat;
    private final BasebandRecordMode mMode;
    private final Integer mThreshold;
    private final double mBandwidth;
    private AdaptiveSquelch mSquelch;
    private BasebandSquelchDetector mAutoDetector;
    private ComplexSamples mHistory;
    private int mNext;
    private int mCount;

    /**
     * Constructs a wave format recorder.
     * @param sampleRate initial sample rate
     * @param filePrefix full path and file name, without the .wav extension
     */
    public ComplexSamplesWaveRecorder(float sampleRate, String filePrefix)
    {
        this(sampleRate, BasebandRecordFormat.WAVE, rate -> Paths.get(filePrefix + BasebandRecordFormat.WAVE.getExtension()));
    }

    /**
     * Constructs an instance
     * @param sampleRate initial sample rate
     * @param recordFormat for the recording file
     * @param pathProvider to provide the recording file path each time a new recording file is created.
     */
    public ComplexSamplesWaveRecorder(float sampleRate, BasebandRecordFormat recordFormat,
                                      IRecordingPathProvider pathProvider)
    {
        this(sampleRate, recordFormat, pathProvider, null, 0);
    }

    /**
     * @param threshold fixed power threshold in dB, or null for continuous recording
     * @param bandwidth channel bandwidth in Hz for the squelch detector
     */
    public ComplexSamplesWaveRecorder(float sampleRate, BasebandRecordFormat recordFormat,
                                      IRecordingPathProvider pathProvider, Integer threshold, double bandwidth)
    {
        this(sampleRate, recordFormat, pathProvider,
            threshold != null ? BasebandRecordMode.MANUAL : BasebandRecordMode.CONTINUOUS, threshold, bandwidth);
    }

    /**
     * @param mode recording mode (automatic, continuous, or manual threshold)
     * @param threshold fixed power threshold in dB for manual mode, or null
     * @param bandwidth channel bandwidth in Hz for manual squelch mode
     */
    public ComplexSamplesWaveRecorder(float sampleRate, BasebandRecordFormat recordFormat,
                                      IRecordingPathProvider pathProvider, BasebandRecordMode mode,
                                      Integer threshold, double bandwidth)
    {
        BasebandRecordMode resolved = mode != null ? mode :
            (threshold != null ? BasebandRecordMode.MANUAL : BasebandRecordMode.CONTINUOUS);
        mMode = (resolved == BasebandRecordMode.MANUAL && threshold == null) ? BasebandRecordMode.CONTINUOUS : resolved;
        mThreshold = mMode == BasebandRecordMode.MANUAL ? threshold : null;
        mBandwidth = bandwidth;
        mRecordFormat = recordFormat;
        mPathProvider = pathProvider;
        setSampleRate(sampleRate);
    }

    public void setSampleRate(float sampleRate)
    {
        if(mAudioFormat == null || mAudioFormat.getSampleRate() != sampleRate)
        {
            boolean restart = mRunning.get();

            if(restart)
            {
                stop();
            }

            mAudioFormat = new AudioFormat(sampleRate, 16, 2, true, false);

            if(restart)
            {
                start();
            }
        }
    }

    /**
     * Current recording file or null if a recording file has not yet been created.
     */
    public Path getFile()
    {
        return mFile;
    }

    public void start()
    {
        if(mRunning.compareAndSet(false, true))
        {
            if(mMode == BasebandRecordMode.AUTOMATIC)
            {
                int rate = Math.round(mAudioFormat.getSampleRate());
                mAutoDetector = new BasebandSquelchDetector(rate);
                initHistory(rate);
            }
            else if(mMode == BasebandRecordMode.MANUAL && mThreshold != null)
            {
                int rate = Math.round(mAudioFormat.getSampleRate());
                mSquelch = new AdaptiveSquelch(mThreshold, false, mBandwidth);
                mSquelch.setSampleRate(rate);
                initHistory(rate);
            }

            mBufferProcessor.setListener(this::write);
            mBufferProcessor.start();
        }
    }

    private void initHistory(int sampleRate)
    {
        int capacity = Math.max(1, sampleRate / 10); //100 ms of pre-roll
        mHistory = new ComplexSamples(new float[capacity], new float[capacity], 0);
        mNext = 0;
        mCount = 0;
    }

    public void stop()
    {
        if(mRunning.compareAndSet(true, false))
        {
            if(mBufferProcessor != null)
            {
                mBufferProcessor.stop();
                mBufferProcessor.setListener(null);
            }

            finishRecording();
        }
    }

    public void flushAndStop()
    {
        if(mRunning.compareAndSet(true, false))
        {
            if(mBufferProcessor != null)
            {
                mBufferProcessor.flushAndStop();
                mBufferProcessor.setListener(null);
            }

            finishRecording();
        }
    }

    private void finishRecording()
    {
        synchronized(mWriterLock)
        {
            closeWriter();
            mSquelch = null;
            mAutoDetector = null;
            mHistory = null;
        }
    }

    /**
     * Detaches the writer under the caller's writer lock and closes it asynchronously.
     */
    private void closeWriter()
    {
        IBasebandRecordingWriter writer = mWriter;
        mWriter = null;

        if(writer != null)
        {
            ThreadPool.CACHED.submit(() ->
            {
                try
                {
                    writer.close();
                }
                catch(IOException ioe)
                {
                    mLog.error("Error closing baseband I/Q recorder", ioe);
                }
            });
        }
    }

    /**
     * Writes the samples to the recording, creating the recording file on first use.  Invoked on the dispatcher
     * thread.
     */
    void write(ComplexSamples complexSamples)
    {
        boolean error = false;

        synchronized(mWriterLock)
        {
            if(!mRunning.get())
            {
                return;
            }

            try
            {
                if(mSquelch == null && mAutoDetector == null)
                {
                    writeSamples(complexSamples);
                }
                else
                {
                    writeSquelched(complexSamples);
                }
            }
            catch(IOException ioe)
            {
                mLog.error("IOException while writing I/Q buffers to baseband recorder [" + mFile +
                    "] - stopping recorder", ioe);
                error = true;
            }
        }

        if(error)
        {
            stop();
        }
    }

    private boolean processDetector(float inphase, float quadrature)
    {
        if(mAutoDetector != null)
        {
            mAutoDetector.process(inphase, quadrature);
            return mAutoDetector.isRecording();
        }

        mSquelch.process(inphase, quadrature);
        return mSquelch.isUnmuted();
    }

    /**
     * Runs under the writer lock. Each transition ends one span, even within a single dispatcher buffer.
     */
    private void writeSquelched(ComplexSamples samples) throws IOException
    {
        int start = 0;

        for(int x = 0; x < samples.length(); x++)
        {
            boolean active = processDetector(samples.i()[x], samples.q()[x]);

            if(mWriter == null)
            {
                mHistory.i()[mNext] = samples.i()[x];
                mHistory.q()[mNext] = samples.q()[x];
                mNext = (mNext + 1) % mHistory.length();
                mCount = Math.min(mCount + 1, mHistory.length());

                if(active)
                {
                    //The newest history sample is the trigger. Resume with the following sample.
                    if(mCount == mHistory.length())
                    {
                        writeSpan(mHistory, mNext, mCount);
                    }

                    writeSpan(mHistory, 0, mNext);
                    mNext = 0;
                    mCount = 0;
                    start = x + 1;
                }
            }
            else if(!active)
            {
                writeSpan(samples, start, x + 1);
                closeWriter();
            }
        }

        if(mWriter != null)
        {
            writeSpan(samples, start, samples.length());
        }
    }

    private void writeSpan(ComplexSamples samples, int start, int end) throws IOException
    {
        if(start < end)
        {
            if(start != 0 || end != samples.length())
            {
                samples = new ComplexSamples(Arrays.copyOfRange(samples.i(), start, end),
                    Arrays.copyOfRange(samples.q(), start, end), samples.timestamp());
            }

            writeSamples(samples);
        }
    }

    private void writeSamples(ComplexSamples samples) throws IOException
    {
        if(mWriter == null)
        {
            mFile = mPathProvider.getPath(mAudioFormat.getSampleRate());
            mWriter = IBasebandRecordingWriter.create(mRecordFormat, mAudioFormat, mFile);
        }

        mWriter.writeData(IQSampleEncoder.encode(mRecordFormat.getSampleFormat(), samples));
    }

    @Override
    public void receive(ComplexSamples buffer)
    {
        //Queue the buffer with the buffer processor so that recording occurs on the buffer processor thread
        mBufferProcessor.receive(buffer);
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return this;
    }

    @Override
    public void reset()
    {
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return sourceEvent ->
        {
            switch(sourceEvent.getEvent())
            {
                case NOTIFICATION_SAMPLE_RATE_CHANGE:
                    setSampleRate(sourceEvent.getValue().floatValue());
                    break;
            }
        };
    }
}
