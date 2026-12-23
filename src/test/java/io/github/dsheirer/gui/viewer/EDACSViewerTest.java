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

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.channel.state.State;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.EDACSTestFrames;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.edacs.message.provoice.VoiceMessage;
import io.github.dsheirer.module.decode.edacs.message.standard.StandardGroupCall;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Loads EDACS .wav and .bits recordings as the message recording viewer does.  The recordings are synthesized.
 */
class EDACSViewerTest
{
    private static final int SAMPLE_RATE = 50000;
    private static final int CALL_FRAMES = 100;
    private static final long CONTROL_SYNC = 0x555557125555L;

    /** The ProVoice sync pattern as symbols, where a 3 is a positive deviation */
    private static final String PROVOICE_SYNC = "13131333111311311133113311331133";

    @TempDir
    Path mDirectory;

    /**
     * Appends control channel frames, with one bits as a negative deviation.
     */
    private static void control(List<Boolean> bits, int word1, int word2, int count)
    {
        CorrectedBinaryMessage words = EDACSTestFrames.control(word1, word2);

        for(int frame = 0; frame < count; frame++)
        {
            for(int x = 47; x >= 0; x--)
            {
                bits.add(((CONTROL_SYNC >> x) & 1) == 1);
            }

            for(int x = 0; x < 240; x++)
            {
                bits.add(words.get(x));
            }
        }
    }

    /**
     * Two calls, one after the other, on the same LCN from different radios.
     */
    private static List<Boolean> calls(Addressing addressing)
    {
        List<Boolean> bits = new ArrayList<>();

        for(int source : new int[]{101, 102})
        {
            if(addressing == Addressing.STANDARD)
            {
                control(bits, (2 << 25) | (5 << 12) | 457, source << 17, CALL_FRAMES);
            }
            else
            {
                control(bits, (0x03 << 23) | (5 << 17) | 457, source, CALL_FRAMES);
            }
        }

        control(bits, 0, 0, 1);
        return bits;
    }

    private Path bits(String name, List<Boolean> bits) throws Exception
    {
        byte[] bytes = new byte[bits.size() / 8];

        for(int x = 0; x < bytes.length * 8; x++)
        {
            if(bits.get(x))
            {
                bytes[x / 8] |= (byte)(0x80 >> (x % 8));
            }
        }

        return Files.write(mDirectory.resolve("20261223_120000_853900000_" + name + ".bits"), bytes);
    }

    private Path wav(String name, List<Boolean> bits, SignalRate rate) throws Exception
    {
        int length = (int)((double)bits.size() * SAMPLE_RATE / rate.getSymbolRate());
        ByteBuffer buffer = ByteBuffer.allocate(length * 4).order(ByteOrder.LITTLE_ENDIAN);
        double phase = 0;

        for(int x = 0; x < length; x++)
        {
            boolean bit = bits.get(Math.min((int)(x * rate.getSymbolRate() / SAMPLE_RATE), bits.size() - 1));
            phase += 2 * Math.PI * (bit ? -1 : 1) * rate.getNominalDeviation() / SAMPLE_RATE;
            buffer.putShort((short)(Math.cos(phase) * 16000));
            buffer.putShort((short)(Math.sin(phase) * 16000));
        }

        Path path = mDirectory.resolve("20261223_120000_853900000_" + name + "_baseband.wav");

        try(AudioInputStream stream = new AudioInputStream(new ByteArrayInputStream(buffer.array()),
            new AudioFormat(SAMPLE_RATE, 16, 2, true, false), length))
        {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, path.toFile());
        }

        return path;
    }

    private static DecodeConfigEDACS config(Addressing addressing, SignalRate rate)
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setAddressing(addressing);
        config.setSignalRate(rate);
        config.setLcnFrequencies("851175000,851225000,851425000,851475000,851937500");
        return config;
    }

    private static void assertCalls(List<MessagePackage> packages, Class<?> type, SignalRate rate, String description)
    {
        List<IMessage> messages = packages.stream().map(MessagePackage::getMessage).filter(type::isInstance).toList();
        assertTrue(messages.size() >= 2 * CALL_FRAMES - 3, description + " messages: " + messages.size());

        //Each radio's call starts the traffic channel once
        assertEquals(2, packages.stream().filter(p -> p.getChannelStartProcessingRequest() != null).count(),
            description + " channel starts");
        assertEquals(State.CONTROL, packages.getLast().getChannelState(), description);

        //The message times are the times in the recording
        long start = RecordingReader.getStartTimestamp(new java.io.File("20261223_120000_853900000.bits"));
        double duration = 2 * CALL_FRAMES * 288 * 1000.0 / rate.getSymbolRate();
        assertEquals(duration, messages.getLast().getTimestamp() - start, 250, description + " duration");
    }

    @Test
    void loadsControlChannelRecordings() throws Exception
    {
        for(Addressing addressing : Addressing.values())
        {
            Class<?> type = addressing == Addressing.STANDARD ? StandardGroupCall.class : DigitalGroupCall.class;
            List<Boolean> bits = calls(addressing);

            for(SignalRate rate : SignalRate.values())
            {
                String name = addressing.name() + "_" + rate.name();
                Path bitsFile = bits(name, bits);
                assertCalls(new EDACSViewer.Processor(bitsFile.toFile(), config(addressing, rate), false).load(false),
                    type, rate, name + " bits");

                Path wav = wav(name, bits, rate);
                assertCalls(new EDACSViewer.Processor(wav.toFile(), config(addressing, rate), false).load(true), type,
                    rate, name + " wav decoder messages");

                EDACSViewer.Processor processor = new EDACSViewer.Processor(wav.toFile(), config(addressing, rate),
                    false);
                assertCalls(processor.load(false), type, rate, name + " wav bitstream");
                assertEquals(bits.size() / 8.0, processor.getBitstream().length, 4, "the whole bitstream is provided");
            }
        }
    }

    @Test
    void loadsAProVoiceRecording() throws Exception
    {
        List<Boolean> bits = new ArrayList<>();
        CorrectedBinaryMessage frame = EDACSTestFrames.proVoice(0x2175, 0x6969696969696969L);

        for(int x = 0; x < 20; x++)
        {
            //The recorded bit stream has a one for a negative deviation, and a ProVoice frame a one for a positive
            for(int y = 0; y < 768; y++)
            {
                boolean positive = y < 32 ? PROVOICE_SYNC.charAt(y) == '3' : frame.get(y);
                bits.add(!positive);
            }
        }

        DecodeConfigEDACS config = config(Addressing.EXTENDED, SignalRate.WIDEBAND);
        Path file = bits("PROVOICE", bits);
        List<MessagePackage> packages = new EDACSViewer.Processor(file.toFile(), config, true).load(false);
        assertEquals(19, packages.stream().filter(p -> p.getMessage() instanceof VoiceMessage).count());
        assertEquals(State.CALL, packages.getLast().getChannelState());
    }
}
