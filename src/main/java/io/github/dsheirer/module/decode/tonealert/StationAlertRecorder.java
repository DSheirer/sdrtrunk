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
package io.github.dsheirer.module.decode.tonealert;

import java.io.ByteArrayOutputStream;
import java.util.function.LongSupplier;

/**
 * Records a station alert page: the channel audio from a few seconds before the page is detected, so that the
 * recording includes the tones, until the station alert audio closes after the hold time.  A page that dispatch sends
 * again while the audio is open is part of the same recording.
 *
 * Receives the channel audio while the carrier is present, and inserts silence for the time the carrier was off so that
 * the recording keeps the timing of the page.
 */
public class StationAlertRecorder
{
    public interface Listener
    {
        /**
         * A page was detected.
         * @param time of the detection in epoch milliseconds
         * @param fileName for the recording
         * @param pages detected in the recording so far
         */
        void pageDetected(long time, String fileName, int pages);

        /**
         * The page recording ended and is being saved.
         * @param page that is saved
         * @param fileName of the recording
         */
        void pageSaved(StationAlertLog.Page page, String fileName);
    }

    public static final int PRE_ROLL_MILLISECONDS = 6000;
    static final int MAXIMUM_SECONDS = 600;
    private static final int SAMPLE_RATE = (int)TwoToneDetector.SAMPLE_RATE;
    private static final long MINIMUM_GAP_MILLISECONDS = 100;
    private static final long MAXIMUM_GAP_MILLISECONDS = 60_000;

    private final String mChannel;
    private String mTones;
    private final StationAlertLog mLog;
    private final LongSupplier mWallClock;
    private final Listener mListener;
    private final float[] mPreRoll;
    private int mPreRollPosition;
    private int mPreRollCount;
    private long mLastStreamMilliseconds = Long.MIN_VALUE;
    private ByteArrayOutputStream mRecording;
    private long mRecordingStart;
    private long mDetected;
    private String mFileName;
    private int mPages;

    /**
     * Constructs an instance
     * @param channel name
     * @param tones description of the page tones
     * @param log that saves the recordings
     * @param wallClock in epoch milliseconds
     * @param listener for page detections and saved recordings
     */
    public StationAlertRecorder(String channel, String tones, StationAlertLog log, LongSupplier wallClock,
                                Listener listener)
    {
        this(channel, tones, log, wallClock, listener, PRE_ROLL_MILLISECONDS);
    }

    /**
     * Constructs an instance
     * @param channel name
     * @param tones description of the page tones
     * @param log that saves the recordings
     * @param wallClock in epoch milliseconds
     * @param listener for page detections and saved recordings
     * @param preRollMilliseconds of audio kept from before the page is detected, so the recording includes the tones
     */
    public StationAlertRecorder(String channel, String tones, StationAlertLog log, LongSupplier wallClock,
                                Listener listener, int preRollMilliseconds)
    {
        mChannel = channel;
        mTones = tones;
        mLog = log;
        mWallClock = wallClock;
        mListener = listener;
        int milliseconds = preRollMilliseconds > 0 ? preRollMilliseconds : PRE_ROLL_MILLISECONDS;
        mPreRoll = new float[SAMPLE_RATE * milliseconds / 1000];
    }

    /**
     * Receives channel audio while the carrier is present.
     * @param audio 8 kHz channel audio
     * @param streamMilliseconds channel stream time at the end of the audio
     */
    public synchronized void audio(float[] audio, long streamMilliseconds)
    {
        if(mRecording != null && mLastStreamMilliseconds != Long.MIN_VALUE)
        {
            long gap = streamMilliseconds - audio.length * 1000L / SAMPLE_RATE - mLastStreamMilliseconds;

            if(gap > MINIMUM_GAP_MILLISECONDS)
            {
                writeSilence(Math.min(gap, MAXIMUM_GAP_MILLISECONDS) * SAMPLE_RATE / 1000);
            }
        }

        mLastStreamMilliseconds = streamMilliseconds;

        if(mRecording != null)
        {
            write(audio, 0, audio.length);

            if(mRecording.size() >= MAXIMUM_SECONDS * SAMPLE_RATE * 2)
            {
                finish();
            }
        }
        else
        {
            for(float sample : audio)
            {
                mPreRoll[mPreRollPosition] = sample;
                mPreRollPosition = (mPreRollPosition + 1) % mPreRoll.length;
                mPreRollCount = Math.min(mPreRollCount + 1, mPreRoll.length);
            }
        }
    }

    /**
     * Notifies the recorder that a page was detected.  Starts a recording, or adds the page to the current recording.
     */
    public synchronized void pageDetected()
    {
        pageDetected(mTones);
    }

    /**
     * Notifies the recorder that a page was detected.  Starts a recording, or adds the page to the current recording.
     * @param tones description of the tone set that was detected
     */
    public synchronized void pageDetected(String tones)
    {
        if(tones != null && !tones.isBlank())
        {
            mTones = tones;
        }

        long now = mWallClock.getAsLong();

        if(mRecording == null)
        {
            mRecording = new ByteArrayOutputStream(SAMPLE_RATE * 2 * 60);
            mRecordingStart = now - mPreRollCount * 1000L / SAMPLE_RATE;
            mDetected = now;
            mFileName = mLog.fileName(mRecordingStart, mChannel);
            mPages = 0;
            int start = (mPreRollPosition - mPreRollCount + mPreRoll.length) % mPreRoll.length;

            for(int x = 0; x < mPreRollCount; x++)
            {
                writeSample(mPreRoll[(start + x) % mPreRoll.length]);
            }

            mPreRollCount = 0;
        }

        mPages++;
        mListener.pageDetected(now, mFileName, mPages);
    }

    /**
     * Ends the recording when the station alert audio has closed.
     * @param heldOpen true while the station alert audio is open for a page
     */
    public synchronized void update(boolean heldOpen)
    {
        if(!heldOpen && mRecording != null)
        {
            finish();
        }
    }

    /**
     * @return true while a page is recording
     */
    public synchronized boolean isRecording()
    {
        return mRecording != null;
    }

    /**
     * Ends and saves the current recording, if any.
     */
    public synchronized void finish()
    {
        if(mRecording == null)
        {
            return;
        }

        StationAlertLog.Page page = new StationAlertLog.Page(mRecordingStart, mDetected, mChannel, mTones, mPages,
            mRecording.toByteArray());
        String fileName = mFileName;
        mRecording = null;
        mFileName = null;
        mLog.save(page, fileName);
        mListener.pageSaved(page, fileName);
    }

    private void write(float[] audio, int offset, int length)
    {
        for(int x = offset; x < offset + length; x++)
        {
            writeSample(audio[x]);
        }
    }

    private void writeSilence(long samples)
    {
        for(long x = 0; x < samples; x++)
        {
            writeSample(0);
        }
    }

    private void writeSample(float sample)
    {
        float clipped = Float.isNaN(sample) ? 0 : Math.max(-1.0f, Math.min(1.0f, sample));
        int value = Math.round(clipped * 32767);
        mRecording.write(value & 0xFF);
        mRecording.write((value >> 8) & 0xFF);
    }
}
