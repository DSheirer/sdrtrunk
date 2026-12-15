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

package io.github.dsheirer.module.decode.squelch.dcs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the DCS decoder in auxiliary decoder mode, where it reports detected codes to its message listener
 */
public class DCSDecoderTest
{
    private static final double SAMPLE_RATE = 8000.0;
    private static final double BAUD_RATE = 134.4;

    /**
     * 8 kHz audio of the code's 23-bit codeword repeated as NRZ symbols, most significant bit first
     */
    private static float[] synthesize(DCSCode code, double seconds)
    {
        int word = code.getValue();
        float[] audio = new float[(int)(SAMPLE_RATE * seconds)];

        for(int x = 0; x < audio.length; x++)
        {
            int bit = (int)(x * BAUD_RATE / SAMPLE_RATE) % 23;
            audio[x] = ((word >> (22 - bit)) & 1) == 1 ? 0.2f : -0.2f;
        }

        return audio;
    }

    /**
     * Messages from the decoder in auxiliary mode for the audio, in 512 sample buffers
     */
    private static List<DCSMessage> decode(float[] audio)
    {
        DCSDecoder decoder = new DCSDecoder();
        List<DCSMessage> messages = new ArrayList<>();
        decoder.setMessageListener((IMessage message) -> {
            if(message instanceof DCSMessage dcsMessage)
            {
                messages.add(dcsMessage);
            }
        });

        for(int offset = 0; offset + 512 <= audio.length; offset += 512)
        {
            float[] buffer = new float[512];
            System.arraycopy(audio, offset, buffer, 0, 512);
            decoder.receive(buffer);
        }

        return messages;
    }

    @Test
    void reportsTheDetectedCode()
    {
        for(DCSCode code: List.of(DCSCode.I023, DCSCode.I156, DCSCode.N023))
        {
            List<DCSMessage> messages = decode(synthesize(code, 5.0));
            assertFalse(messages.isEmpty(), "No DCS messages for " + code);

            for(DCSMessage message: messages)
            {
                //The message carries the detected code for the decoder state, not a configured code
                assertTrue(message.getDCSCode() == code, "Expected " + code + " but got " + message.getDCSCode());
                assertFalse(message.getMutedStatus(), "Detection message should not be muted");
            }
        }
    }

    @Test
    void reportsNothingForSilence()
    {
        assertTrue(decode(new float[(int)(SAMPLE_RATE * 3)]).isEmpty());
    }
}
