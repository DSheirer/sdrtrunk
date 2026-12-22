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

import io.github.dsheirer.module.decode.tetrapol.coding.Interleaver;
import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameDecoder;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the TETRAPOL channel decoding chain against an independent transmitter built from the specification.
 */
public class FrameDecoderTest
{
    private static final int[] SCRAMBLING_PARAMETERS = {0, 1, 5, 42, 77, 126, 127};

    private static boolean[] random(Random random, int length)
    {
        boolean[] bits = new boolean[length];

        for(int x = 0; x < length; x++)
        {
            bits[x] = random.nextBoolean();
        }

        return bits;
    }

    @Test
    public void interleaverTablesArePermutations()
    {
        for(Band band : Band.values())
        {
            for(boolean voice : new boolean[]{false, true})
            {
                int[] table = Interleaver.getTable(band, voice);
                assertEquals(152, table.length);
                boolean[] used = new boolean[152];

                for(int value : table)
                {
                    assertFalse(used[value], band + " voice:" + voice + " duplicate:" + value);
                    used[value] = true;
                }
            }
        }
    }

    @Test
    public void dataFrames()
    {
        Random random = new Random(1234);

        for(Band band : Band.values())
        {
            FrameDecoder decoder = new FrameDecoder(band);

            for(int scr : SCRAMBLING_PARAMETERS)
            {
                TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(band, scr);

                for(int trial = 0; trial < 10; trial++)
                {
                    boolean[] payload = random(random, Frame.DATA_PAYLOAD_LENGTH);
                    float[] soft = TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatData(payload)));
                    Frame frame = decoder.decode(soft, scr, false, 0);
                    assertTrue(frame.isValid(), band + " scr:" + scr + " trial:" + trial);
                    assertTrue(frame.isData());
                    assertArrayEquals(payload, frame.getPayload());
                    assertEquals(0, frame.getCorrectedBitCount());
                }
            }
        }
    }

    @Test
    public void voiceFrames()
    {
        Random random = new Random(5678);

        for(Band band : Band.values())
        {
            FrameDecoder decoder = new FrameDecoder(band);

            for(int scr : SCRAMBLING_PARAMETERS)
            {
                TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(band, scr);

                for(int trial = 0; trial < 10; trial++)
                {
                    boolean[] payload = random(random, Frame.VOICE_PAYLOAD_LENGTH);
                    float[] soft = TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatVoice(payload)));
                    Frame frame = decoder.decode(soft, scr, true, 0);
                    assertTrue(frame.isValid(), band + " scr:" + scr + " trial:" + trial);
                    assertTrue(frame.isVoice());
                    assertArrayEquals(payload, frame.getPayload());
                }
            }
        }
    }

    @Test
    public void dataFrameErrorCorrection()
    {
        Random random = new Random(42);

        for(Band band : Band.values())
        {
            FrameDecoder decoder = new FrameDecoder(band);
            TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(band, 42);

            for(int trial = 0; trial < 20; trial++)
            {
                boolean[] payload = random(random, Frame.DATA_PAYLOAD_LENGTH);
                float[] soft = TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatData(payload)));

                //Two widely separated symbol errors in the scrambled section
                int a = 8 + random.nextInt(70);
                int b = a + 40 + random.nextInt(40);

                if(band == Band.UHF)
                {
                    soft[a] = -soft[a];
                    soft[b] = -soft[b];
                }
                else
                {
                    //VHF integrates hard decisions: a symbol error inverts all following bits.  A pair of adjacent
                    //symbol errors creates a single formatted bit error.
                    soft[a] = -soft[a];
                    soft[a + 1] = -soft[a + 1];
                }

                Frame frame = decoder.decode(soft, 42, false, 0);
                assertTrue(frame.isValid(), band + " trial:" + trial);
                assertArrayEquals(payload, frame.getPayload());
                assertTrue(frame.getCorrectedBitCount() > 0);
            }
        }
    }

    @Test
    public void scramblingParameterDetection()
    {
        Random random = new Random(99);

        for(Band band : Band.values())
        {
            FrameDecoder decoder = new FrameDecoder(band);

            for(int scr : SCRAMBLING_PARAMETERS)
            {
                TetrapolTestTransmitter transmitter = new TetrapolTestTransmitter(band, scr);
                int[] counts = new int[128];

                for(int trial = 0; trial < 32; trial++)
                {
                    boolean[] payload = random(random, Frame.DATA_PAYLOAD_LENGTH);
                    float[] soft = TetrapolTestTransmitter.toSoft(transmitter.modulate(transmitter.formatData(payload)));
                    boolean[] valid = new boolean[128];
                    decoder.findScramblingParameters(soft, false, valid);

                    for(int x = 0; x < 128; x++)
                    {
                        if(valid[x])
                        {
                            counts[x]++;
                        }
                    }
                }

                assertEquals(32, counts[scr], band + " scr:" + scr);

                for(int x = 0; x < 128; x++)
                {
                    if(x != scr)
                    {
                        assertTrue(counts[x] < 26, band + " scr:" + scr + " false scr:" + x + " count:" + counts[x]);
                    }
                }
            }
        }
    }
}
