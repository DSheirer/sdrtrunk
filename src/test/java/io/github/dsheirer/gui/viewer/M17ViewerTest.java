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

package io.github.dsheirer.gui.viewer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.m17.M17TestSignal;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Loads M17 bitstream and baseband recordings with the message viewer's recording processor
 */
public class M17ViewerTest
{
    private static final int FRAMES = 30;
    @TempDir
    Path mDirectory;

    private static M17TestSignal signal()
    {
        return M17TestSignal.voice(M17TestSignal.linkSetup("@ALL", "W1AW", M17TestSignal.VOICE, new byte[14]), FRAMES, 1);
    }

    private static void check(File file, boolean useDecoderMessages) throws Exception
    {
        List<MessagePackage> packages = new M17Viewer.Processor(file).load(useDecoderMessages);
        List<String> messages = packages.stream().map(p -> p.getMessage().toString()).toList();
        assertEquals(1, messages.stream().filter(m -> m.startsWith("LINK SETUP FM:W1AW TO:@ALL")).count());
        assertEquals(FRAMES, messages.stream().filter(m -> m.startsWith("VOICE FRAME:")).count());
    }

    @Test
    void bitstreamRecording() throws Exception
    {
        String bits = "0011".repeat(100) + signal().getBits() + "0011".repeat(200);
        byte[] bytes = new BigInteger("1" + bits, 2).toByteArray();
        Path file = mDirectory.resolve("test_M17_demodulated.bits");
        Files.write(file, java.util.Arrays.copyOfRange(bytes, bytes.length - bits.length() / 8, bytes.length));
        check(file.toFile(), false);
    }

    @Test
    void basebandRecording() throws Exception
    {
        float[][] iq = signal().modulate(50000, 200, 2400, 20, 1);
        ByteBuffer buffer = ByteBuffer.allocate(iq[0].length * 4).order(ByteOrder.LITTLE_ENDIAN);

        for(int x = 0; x < iq[0].length; x++)
        {
            buffer.putShort((short)Math.clamp(iq[0][x] * 8000, -32767, 32767));
            buffer.putShort((short)Math.clamp(iq[1][x] * 8000, -32767, 32767));
        }

        File file = mDirectory.resolve("test_M17_baseband.wav").toFile();
        AudioFormat format = new AudioFormat(50000, 16, 2, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(buffer.array()), format, iq[0].length),
            AudioFileFormat.Type.WAVE, file);
        assertTrue(file.length() > 0);
        check(file, false);
        check(file, true);
    }
}
