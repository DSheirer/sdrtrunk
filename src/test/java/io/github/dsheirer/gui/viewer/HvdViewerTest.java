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

import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.module.decode.p25.hvd.HvdTestSignal;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Loads P25 HVD bitstream and baseband recordings with the message viewer's recording processor
 */
class HvdViewerTest
{
    private static final int FRAMES = 10;
    private static final String SIGNAL = HvdTestSignal.randomFrames(FRAMES, 1);
    @TempDir
    Path mDirectory;

    private static void check(File file, boolean useDecoderMessages) throws Exception
    {
        List<MessagePackage> packages = new HvdViewer.Processor(file).load(useDecoderMessages);
        assertEquals(4 * FRAMES, packages.size());

        for(int x = 0; x < packages.size(); x++)
        {
            int slot = x % 4;
            int start = x / 4 * 288 + 12 + 69 * slot;
            MessagePackage messagePackage = packages.get(x);
            assertEquals(0, messagePackage.getTimeslot());
            assertEquals("P25 HVD BLOCK " + (slot + 1) + " **FEC FAILED** " + SIGNAL.substring(start, start + 69),
                messagePackage.getMessage().toString());
            //The random slots fail FEC, and only decoded messages show the data state
            assertEquals(State.IDLE, messagePackage.getChannelState());
            assertEquals(0, messagePackage.getDecodeEventCount());
        }
    }

    @Test
    void bitstreamRecording() throws Exception
    {
        Path file = mDirectory.resolve("test_P25HVD_demodulated.bits");
        Files.write(file, HexFormat.of().parseHex("0F".repeat(50) + SIGNAL + "0F".repeat(50)));
        check(file.toFile(), false);
    }

    @Test
    void basebandRecording() throws Exception
    {
        ComplexSamples samples = HvdTestSignal.modulate("0F".repeat(50) + SIGNAL + "0F".repeat(50), 50000, 9600, 200, 0.02);
        ByteBuffer buffer = ByteBuffer.allocate(samples.i().length * 4).order(ByteOrder.LITTLE_ENDIAN);

        for(int x = 0; x < samples.i().length; x++)
        {
            buffer.putShort((short)(samples.i()[x] * 8000));
            buffer.putShort((short)(samples.q()[x] * 8000));
        }

        File file = mDirectory.resolve("test_P25HVD_baseband.wav").toFile();
        AudioFormat format = new AudioFormat(50000, 16, 2, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(buffer.array()), format, samples.i().length),
            AudioFileFormat.Type.WAVE, file);
        assertTrue(file.length() > 0);
        check(file, false);
        check(file, true);
    }
}
