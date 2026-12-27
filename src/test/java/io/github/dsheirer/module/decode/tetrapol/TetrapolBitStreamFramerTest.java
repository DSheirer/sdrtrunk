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
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.Cause;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.CauseTsdu;
import io.github.dsheirer.module.decode.tetrapol.message.tsdu.TsduType;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests framing of a demodulated bitstream (.bits recording) into messages, using an HDLC frame captured from a
 * traffic channel: UI frame to all stations carrying a datagram with D_GROUP_IDLE cause VOICE INACTIVITY.
 */
public class TetrapolBitStreamFramerTest
{
    /**
     * HDLC frame octets in field order (most significant bit first), including the FCS.
     */
    private static final int[] GROUP_IDLE_FRAME = {0x7F, 0xFF, 0x03, 0x05, 0x58, 0x12, 0x89, 0xC8};

    private static boolean[] payload(int[] octets)
    {
        boolean[] payload = new boolean[68];

        //Flag number 0 (single block), octets transmitted least significant bit first, ASB 00
        for(int octet = 0; octet < 8; octet++)
        {
            for(int bit = 0; bit < 8; bit++)
            {
                payload[2 + octet * 8 + bit] = ((octets[octet] >> bit) & 1) == 1;
            }
        }

        return payload;
    }

    private static byte[] pack(List<Boolean> bits)
    {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();

        for(int x = 0; x + 8 <= bits.size(); x += 8)
        {
            int value = 0;

            for(int y = 0; y < 8; y++)
            {
                value = (value << 1) | (bits.get(x + y) ? 1 : 0);
            }

            stream.write(value);
        }

        return stream.toByteArray();
    }

    private List<IMessage> run(Band band, int scramblingCode, boolean automatic, int frameCount,
                               boolean varied)
    {
        TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(band, scramblingCode);
        List<Boolean> bits = new ArrayList<>();

        Random random = new Random(42);

        for(int frame = 0; frame < frameCount; frame++)
        {
            //Odd frames carry random single block data so that the scrambling detection sees varied content
            boolean[] payload = payload(GROUP_IDLE_FRAME);

            if(varied && (frame % 2 == 1))
            {
                for(int x = 2; x < 66; x++)
                {
                    payload[x] = random.nextBoolean();
                }
            }

            for(boolean bit : transmitter.modulate(transmitter.formatData(payload)))
            {
                bits.add(bit);
            }
        }

        DecodeConfigTetrapol config = new DecodeConfigTetrapol();
        config.setBand(band);
        config.setScramblingCode(automatic ? DecodeConfigTetrapol.SCRAMBLING_CODE_AUTOMATIC : scramblingCode);
        TetrapolBitStreamFramer framer = new TetrapolBitStreamFramer(config);
        List<IMessage> messages = new ArrayList<>();
        framer.setMessageListener(messages::add);
        framer.setStartTimestamp(1000);
        framer.process(ByteBuffer.wrap(pack(bits)));
        return messages;
    }

    private static long countGroupIdle(List<IMessage> messages)
    {
        return messages.stream().filter(m -> m instanceof CauseTsdu tsdu && tsdu.isValid() &&
            tsdu.getTsduType() == TsduType.D_GROUP_IDLE && tsdu.getCause() == Cause.fromValue(0x12)).count();
    }

    @Test
    public void fixedScramblingCode()
    {
        for(Band band : Band.values())
        {
            List<IMessage> messages = run(band, 104, false, 20, false);
            assertFalse(messages.isEmpty(), band + " produced no messages");
            //Every frame is decoded, including the 2 frames that precede sync acquisition
            assertEquals(20, countGroupIdle(messages), band + " messages: " + messages);
        }
    }

    @Test
    public void automaticScramblingCode()
    {
        List<IMessage> messages = run(Band.UHF, 104, true, 80, true);
        //Frames received while the scrambling code is detected are buffered and decoded after the lock, so all 40 of
        //the transmitted group idle frames are decoded
        assertEquals(40, countGroupIdle(messages), "Messages: " + messages.size() + " " + messages);
    }
}
