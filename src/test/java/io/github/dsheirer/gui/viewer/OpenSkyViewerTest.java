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

import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.module.decode.opensky.OpenSkyTestSignal;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.io.ByteArrayInputStream;
import java.io.File;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Loads OpenSky bitstream and baseband recordings with the message viewer's recording processor
 */
class OpenSkyViewerTest
{
    private static final int SLOTS = 8;
    private static final int LEAD = 60;
    private static final int[] LEVELS = OpenSkyTestSignal.join(OpenSkyTestSignal.random(LEAD, 1),
        OpenSkyTestSignal.slots(SLOTS, 2), OpenSkyTestSignal.random(60, 3));
    @TempDir
    Path mDirectory;

    private static void check(File file, boolean useDecoderMessages) throws Exception
    {
        List<MessagePackage> packages = new OpenSkyViewer.Processor(file).load(useDecoderMessages);
        assertEquals(SLOTS, packages.size());

        for(int x = 0; x < packages.size(); x++)
        {
            MessagePackage messagePackage = packages.get(x);
            assertEquals(x % 4 + 1, messagePackage.getTimeslot());
            assertEquals("OPENSKY SLOT " + (x % 2 == 0 ? "A" : "B") + " SF:?? HEADER NOT DECODED PACKET NOT DECODED MSG:" +
                OpenSkyTestSignal.hex(LEVELS, LEAD + x * 280), messagePackage.getMessage().toString());
            assertEquals(State.DATA, messagePackage.getChannelState());
            assertEquals(0, messagePackage.getDecodeEventCount());
        }
    }

    @Test
    void bitstreamRecording() throws Exception
    {
        Path file = mDirectory.resolve("test_OPENSKY_demodulated.bits");
        Files.write(file, OpenSkyTestSignal.bits(LEVELS));
        check(file.toFile(), false);
    }

    @Test
    void basebandRecording() throws Exception
    {
        ComplexSamples samples = OpenSkyTestSignal.modulate(LEVELS, 50000, 300, 0.05);
        ByteBuffer buffer = ByteBuffer.allocate(samples.i().length * 4).order(ByteOrder.LITTLE_ENDIAN);

        for(int x = 0; x < samples.i().length; x++)
        {
            buffer.putShort((short)(samples.i()[x] * 8000));
            buffer.putShort((short)(samples.q()[x] * 8000));
        }

        File file = mDirectory.resolve("test_OPENSKY_baseband.wav").toFile();
        AudioFormat format = new AudioFormat(50000, 16, 2, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(buffer.array()), format, samples.i().length),
            AudioFileFormat.Type.WAVE, file);
        assertTrue(file.length() > 0);
        check(file, false);
        check(file, true);
    }
}
