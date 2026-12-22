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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog.Bandwidth;
import io.github.dsheirer.module.decode.aprs.APRSTestPackets;
import io.github.dsheirer.module.decode.aprs.message.PositionReport;
import io.github.dsheirer.module.decode.event.DecodeEventType;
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
 * Tests the APRS message viewer's processing of bitstream and baseband recordings
 */
public class APRSViewerTest
{
    private static final String PACKET = "N0CALL-9>APRS,WIDE1-1:!6253.52N/02739.47E>036/010";

    @TempDir
    private Path mFolder;

    private static String symbols()
    {
        byte[] frame = APRSTestPackets.frame(PACKET);
        byte[] second = APRSTestPackets.frame("N0CALL-8>APRS:!6253.52N/02739.47E>036/010");
        return APRSTestPackets.symbols(30, frame, second) + "10".repeat(20);
    }

    private static void check(List<MessagePackage> packages)
    {
        List<MessagePackage> messages = packages.stream().filter(p -> p.getMessage() != null).toList();
        assertEquals(2, messages.size());
        IMessage message = messages.getFirst().getMessage();
        assertInstanceOf(PositionReport.class, message);
        assertEquals("[POSITION]", "[" + ((PositionReport)message).getMessageType() + "]");
        assertFalse(messages.getFirst().getDecodeEvents().isEmpty());
        assertEquals(DecodeEventType.GPS, messages.getFirst().getDecodeEvents().getFirst().getEventType());
    }

    @Test
    void bitstreamRecording() throws Exception
    {
        String symbols = symbols();
        byte[] bytes = new byte[symbols.length() / 8];

        for(int x = 0; x < bytes.length; x++)
        {
            bytes[x] = (byte)Integer.parseInt(symbols.substring(x * 8, x * 8 + 8), 2);
        }

        Path file = mFolder.resolve("20260101_120000_test_APRS.bits");
        Files.write(file, bytes);
        check(new APRSViewer.Processor(file.toFile(), Bandwidth.BW_25_0).load(false));
    }

    /**
     * FM modulated 50 kHz I/Q recording with 3 kHz deviation and a 500 Hz carrier frequency error.
     */
    @Test
    void basebandRecording() throws Exception
    {
        String symbols = symbols();
        double sampleRate = 50000;
        int lead = 10000;
        int length = (int)(symbols.length() * sampleRate / 1200) + 2 * lead;
        ByteBuffer buffer = ByteBuffer.allocate(length * 4).order(ByteOrder.LITTLE_ENDIAN);
        double tonePhase = 0;
        double phase = 0;

        for(int x = 0; x < length; x++)
        {
            int symbol = Math.floorDiv((int)((x - lead) * 1200.0 / sampleRate * 1000), 1000);
            double audio = 0;

            if(x >= lead && symbol < symbols.length())
            {
                tonePhase += 2 * Math.PI * (symbols.charAt(symbol) == '1' ? 1200 : 2200) / sampleRate;
                audio = Math.sin(tonePhase);
            }

            phase += 2 * Math.PI * (500 + 3000 * audio) / sampleRate;
            buffer.putShort((short)(16000 * Math.cos(phase)));
            buffer.putShort((short)(16000 * Math.sin(phase)));
        }

        Path file = mFolder.resolve("20260101_120000_test_baseband.wav");
        AudioFormat format = new AudioFormat((float)sampleRate, 16, 2, true, false);
        AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(buffer.array()), format, length),
            AudioFileFormat.Type.WAVE, file.toFile());

        for(boolean useDecoderMessages : new boolean[] {true, false})
        {
            check(new APRSViewer.Processor(file.toFile(), Bandwidth.BW_25_0).load(useDecoderMessages));
        }
    }
}
