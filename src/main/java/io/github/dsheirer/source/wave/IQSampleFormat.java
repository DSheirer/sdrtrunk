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

package io.github.dsheirer.source.wave;

import javax.sound.sampled.AudioFormat;

/**
 * Sample type of a baseband I/Q recording.  Each sample is one I or one Q value and the I/Q values are interleaved.
 * A raw I/Q recording's sample type is identified by its file extension, and a recording opened as an audio stream
 * (see ComplexWaveSource.getAudioInputStream()) is identified by its 2-channel audio format.
 */
public enum IQSampleFormat
{
    /**
     * Signed 16-bit little-endian (wave, SDRSharp .iq and .cs16)
     */
    INT16(2, AudioFormat.Encoding.PCM_SIGNED),

    /**
     * Unsigned 8-bit with a 127.5 midpoint (e.g. RTL-SDR .cu8)
     */
    UINT8(1, AudioFormat.Encoding.PCM_UNSIGNED),

    /**
     * Signed 8-bit (e.g. HackRF .cs8)
     */
    INT8(1, AudioFormat.Encoding.PCM_SIGNED),

    /**
     * 32-bit IEEE float little-endian, nominal range -1.0 to 1.0 (e.g. GNU Radio .cf32)
     */
    FLOAT32(4, AudioFormat.Encoding.PCM_FLOAT);

    private static final int CHANNELS = 2;

    private final int mBytesPerSample;
    private final AudioFormat.Encoding mEncoding;

    IQSampleFormat(int bytesPerSample, AudioFormat.Encoding encoding)
    {
        mBytesPerSample = bytesPerSample;
        mEncoding = encoding;
    }

    /**
     * Number of bytes for one I or one Q sample value
     */
    public int getBytesPerSample()
    {
        return mBytesPerSample;
    }

    /**
     * Number of bytes for one complex (I + Q) sample
     */
    public int getBytesPerFrame()
    {
        return mBytesPerSample * 2;
    }

    /**
     * 2-channel (I/Q), little-endian audio format for this sample type.
     * @param sampleRate in complex samples per second
     */
    public AudioFormat getAudioFormat(float sampleRate)
    {
        return new AudioFormat(mEncoding, sampleRate, mBytesPerSample * 8, CHANNELS, getBytesPerFrame(), sampleRate,
            false);
    }

    /**
     * Sample type of a 2-channel (I/Q) audio format.
     * @param format to identify
     * @return sample type, or null if the format isn't a supported 2-channel I/Q format
     */
    public static IQSampleFormat fromAudioFormat(AudioFormat format)
    {
        if(format == null || format.getChannels() != CHANNELS)
        {
            return null;
        }

        for(IQSampleFormat sampleFormat : values())
        {
            if(sampleFormat.mEncoding.equals(format.getEncoding()) &&
               sampleFormat.mBytesPerSample * 8 == format.getSampleSizeInBits() &&
               (sampleFormat.mBytesPerSample == 1 || !format.isBigEndian()))
            {
                return sampleFormat;
            }
        }

        return null;
    }
}
