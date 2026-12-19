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

/**
 * Decodes baseband recording sample bytes to float sample values, directly from each sample type so that no
 * precision is lost.  The scaling is the inverse of the recording encoder (IQSampleEncoder):
 *
 *   INT16   - value / 32767
 *   UINT8   - (value - 127.5) / 127.5
 *   INT8    - value / 127
 *   FLOAT32 - the float value, unchanged (not clipped)
 */
public final class IQSampleDecoder
{
    private IQSampleDecoder()
    {
    }

    /**
     * Decodes the sample bytes.  Bytes of an incomplete sample at the end are ignored.
     * @param format of the sample bytes
     * @param bytes containing little-endian samples, starting at index 0
     * @param length number of bytes to decode
     * @return interleaved I/Q float samples
     */
    public static float[] decode(IQSampleFormat format, byte[] bytes, int length)
    {
        float[] samples = new float[length / format.getBytesPerSample()];

        switch(format)
        {
            case INT16 -> {
                for(int x = 0; x < samples.length; x++)
                {
                    int offset = x * 2;
                    samples[x] = (short)((bytes[offset] & 0xFF) | (bytes[offset + 1] << 8)) / (float)Short.MAX_VALUE;
                }
            }
            case UINT8 -> {
                for(int x = 0; x < samples.length; x++)
                {
                    samples[x] = ((bytes[x] & 0xFF) - 127.5f) / 127.5f;
                }
            }
            case INT8 -> {
                for(int x = 0; x < samples.length; x++)
                {
                    samples[x] = bytes[x] / 127f;
                }
            }
            case FLOAT32 -> {
                for(int x = 0; x < samples.length; x++)
                {
                    int offset = x * 4;
                    samples[x] = Float.intBitsToFloat((bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8) |
                        ((bytes[offset + 2] & 0xFF) << 16) | ((bytes[offset + 3] & 0xFF) << 24));
                }
            }
        }

        return samples;
    }

    /**
     * Decodes all of the sample bytes.
     */
    public static float[] decode(IQSampleFormat format, byte[] bytes)
    {
        return decode(format, bytes, bytes.length);
    }
}
