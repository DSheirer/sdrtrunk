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

package io.github.dsheirer.record;

import io.github.dsheirer.source.wave.IQSampleFormat;

/**
 * File formats for baseband (complex I/Q sample) recordings.
 */
public enum BasebandRecordFormat
{
    /**
     * sdrtrunk wave format: 2-channel, 16-bit PCM wave file with frequency in the file name.
     */
    WAVE("sdrtrunk (.wav)", ".wav", IQSampleFormat.INT16),

    /**
     * SDRSharp raw I/Q format: headerless, interleaved 16-bit little-endian I/Q samples with the start time,
     * tuner type, center frequency and sample rate encoded in the file name.
     */
    SDRSHARP_IQ("SDRSharp (.iq)", ".iq", IQSampleFormat.INT16),

    /**
     * Complex signed 16-bit raw I/Q format: identical to SDRSHARP_IQ (headerless, interleaved 16-bit little-endian
     * I/Q samples, metadata in the file name), using the .cs16 file extension.
     */
    CS16("Complex Int16 (.cs16)", ".cs16", IQSampleFormat.INT16),

    /**
     * Complex unsigned 8-bit raw I/Q format (e.g. RTL-SDR): headerless, interleaved, metadata in the file name.
     */
    CU8("Complex Uint8 (.cu8)", ".cu8", IQSampleFormat.UINT8),

    /**
     * Complex signed 8-bit raw I/Q format (e.g. HackRF): headerless, interleaved, metadata in the file name.
     */
    CS8("Complex Int8 (.cs8)", ".cs8", IQSampleFormat.INT8),

    /**
     * Complex 32-bit float raw I/Q format (e.g. GNU Radio): headerless, interleaved little-endian, metadata in the
     * file name.
     */
    CF32("Complex Float32 (.cf32)", ".cf32", IQSampleFormat.FLOAT32);

    private final String mLabel;
    private final String mExtension;
    private final IQSampleFormat mSampleFormat;

    BasebandRecordFormat(String label, String extension, IQSampleFormat sampleFormat)
    {
        mLabel = label;
        mExtension = extension;
        mSampleFormat = sampleFormat;
    }

    /**
     * Sample type written to the recording file.
     */
    public IQSampleFormat getSampleFormat()
    {
        return mSampleFormat;
    }

    /**
     * File extension, including the leading period.
     */
    public String getExtension()
    {
        return mExtension;
    }

    /**
     * Indicates if this is a headerless raw I/Q format (.iq, .cs16, .cu8, .cs8 or .cf32) with the metadata encoded
     * in the file name.
     */
    public boolean isRawIQ()
    {
        return this != WAVE;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
