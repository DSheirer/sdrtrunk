/*
 * *****************************************************************************
 * Copyright (C) 2014-2025 Dennis Sheirer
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
package io.github.dsheirer.source.wave;

import io.github.dsheirer.buffer.FloatNativeBuffer;
import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.SampleType;
import io.github.dsheirer.source.IControllableFileSource;
import io.github.dsheirer.source.IFrameLocationListener;
import io.github.dsheirer.source.Source;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.util.Dispatcher;
import io.github.dsheirer.util.ThreadPool;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.apache.commons.math3.util.FastMath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

public class ComplexWaveSource extends Source implements IControllableFileSource, AutoCloseable
{
    private final static Logger mLog = LoggerFactory.getLogger(ComplexWaveSource.class);

    private IFrameLocationListener mFrameLocationListener;
    private int mBufferSampleCount = 65536; //Complex samples per buffer
    private int mBytesPerFrame;
    private IQSampleFormat mSampleFormat;
    private volatile long mFrameCounter = 0; //Bytes read - long to support recordings larger than 2 GB
    private long mFrequency = 0;
    private Listener<INativeBuffer> mListener;
    private AudioInputStream mInputStream;
    private File mFile;
    private boolean mAutoReplay;
    private boolean mLoop = true;
    private Runnable mEndListener;
    private ScheduledFuture<?> mReplayController;
    private ReplayGate mReplayGate;
    private long mReplayStartTimestamp;
    private Thread mFastReplayThread;
    private volatile boolean mFastReplayRunning;

    /**
     * Constructs an instance with optional auto-replay at near real time.
     * @param file containing complex I/Q sample data
     * @param autoReplay to enable continuous looping, real-time playback of sample data
     */
    public ComplexWaveSource(File file, boolean autoReplay) throws IOException
    {
        if(file == null || !file.exists() || !supports(file))
        {
            throw new IOException("Empty or null file: " + file);
        }

        if(!supports(file))
        {
            throw new IOException("Unsupported file format");
        }

        mFile = file;
        mAutoReplay = autoReplay;
    }

    public ComplexWaveSource(File file) throws IOException
    {
        this(file, false);
    }

    @Override public SampleType getSampleType()
    {
        return SampleType.COMPLEX;
    }

    @Override
    public void setSourceEventListener(Listener<SourceEvent> listener)
    {
        //Not implemented
    }

    @Override
    public void removeSourceEventListener()
    {
        //Not implemented
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        //Not implemented
        return null;
    }

    @Override
    public void reset()
    {
        stop();
        mFrameCounter = 0;
        start();
    }

    /**
     * Number of samples per buffer
     */
    public int getBufferSampleCount()
    {
        return mBufferSampleCount;
//        return (int)(getSampleRate() / 20.0d);
    }

    /**
     * Audio format for the currently opened or started source file.
     */
    public AudioFormat getAudioFormat()
    {
        if(mInputStream == null)
        {
            throw new IllegalStateException("Source not opened or started");
        }

        return mInputStream.getFormat();
    }

    @Override
    public void start()
    {
        if(mInputStream == null)
        {
            try
            {
                open();
            }
            catch(Exception e)
            {
                mLog.error("Error", e);
            }
        }

        if(mAutoReplay && mReplayGate != null)
        {
            startFastReplay();
        }
        else if(mAutoReplay)
        {
            double sampleRate = getSampleRate();

            double buffersPerSecond = (sampleRate / mBufferSampleCount);
            long intervalMilliseconds = (long)(1000.0 / buffersPerSecond);
            Runnable r = new ReplayController(mBufferSampleCount);
            mReplayController = ThreadPool.SCHEDULED.scheduleAtFixedRate(r, 0, intervalMilliseconds, TimeUnit.MILLISECONDS);
        }
    }

    @Override
    public void stop()
    {
        try
        {
            if(mReplayController != null)
            {
                mReplayController.cancel(true);
            }

            stopFastReplay();
            close();
        }
        catch(IOException e)
        {
            mLog.error("Error stopping complex wave source");
        }
    }

    @Override
    public long getFrameCount() throws IOException
    {
        return 0;
    }

    @Override
    public double getSampleRate()
    {
        if(mInputStream != null)
        {
            return mInputStream.getFormat().getSampleRate();
        }

        return 0;
    }

    /**
     * Playback position: milliseconds of the recording read since its start, or since the latest replay's start for a
     * looping replay, or -1 when it isn't open
     */
    public long getPositionMillis()
    {
        double sampleRate = getSampleRate();
        int bytesPerFrame = mBytesPerFrame;

        if(sampleRate <= 0 || bytesPerFrame <= 0)
        {
            return -1;
        }

        //The counter counts bytes
        return Math.round(Math.max(0, mFrameCounter) / (double)bytesPerFrame * 1000.0 / sampleRate);
    }

    /**
     * Returns the frequency set for this file.  Normally returns zero, but
     * the value can be set with setFrequency() method.
     */
    public long getFrequency()
    {
        return mFrequency;
    }

    /**
     * Changes the value returned from getFrequency() for this source.
     */
    public void setFrequency(long frequency)
    {
        mFrequency = frequency;
    }

    /**
     * Closes the source file
     */
    public void close() throws IOException
    {
        if(mInputStream != null)
        {
            mInputStream.close();
            mInputStream = null;
        }
    }

    /**
     * Opens the source file for reading
     */
    public void open() throws IOException, UnsupportedAudioFileException
    {
        if(mInputStream == null)
        {
            mInputStream = getAudioInputStream(mFile);

            AudioFormat format = mInputStream.getFormat();

            mBytesPerFrame = format.getFrameSize();
            mSampleFormat = IQSampleFormat.fromAudioFormat(format);

            if(mSampleFormat == null)
            {
                AudioInputStream stream = mInputStream;
                mInputStream = null;
                stream.close();
                throw new IOException("Unsupported Wave Format - EXPECTED: 2 channels 8-bit, 16-bit or 32-bit " +
                    "float samples FOUND: " + format);
            }

            /* Broadcast that we're at frame location 0 */
            broadcast(0);
        }
    }

    /**
     * Reads the number of frames and sends a buffer to the listener
     */
    @Override
    public void next(int frames) throws IOException
    {
        next(frames, true);
    }

    /**
     * Reads the number of frames and optionally sends the buffer(s) to the listener
     */
    public void next(int frames, boolean broadcast) throws IOException
    {
        read(frames, broadcast, System.currentTimeMillis());
    }

    /**
     * Reads the number of frames and optionally sends the buffer to the listener
     * @param frames to read
     * @param broadcast to send the buffer to the listener
     * @param timestamp of the buffer's first sample, in milliseconds since the epoch
     * @return bytes read, or -1 at the end of the file
     */
    private int read(int frames, boolean broadcast, long timestamp) throws IOException
    {
        AudioInputStream inputStream = mInputStream;

        if(inputStream == null)
        {
            return -1;
        }

        byte[] buffer = new byte[mBytesPerFrame * frames];

        /* Fill the buffer with samples from the file */
        int samplesRead = inputStream.read(buffer);

        mFrameCounter += samplesRead;

        broadcast(mFrameCounter);

        if(broadcast && mListener != null)
        {
            if(samplesRead < 0)
            {
                throw new IOException("End of file reached");
            }

            float[] samples = IQSampleDecoder.decode(mSampleFormat, buffer, samplesRead);
            mListener.receive(new FloatNativeBuffer(samples, timestamp,
                    inputStream.getFormat().getSampleRate() / 1000.0f));
        }

        return samplesRead;
    }

    /**
     * Starts the replay thread that plays the recording once as fast as the gate and the consumers allow
     */
    private void startFastReplay()
    {
        if(mFastReplayThread != null || mInputStream == null)
        {
            return;
        }

        mFastReplayRunning = true;
        mFastReplayThread = new Thread(this::fastReplay, "sdrtrunk recording replay");
        mFastReplayThread.setDaemon(true);
        mFastReplayThread.start();
    }

    /**
     * Stops the replay thread and waits briefly for it to end
     */
    private void stopFastReplay()
    {
        Thread thread = mFastReplayThread;
        mFastReplayThread = null;

        if(thread != null)
        {
            mFastReplayRunning = false;
            thread.interrupt();

            if(thread != Thread.currentThread())
            {
                try
                {
                    thread.join(2000);
                }
                catch(InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    /**
     * Replays the recording once as fast as possible on the replay thread.  The thread is a lossless producer, so the
     * processing chain waits for its slowest consumer instead of dropping samples, and the gate paces the reads.
     * Buffers carry the recording's own time, from the start timestamp and the samples read.
     */
    private void fastReplay()
    {
        Dispatcher.setLosslessThread(true);
        double sampleRate = getSampleRate();
        long start = mReplayStartTimestamp > 0 ? mReplayStartTimestamp : System.currentTimeMillis();
        long sent = 0;
        boolean ended = false;

        try
        {
            long permitted = mReplayGate.permit(0);

            while(mFastReplayRunning)
            {
                int frames = (int)Math.min(mBufferSampleCount, permitted - sent);
                long timestamp = start + Math.round(sent * 1000.0 / sampleRate);
                int bytes = read(frames, true, timestamp);

                if(bytes <= 0)
                {
                    ended = true;
                    break;
                }

                sent += bytes / mBytesPerFrame;

                if(sent >= permitted)
                {
                    permitted = mReplayGate.permit(sent);
                }
            }
        }
        catch(InterruptedException e)
        {
            //Stopped
        }
        catch(IOException e)
        {
            //The end of the file, or the stream was closed by a stop
            ended = mFastReplayRunning;
        }
        catch(Throwable t)
        {
            mLog.error("Error replaying recording " + mFile, t);
            ended = mFastReplayRunning;
        }

        if(ended && mFastReplayRunning)
        {
            mLog.debug("End of Recording [" + mFile + "]");
            Runnable listener = mEndListener;
            mEndListener = null;

            if(listener != null)
            {
                listener.run();
            }
        }
    }

    /**
     * Registers the listener to receive sample buffers as they are read from
     * the wave file
     */
    public void setListener(Listener<INativeBuffer> listener)
    {
        mListener = listener;
    }

    /**
     * Unregisters the listener from receiving sample buffers
     */
    public void removeListener(Listener<INativeBuffer> listener)
    {
        mListener = null;
    }

    @Override
    public File getFile()
    {
        return mFile;
    }

    private void broadcast(long byteLocation)
    {
        int frameLocation = (int)(byteLocation / mBytesPerFrame);

        if(mFrameLocationListener != null)
        {
            mFrameLocationListener.frameLocationUpdated(frameLocation);
        }
    }

    @Override
    public void setListener(IFrameLocationListener listener)
    {
        mFrameLocationListener = listener;
    }

    @Override
    public void removeListener(IFrameLocationListener listener)
    {
        mFrameLocationListener = null;
    }

    /**
     * Sets the paced replay to play the recording once rather than loop, and to tell the listener at its end
     * @param endListener told once when the replay reaches the end of the recording, or null
     */
    public void setPlayOnce(Runnable endListener)
    {
        mLoop = false;
        mEndListener = endListener;
    }

    /**
     * Sets the replay to play the recording once as fast as the gate and the consumers allow, rather than in real
     * time, and to tell the listener at its end.  Call before start.
     * @param endListener told once when the replay reaches the end of the recording, or null
     * @param gate that paces the replay
     * @param startTimestamp of the recording's first sample, in milliseconds since the epoch, or 0 to use the time
     * that the replay starts
     */
    public void setFastPlayOnce(Runnable endListener, ReplayGate gate, long startTimestamp)
    {
        setPlayOnce(endListener);
        mReplayGate = gate;
        mReplayStartTimestamp = startTimestamp;
    }

    /**
     * Indicates if the file is a supported audio file type
     */
    public static boolean supports(File file)
    {
        try(AudioInputStream ais = getAudioInputStream(file))
        {
            return IQSampleFormat.fromAudioFormat(ais.getFormat()) != null;
        }
        catch(Exception e)
        {
            //Do nothing, we'll return a default of false
        }

        return false;
    }

    /**
     * Creates an audio input stream for the file.  Wave files are opened via the Java audio system.  Raw I/Q
     * recordings (.iq, .cs16, .cu8, .cs8, .cf32) are opened as headerless 2-channel streams in the recording's own
     * sample format (see IQSampleFormat.getAudioFormat()), using the sample rate parsed from the file name.  Use
     * IQSampleFormat.fromAudioFormat() and IQSampleDecoder to convert the stream's bytes to float samples.
     * @param file to open
     * @return audio input stream
     * @throws IOException if the file can't be opened or (raw I/Q) the file name can't be parsed
     * @throws UnsupportedAudioFileException if the file is not a supported audio file
     */
    public static AudioInputStream getAudioInputStream(File file) throws IOException, UnsupportedAudioFileException
    {
        if(IQRecording.hasIQExtension(file))
        {
            IQRecording recording = IQRecording.parse(file);

            if(recording == null)
            {
                throw new IOException("Unable to parse sample rate from raw I/Q recording file name: " +
                    file.getName());
            }

            IQSampleFormat sampleFormat = recording.getSampleFormat();
            AudioFormat format = sampleFormat.getAudioFormat((float)recording.getSampleRate());
            long frameLength = file.length() / sampleFormat.getBytesPerFrame();
            return new AudioInputStream(new BufferedInputStream(new FileInputStream(file)), format, frameLength);
        }

        return AudioSystem.getAudioInputStream(file);
    }

    public class ReplayController implements Runnable
    {
        private double mFramesPerInterval;
        private int mFramesRead;
        private int mIntervals;

        public ReplayController(double framesPerInterval)
        {
            mFramesPerInterval = framesPerInterval;
        }

        @Override
        public void run()
        {
            mIntervals++;
            int framesToRead = (int) FastMath.floor((mIntervals * mFramesPerInterval) - mFramesRead);

            try
            {
                next(framesToRead, true);
                mFramesRead += framesToRead;
            }
            catch(IOException ioe)
            {
                if(mLoop)
                {
                    mLog.debug("End of Recording - looping [" + ioe.getLocalizedMessage() + "]");
                    reset();
                }
                else
                {
                    mLog.debug("End of Recording [" + ioe.getLocalizedMessage() + "]");

                    if(mReplayController != null)
                    {
                        mReplayController.cancel(false);
                    }

                    Runnable listener = mEndListener;
                    mEndListener = null;

                    if(listener != null)
                    {
                        listener.run();
                    }
                }
            }
        }
    }
}
