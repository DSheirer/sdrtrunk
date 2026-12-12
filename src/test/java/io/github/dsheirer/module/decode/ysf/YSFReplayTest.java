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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.audio.codec.mbe.MBECallSequence;
import io.github.dsheirer.dsp.symbol.Dibit;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.audio.YSFCallSequenceRecorder;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.voice.YSFVoice;
import io.github.dsheirer.module.decode.ysf.sync.YSFSyncDetector;
import io.github.dsheirer.settings.Settings;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Replays real YSF frames (sync + test vector payload) as hard dibits through the framer's hard sync detection, as
 * the message recording viewer does for .bits recordings, and through the MBE call sequence recorder.
 */
public class YSFReplayTest
{
    private static final Dibit[] DIBITS = {Dibit.D00_PLUS_1, Dibit.D01_PLUS_3, Dibit.D10_MINUS_1, Dibit.D11_MINUS_3};

    /**
     * Frames in transmission order: header, voice with source callsign, voice, terminator.
     */
    private static final String[] TRANSMISSION = {YSFTestVectors.KD0WY_HEADER, YSFTestVectors.KD0WY_SOURCE,
        YSFTestVectors.KD0WY_DT1, YSFTestVectors.KD0WY_TERMINATOR};

    private static void replay(YSFMessageFramer framer, String... payloads)
    {
        //Leading idle so that the first sync isn't at the start of the stream
        for(int x = 0; x < 50; x++)
        {
            framer.processWithHardSyncDetection(Dibit.D00_PLUS_1);
        }

        for(String payload : payloads)
        {
            String frame = String.format("%010X", YSFSyncDetector.SYNC_PATTERN) + payload;

            for(char c : frame.toCharArray())
            {
                int nibble = Character.digit(c, 16);
                framer.processWithHardSyncDetection(DIBITS[(nibble >> 2) & 3]);
                framer.processWithHardSyncDetection(DIBITS[nibble & 3]);
            }
        }

        //Trailing idle so the final frame is dispatched
        for(int x = 0; x < 500; x++)
        {
            framer.processWithHardSyncDetection(Dibit.D00_PLUS_1);
        }
    }

    private static List<IMessage> decode(String... payloads)
    {
        List<IMessage> messages = new ArrayList<>();
        YSFMessageProcessor processor = new YSFMessageProcessor();
        processor.setMessageListener(messages::add);
        YSFMessageFramer framer = new YSFMessageFramer(processor);
        framer.setTimestamp(1_000_000L);
        replay(framer, payloads);
        return messages;
    }

    @Test
    public void hardSyncReplayDecodesFrames()
    {
        List<YSFMessage> ysf = decode(TRANSMISSION).stream().filter(YSFMessage.class::isInstance)
            .map(YSFMessage.class::cast).toList();
        assertEquals(TRANSMISSION.length, ysf.stream().mapToLong(YSFMessage::getTimestamp).distinct().count(),
            "messages from each replayed frame");
        assertTrue(ysf.stream().anyMatch(YSFVoice.class::isInstance), "voice decoded");
        assertTrue(ysf.stream().allMatch(m -> m.getFrameInformation().isValid()), "FICH valid for every frame");
    }

    @Test
    public void callSequenceRecorderCapturesTransmission()
    {
        List<MBECallSequence> written = new ArrayList<>();
        YSFCallSequenceRecorder recorder = new YSFCallSequenceRecorder(new Settings(), 147315000, "SYSTEM", "SITE")
        {
            @Override
            protected void writeCallSequence(MBECallSequence sequence)
            {
                written.add(sequence);
            }
        };

        for(IMessage message : decode(TRANSMISSION))
        {
            recorder.receive(message);
        }

        recorder.stop();

        assertEquals(1, written.size(), "one call sequence for the transmission, written at the terminator");
        MBECallSequence sequence = written.get(0);
        assertEquals("YSF", sequence.getProtocol());
        assertEquals("KD0WY", sequence.getFromIdentifier());
        assertEquals(YSFCallSequenceRecorder.CALL_TYPE_HALF_RATE, sequence.getCallType());
        assertTrue(sequence.hasAudio());
        assertFalse(sequence.getVoiceFrames().isEmpty());
    }
}
