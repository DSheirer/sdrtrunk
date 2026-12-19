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

import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.InterleavedComplexSamples;
import io.github.dsheirer.source.wave.IQSampleFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Encodes float I/Q samples (nominal range -1.0 to 1.0) to the byte format of a baseband recording, interleaved I/Q.
 *
 * Encodings:
 *   INT16   - signed 16-bit little-endian, the same as the wave and SDRSharp recordings
 *   UINT8   - value * 127.5 + 127.5, clipped to 0 - 255
 *   INT8    - value * 127, clipped to -127 - 127
 *   FLOAT32 - the float value, little-endian, unchanged
 */
public final class IQSampleEncoder
{
    private IQSampleEncoder()
    {
    }

    /**
     * Encodes the interleaved complex samples.
     * @param format to encode to
     * @param samples to encode
     * @return buffer with the encoded samples, position 0 and full
     */
    public static ByteBuffer encode(IQSampleFormat format, InterleavedComplexSamples samples)
    {
        return encode(format, samples.samples());
    }

    /**
     * Encodes the interleaved I/Q samples.
     * @param format to encode to
     * @param interleaved I/Q sample values
     * @return buffer with the encoded samples, position 0 and full
     */
    public static ByteBuffer encode(IQSampleFormat format, float[] interleaved)
    {
        if(format == IQSampleFormat.INT16)
        {
            return ConversionUtils.convertToSigned16BitSamples(interleaved).position(0);
        }

        ByteBuffer buffer = ByteBuffer.allocate(interleaved.length * format.getBytesPerSample())
            .order(ByteOrder.LITTLE_ENDIAN);

        for(float sample : interleaved)
        {
            put(format, buffer, sample);
        }

        buffer.position(0);
        return buffer;
    }

    /**
     * Encodes the complex samples, interleaving the I and Q samples.
     * @param format to encode to
     * @param samples to encode
     * @return buffer with the encoded samples, position 0 and full
     */
    public static ByteBuffer encode(IQSampleFormat format, ComplexSamples samples)
    {
        if(format == IQSampleFormat.INT16)
        {
            return ConversionUtils.convertToSigned16BitSamples(samples).position(0);
        }

        float[] i = samples.i();
        float[] q = samples.q();
        ByteBuffer buffer = ByteBuffer.allocate(i.length * format.getBytesPerFrame()).order(ByteOrder.LITTLE_ENDIAN);

        for(int x = 0; x < i.length; x++)
        {
            put(format, buffer, i[x]);
            put(format, buffer, q[x]);
        }

        buffer.position(0);
        return buffer;
    }

    private static void put(IQSampleFormat format, ByteBuffer buffer, float sample)
    {
        if(Float.isNaN(sample) && format != IQSampleFormat.FLOAT32)
        {
            sample = 0f;
        }

        switch(format)
        {
            case UINT8 -> buffer.put((byte)clip(Math.round(sample * 127.5f + 127.5f), 0, 255));
            case INT8 -> buffer.put((byte)clip(Math.round(sample * 127f), -127, 127));
            case FLOAT32 -> buffer.putFloat(sample);
            default -> throw new IllegalArgumentException("Unsupported sample format: " + format);
        }
    }

    /**
     * Clips the value to the range.
     */
    private static int clip(int value, int min, int max)
    {
        return Math.max(min, Math.min(max, value));
    }
}
