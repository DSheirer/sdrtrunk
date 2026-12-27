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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.wave.ComplexWaveSource;
import java.io.File;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Iterator;

/**
 * Development harness: decodes a TETRAPOL baseband recording and reports frame and message statistics.
 *
 * Arguments: recording path, optional 'verbose' to print each frame, optional 'messages' to print each message.
 */
public class TetrapolRecordingHarness
{
    @org.junit.jupiter.api.Test
    public void decodeRecording() throws Exception
    {
        String path = System.getenv().getOrDefault("TETRAPOL_RECORDING",
            "D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav");
        org.junit.jupiter.api.Assumptions.assumeTrue(new File(path).exists());
        main(new String[]{path, System.getenv().getOrDefault("TETRAPOL_HARNESS_MODE", "")});
    }

    public static void main(String[] args) throws Exception
    {
        String path = args.length > 0 ? args[0] : "D:/Recordings/TETRAPOL/20240117_164007_393440000_extract_baseband.wav";
        boolean verbose = args.length > 1 && args[1].equalsIgnoreCase("verbose");
        boolean printMessages = verbose || (args.length > 1 && args[1].equalsIgnoreCase("messages"));

        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        TetrapolDecoder decoder = new TetrapolDecoder(config);
        int[] counts = new int[6];
        TetrapolDecoderState decoderState = new TetrapolDecoderState();
        List<IDecodeEvent> events = new ArrayList<>();
        decoderState.addDecodeEventListener(events::add);
        java.util.Map<String,Integer> states = new java.util.TreeMap<>();
        decoderState.setDecoderStateListener(event -> states.merge(event.getEvent() + " " + event.getState(), 1,
            Integer::sum));
        decoderState.start();
        ByteArrayOutputStream bitstream = new ByteArrayOutputStream();
        decoder.setBufferListener(buffer -> bitstream.write(buffer.array(), 0, buffer.array().length));
        decoder.setMessageListener((IMessage message) -> {
            counts[4]++;
            decoderState.receive(message);
            if(message.isValid())
            {
                counts[5]++;
            }
            if(printMessages)
            {
                System.out.println(message);
            }
        });
        decoder.start();
        decoder.getMessageFramer().setFrameListener((Frame frame) -> {
            counts[0]++;
            if(frame.isValid())
            {
                counts[frame.isVoice() ? 2 : 1]++;
            }
            else
            {
                counts[3]++;
            }
            if(verbose)
            {
                System.out.println(frame);
            }
        });

        try(ComplexWaveSource source = new ComplexWaveSource(new File(path), false))
        {
            source.setListener(buffer -> {
                Iterator<ComplexSamples> it = buffer.iterator();

                while(it.hasNext())
                {
                    decoder.receive(it.next());
                }
            });
            source.start();
            decoder.setSampleRate(source.getSampleRate());

            while(true)
            {
                source.next(2048, true);
            }
        }
        catch(IOException ioe)
        {
            //End of recording
        }

        System.out.println("Frames: " + counts[0] + " Valid Data: " + counts[1] + " Valid Voice: " + counts[2] +
            " Invalid: " + counts[3] + " SCR: " + decoder.getMessageFramer().getScramblingCode() +
            " Inverted: " + decoder.getFrameSynchronizer().isInverted() + " Messages: " + counts[4] +
            " Valid Messages: " + counts[5]);

        long callEvents = events.stream().filter(e -> e.getEventType().name().startsWith("CALL")).distinct().count();
        System.out.println("Decode Events: " + events.size() + " Distinct Call Events: " + callEvents);
        System.out.println("Decoder State Events: " + states);
        System.out.println(decoderState.getActivitySummary());

        //Replay the recorded bitstream through the .bits framer used by the message viewer
        decoder.dispose();
        int[] replay = new int[2];
        TetrapolBitStreamFramer framer = new TetrapolBitStreamFramer(new DecodeConfigTetrapol());
        framer.setFrequency(393_440_000L);
        framer.setMessageListener(message -> {
            replay[0]++;
            if(message.isValid())
            {
                replay[1]++;
            }
        });
        framer.process(ByteBuffer.wrap(bitstream.toByteArray()));
        System.out.println("Bitstream: " + bitstream.size() + " bytes Replayed Messages: " + replay[0] +
            " Valid: " + replay[1]);
    }
}
