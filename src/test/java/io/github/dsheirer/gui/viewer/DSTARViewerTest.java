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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dstar.DSTARTestSignal;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.TextMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import java.io.ByteArrayInputStream;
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
 * Loads D-STAR .wav and .bits recordings as the message recording viewer does.
 */
public class DSTARViewerTest
{
    private static final int SAMPLE_RATE = 25000;

    @TempDir
    Path mDirectory;

    private Path createWav() throws Exception
    {
        float[][] signal = DSTARTestSignal.modulate(DSTARTestSignal.transmission(), SAMPLE_RATE, 200, 0.05, false);
        ByteBuffer buffer = ByteBuffer.allocate(signal[0].length * 4).order(ByteOrder.LITTLE_ENDIAN);

        for(int x = 0; x < signal[0].length; x++)
        {
            buffer.putShort((short)(signal[0][x] * 16000));
            buffer.putShort((short)(signal[1][x] * 16000));
        }

        Path path = mDirectory.resolve("20261222_120000_145670000_DSTAR_baseband.wav");
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 2, true, false);

        try(AudioInputStream stream = new AudioInputStream(new ByteArrayInputStream(buffer.array()), format,
            signal[0].length))
        {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, path.toFile());
        }

        return path;
    }

    private static void assertMessages(List<MessagePackage> packages)
    {
        List<IMessage> messages = packages.stream().map(MessagePackage::getMessage).toList();
        assertTrue(messages.stream().anyMatch(m -> m instanceof HeaderMessage header && header.isValid()), "header");
        assertEquals(DSTARTestSignal.FRAMES + 1, messages.stream().filter(VoiceFrame.class::isInstance).count());
        assertTrue(messages.stream().anyMatch(m -> m instanceof TextMessage text &&
            text.getText().equals(DSTARTestSignal.TEXT)), "text");
    }

    @Test
    void loadsWavAndBitsRecordings() throws Exception
    {
        Path wav = createWav();
        assertMessages(new DSTARViewer.Processor(wav.toFile()).load(true));

        DSTARViewer.Processor processor = new DSTARViewer.Processor(wav.toFile());
        assertMessages(processor.load(false));

        Path bits = mDirectory.resolve("20261222_120000_145670000_4800BPS_DSTAR.bits");
        Files.write(bits, processor.getBitstream());
        assertMessages(new DSTARViewer.Processor(bits.toFile()).load(false));
    }
}
