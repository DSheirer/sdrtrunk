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

import io.github.dsheirer.buffer.INativeBuffer;
import io.github.dsheirer.record.BasebandRecordFormat;
import io.github.dsheirer.sample.ConversionUtils;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.InterleavedComplexSamples;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import io.github.dsheirer.source.wave.IQRecording;
import io.github.dsheirer.source.wave.IQSampleFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class IQSampleEncoderTest
{
    @TempDir
    Path mTempDir;

    private static byte[] bytes(ByteBuffer buffer)
    {
        assertEquals(0, buffer.position());
        return buffer.array();
    }

    @Test
    void encodesUnsigned8Bit()
    {
        byte[] encoded = bytes(IQSampleEncoder.encode(IQSampleFormat.UINT8,
            new float[]{-1f, 1f, 0f, Float.NaN, 2f, -2f}));
        assertArrayEquals(new byte[]{0, (byte)255, (byte)128, (byte)128, (byte)255, 0}, encoded);
    }

    @Test
    void encodesSigned8Bit()
    {
        byte[] encoded = bytes(IQSampleEncoder.encode(IQSampleFormat.INT8,
            new float[]{-1f, 1f, 0f, 0.5f, -0.5f, 2f, -2f, Float.NaN}));
        //Math.round() rounds half up: 63.5 -> 64 and -63.5 -> -63
        assertArrayEquals(new byte[]{-127, 127, 0, 64, -63, 127, -127, 0}, encoded);
    }

    @Test
    void encodesFloatUnchanged()
    {
        float[] samples = {0.25f, -0.75f, 1.5f, -3f};
        ByteBuffer encoded = IQSampleEncoder.encode(IQSampleFormat.FLOAT32, samples);
        assertEquals(16, encoded.capacity());

        float[] decoded = new float[samples.length];
        encoded.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(decoded);
        assertArrayEquals(samples, decoded);
    }

    @Test
    void sixteenBitMatchesExistingConversion()
    {
        float[] samples = {0.5f, -0.25f, 0.125f, -1.0f};
        assertArrayEquals(ConversionUtils.convertToSigned16BitSamples(samples).array(),
            bytes(IQSampleEncoder.encode(IQSampleFormat.INT16, samples)));

        ComplexSamples complex = new ComplexSamples(new float[]{0.5f, 0.125f}, new float[]{-0.25f, -1.0f}, 0);
        assertArrayEquals(ConversionUtils.convertToSigned16BitSamples(complex).array(),
            bytes(IQSampleEncoder.encode(IQSampleFormat.INT16, complex)));
    }

    @Test
    void interleavesComplexSamples()
    {
        ComplexSamples complex = new ComplexSamples(new float[]{1f, 0f}, new float[]{-1f, 0.5f}, 0);
        assertArrayEquals(new byte[]{127, -127, 0, 64}, bytes(IQSampleEncoder.encode(IQSampleFormat.INT8, complex)));
        assertArrayEquals(bytes(IQSampleEncoder.encode(IQSampleFormat.FLOAT32, new float[]{1f, -1f, 0f, 0.5f})),
            bytes(IQSampleEncoder.encode(IQSampleFormat.FLOAT32, complex)));
    }

    @Test
    void recordingsReadBackThroughComplexWaveSource() throws Exception
    {
        float[] samples = {0.5f, -0.25f, 0.125f, -1.0f, 0.0f, 0.75f};

        for(BasebandRecordFormat format : new BasebandRecordFormat[]{BasebandRecordFormat.CU8,
            BasebandRecordFormat.CS8, BasebandRecordFormat.CF32})
        {
            String name = IQRecording.createFileName(LocalDateTime.now(), "test", "AIRSPY", 851_000_000L, 25_000,
                format.getExtension());
            Path path = mTempDir.resolve(name);

            try(IBasebandRecordingWriter writer = IBasebandRecordingWriter.create(format, null, path))
            {
                writer.writeData(IQSampleEncoder.encode(format.getSampleFormat(),
                    new InterleavedComplexSamples(samples, 0)));
            }

            assertEquals(samples.length * format.getSampleFormat().getBytesPerSample(), Files.size(path),
                format.name());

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
                assertEquals(25_000d, source.getSampleRate(), format.name());
                source.next(3);
            }

            //Float recordings read back exactly.  8-bit samples are within half a step (1/255 or 1/254) since the
            //decoder scaling is the inverse of the encoder scaling.
            float tolerance = format == BasebandRecordFormat.CF32 ? 0f : 0.5f / 127f;
            assertArrayEquals(samples, received.get(0), tolerance, format.name());
        }
    }
}
