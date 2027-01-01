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
 * Records each transmission on a station alert channel, from the carrier opening the squelch until it closes, so that
 * a page that wasn't detected can be listened to.  Transmissions shorter than the minimum, such as noise bursts, aren't
 * saved, and a long transmission is split into recordings of the maximum length.
 */
public class StationAlertTransmissionRecorder
{
    static final double MINIMUM_SECONDS = 0.25;
    static final int MAXIMUM_SECONDS = 600;
    private static final int SAMPLE_RATE = (int)TwoToneDetector.SAMPLE_RATE;

    private final String mChannel;
    private final StationAlertLog mLog;
    private final LongSupplier mWallClock;
    private ByteArrayOutputStream mRecording;
    private String mFileName;

    /**
     * Constructs an instance
     * @param channel name
     * @param log that saves the recordings
     * @param wallClock in epoch milliseconds
     */
    public StationAlertTransmissionRecorder(String channel, StationAlertLog log, LongSupplier wallClock)
    {
        mChannel = channel;
        mLog = log;
        mWallClock = wallClock;
    }

    /**
     * Receives channel audio while the carrier is present.  Starts a recording when there isn't one.
     * @param audio 8 kHz channel audio
     */
    public synchronized void audio(float[] audio)
    {
        if(mRecording == null)
        {
            mRecording = new ByteArrayOutputStream(SAMPLE_RATE * 2 * 10);
            mFileName = mLog.transmissionFileName(mWallClock.getAsLong() - audio.length * 1000L / SAMPLE_RATE,
                mChannel);
        }

        for(float sample : audio)
        {
            float clipped = Float.isNaN(sample) ? 0 : Math.max(-1.0f, Math.min(1.0f, sample));
            int value = Math.round(clipped * 32767);
            mRecording.write(value & 0xFF);
            mRecording.write((value >> 8) & 0xFF);
        }

        if(mRecording.size() >= MAXIMUM_SECONDS * SAMPLE_RATE * 2)
        {
            end();
        }
    }

    /**
     * Ends and saves the current recording, if any, when the carrier drops.
     */
    public synchronized void end()
    {
        if(mRecording == null)
        {
            return;
        }

        if(mRecording.size() >= MINIMUM_SECONDS * SAMPLE_RATE * 2)
        {
            mLog.saveTransmission(mRecording.toByteArray(), mFileName);
        }

        mRecording = null;
        mFileName = null;
    }

    /**
     * @return file name of the transmission being recorded, or null
     */
    public synchronized String getFileName()
    {
        return mFileName;
    }
}
