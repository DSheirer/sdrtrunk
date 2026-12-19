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

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.InterleavedComplexSamples;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class IQSampleDecoderTest
{
    @TempDir
    Path mTempDir;

    private static byte[] floats(float... values)
    {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);

        for(float value : values)
        {
            buffer.putFloat(value);
        }

        return buffer.array();
    }

    /**
     * Reads the recording through ComplexWaveSource and returns the samples delivered to the listener
     */
    private static float[] readThroughComplexWaveSource(Path path, int frames, double expectedSampleRate)
        throws Exception
    {
        List<float[]> received = new ArrayList<>();

        try(ComplexWaveSource source = new ComplexWaveSource(path.toFile()))
        {
            source.setListener((INativeBuffer buffer) -> {
                Iterator<InterleavedComplexSamples> it = buffer.iteratorInterleaved();
                while(it.hasNext())
                {
                    received.add(it.next().samples());
                }
            });
            source.open();
            assertEquals(expectedSampleRate, source.getSampleRate());
            source.next(frames);
        }

        return received.get(0);
    }

    @Test
    void decodesFloatWithoutLossOrClipping()
    {
        float[] values = {0.123456789f, -1.0e-7f, 1.5f, -3.25f, 1.0f, Float.MIN_VALUE};
        assertArrayEquals(values, IQSampleDecoder.decode(IQSampleFormat.FLOAT32, floats(values)));
    }

    @Test
    void decodesSixteenBitLikeExistingConversion()
    {
        byte[] bytes = ConversionUtils.convertToSigned16BitSamples(new float[]{0.5f, -0.25f, 1f, -1f, 0f}).array();
        assertArrayEquals(ConversionUtils.convertFromSigned16BitSamples(bytes),
            IQSampleDecoder.decode(IQSampleFormat.INT16, bytes));

        byte[] extremes = {0, (byte)0x80, (byte)0xFF, 0x7F};
        assertArrayEquals(new float[]{-32768f / 32767f, 1f}, IQSampleDecoder.decode(IQSampleFormat.INT16, extremes));
    }

    @Test
    void decodesEightBit()
    {
        assertArrayEquals(new float[]{-1f, 1f, 0.5f / 127.5f, -0.5f / 127.5f},
            IQSampleDecoder.decode(IQSampleFormat.UINT8, new byte[]{0, (byte)255, (byte)128, (byte)127}));
        assertArrayEquals(new float[]{0f, 1f, -1f, -128f / 127f, 64f / 127f},
            IQSampleDecoder.decode(IQSampleFormat.INT8, new byte[]{0, 127, -127, -128, 64}));
    }

    @Test
    void ignoresIncompleteTrailingSampleAndBytesPastLength()
    {
        byte[] bytes = floats(0.5f, -0.5f, 0.25f);
        assertArrayEquals(new float[]{0.5f}, IQSampleDecoder.decode(IQSampleFormat.FLOAT32, bytes, 7));
        assertArrayEquals(new float[]{0.5f, -0.5f}, IQSampleDecoder.decode(IQSampleFormat.FLOAT32, bytes, 8));
    }

    @Test
    void mapsAudioFormats()
    {
        for(IQSampleFormat format : IQSampleFormat.values())
        {
            AudioFormat audioFormat = format.getAudioFormat(25_000f);
            assertEquals(format, IQSampleFormat.fromAudioFormat(audioFormat), format.name());
            assertEquals(format.getBytesPerFrame(), audioFormat.getFrameSize(), format.name());
            assertEquals(2, audioFormat.getChannels(), format.name());
        }

        //Mono, big-endian multi-byte and 24-bit formats aren't supported
        assertNull(IQSampleFormat.fromAudioFormat(new AudioFormat(25_000f, 16, 1, true, false)));
        assertNull(IQSampleFormat.fromAudioFormat(new AudioFormat(25_000f, 16, 2, true, true)));
        assertNull(IQSampleFormat.fromAudioFormat(new AudioFormat(25_000f, 24, 2, true, false)));
        assertNull(IQSampleFormat.fromAudioFormat(null));

        //Single byte samples have no byte order
        assertEquals(IQSampleFormat.INT8, IQSampleFormat.fromAudioFormat(new AudioFormat(25_000f, 8, 2, true, true)));
        assertEquals(IQSampleFormat.UINT8,
            IQSampleFormat.fromAudioFormat(new AudioFormat(25_000f, 8, 2, false, false)));
    }

    @Test
    void complexWaveSourceReadsFloatRecordingAtFullPrecision() throws Exception
    {
        //Values beyond +/-1 and below 16-bit resolution must survive unchanged
        float[] values = {0.123456789f, -1.0e-6f, 1.5f, -2.75f, 0f, 0.999999f};
        Path path = mTempDir.resolve("20261102-071525_test_GNURADIO_851000000Hz_25kSps.cf32");
        Files.write(path, floats(values));

        try(AudioInputStream stream = ComplexWaveSource.getAudioInputStream(path.toFile()))
        {
            assertEquals(3, stream.getFrameLength());
            assertEquals(AudioFormat.Encoding.PCM_FLOAT, stream.getFormat().getEncoding());
            assertEquals(32, stream.getFormat().getSampleSizeInBits());
            assertEquals(IQSampleFormat.FLOAT32, IQSampleFormat.fromAudioFormat(stream.getFormat()));
        }

        assertTrue(ComplexWaveSource.supports(path.toFile()));
        assertArrayEquals(values, readThroughComplexWaveSource(path, 3, 25_000d));
    }

    @Test
    void complexWaveSourceReadsEightBitRecordings() throws Exception
    {
        Path cu8 = mTempDir.resolve("20261102-071525_RTL-SDR_851000000Hz_2.4MSps.cu8");
        Files.write(cu8, new byte[]{0, (byte)255, (byte)128, (byte)127});
        Path cs8 = mTempDir.resolve("20261102-071525_HACKRF_851000000Hz_2MSps.cs8");
        Files.write(cs8, new byte[]{0, 127, -127, 64});

        try(AudioInputStream stream = ComplexWaveSource.getAudioInputStream(cu8.toFile()))
        {
            assertEquals(2, stream.getFrameLength());
            assertEquals(IQSampleFormat.UINT8, IQSampleFormat.fromAudioFormat(stream.getFormat()));
        }

        assertArrayEquals(new float[]{-1f, 1f, 0.5f / 127.5f, -0.5f / 127.5f},
            readThroughComplexWaveSource(cu8, 2, 2_400_000d));
        assertArrayEquals(new float[]{0f, 1f, -1f, 64f / 127f}, readThroughComplexWaveSource(cs8, 2, 2_000_000d));
    }
}
