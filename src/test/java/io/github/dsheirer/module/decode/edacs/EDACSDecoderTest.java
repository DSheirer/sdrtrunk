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

package io.github.dsheirer.module.decode.edacs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.message.ea.DigitalGroupCall;
import io.github.dsheirer.module.decode.edacs.message.ea.EDACSExtendedAddressingMessage;
import io.github.dsheirer.source.SourceEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the control channel decoder against a synthesized demodulated signal: 9600 baud two-level data at 5 samples
 * per symbol, one 288-bit frame after another.
 */
class EDACSDecoderTest
{
    private static final long SYNC = 0x555557125555L;
    private static final int SYNC_LENGTH = 48;
    private static final int FRAME_LENGTH = SYNC_LENGTH + EDACSExtendedAddressingMessage.FRAME_LENGTH;
    private static final int SAMPLES_PER_SYMBOL = EDACSTestFrames.SAMPLES_PER_SYMBOL;
    private static final int FRAMES = 50;

    /** Digital (ProVoice) group call assignment: MT1 0x03, LCN 5, talkgroup 1234 */
    private static final int DIGITAL_GROUP_CALL = (0x03 << 23) | (5 << 17) | 1234;

    /** Second word of a group call: source radio 5678 */
    private static final int SOURCE = 5678;

    /**
     * Creates the bits of a control channel frame: the sync pattern, then the two words.
     */
    private static boolean[] frame(int word1, int word2)
    {
        boolean[] bits = new boolean[FRAME_LENGTH];

        for(int x = 0; x < SYNC_LENGTH; x++)
        {
            bits[x] = ((SYNC >> (SYNC_LENGTH - 1 - x)) & 1) == 1;
        }

        CorrectedBinaryMessage words = EDACSTestFrames.control(word1, word2);

        for(int x = 0; x < EDACSExtendedAddressingMessage.FRAME_LENGTH; x++)
        {
            bits[SYNC_LENGTH + x] = words.get(x);
        }

        return bits;
    }

    /**
     * Converts repeated frames to demodulated samples.  A negative deviation is a one bit.
     * @param frame bits
     * @param frames number of times to repeat the frame
     * @param leadingSamples before the first frame, so that the symbols can start on any of the 5 sample phases
     * @param offset to add to each sample, as a carrier offset does
     */
    private static float[] samples(boolean[] frame, int frames, int leadingSamples, float offset)
    {
        return samples(frame, frames, leadingSamples, offset, false);
    }

    private static float[] samples(boolean[] frame, int frames, int leadingSamples, float offset, boolean positiveOne)
    {
        //The frames are followed by the next sync pattern, as they are on a control channel.  The decoder holds a
        //message for a few symbols after its frame, in case an overlapping frame decodes a better one.
        boolean[] bits = new boolean[frames * frame.length + SYNC_LENGTH];

        for(int x = 0; x < bits.length; x++)
        {
            bits[x] = frame[x % frame.length];
        }

        return EDACSTestFrames.samples(bits, leadingSamples, positiveOne, offset);
    }

    private static List<IMessage> decode(float[] samples, boolean esk)
    {
        List<IMessage> messages = new ArrayList<>();
        EDACSDecoder decoder = new EDACSDecoder(esk);
        decoder.setMessageListener(messages::add);
        decoder.process(samples);
        return messages;
    }

    @Test
    void decodesEachFrameOnceOnAnySamplePhase()
    {
        boolean[] frame = frame(DIGITAL_GROUP_CALL, SOURCE);

        for(int phase = 0; phase < SAMPLES_PER_SYMBOL; phase++)
        {
            List<IMessage> messages = decode(samples(frame, FRAMES, phase, 0), false);
            assertEquals(FRAMES, messages.size(), "messages with the symbols starting on sample phase " + phase);

            for(IMessage message : messages)
            {
                DigitalGroupCall call = assertInstanceOf(DigitalGroupCall.class, message);
                assertTrue(call.isValid());
                assertEquals(5, call.getLcn());
                assertEquals(1234, call.getGroup().getValue());
                assertEquals(5678, call.getSource().getValue());
            }
        }
    }

    @Test
    void decodesEitherPolarity()
    {
        //A positive deviation as a one bit inverts every symbol, which the inverted sync pattern identifies
        List<IMessage> messages = decode(samples(frame(DIGITAL_GROUP_CALL, SOURCE), FRAMES, 0, 0, true), false);
        assertEquals(FRAMES, messages.size());
        DigitalGroupCall call = assertInstanceOf(DigitalGroupCall.class, messages.getFirst());
        assertEquals(1234, call.getGroup().getValue());
        assertEquals(5678, call.getSource().getValue());
    }

    @Test
    void decodesAnEskControlChannel()
    {
        //These frames are masked by this test, not captured from an ESK system
        int mask = EDACSTestFrames.ESK_MASK;
        List<IMessage> messages = decode(samples(frame(DIGITAL_GROUP_CALL ^ mask, SOURCE ^ mask), FRAMES, 0, 0), true);
        assertEquals(FRAMES, messages.size());
        assertEquals(1234, assertInstanceOf(DigitalGroupCall.class, messages.getFirst()).getGroup().getValue());
    }

    /**
     * Flips the same bit in the first and third copies of a word, which outvotes the second copy.
     */
    private static void flipTwoCopies(boolean[] frame, int wordStart, int bit)
    {
        frame[SYNC_LENGTH + wordStart + bit] = !frame[SYNC_LENGTH + wordStart + bit];
        frame[SYNC_LENGTH + wordStart + 80 + bit] = !frame[SYNC_LENGTH + wordStart + 80 + bit];
    }

    @Test
    void correctsTwoBitErrorsInAWord()
    {
        //Two bits wrong in two of the three copies of each word: the combined copies have two bit errors in each word
        boolean[] frame = frame(DIGITAL_GROUP_CALL, SOURCE);
        flipTwoCopies(frame, 0, 3);
        flipTwoCopies(frame, 0, 30);
        flipTwoCopies(frame, 120, 7);
        flipTwoCopies(frame, 120, 38);
        List<IMessage> messages = decode(samples(frame, FRAMES, 0, 0), false);
        assertEquals(FRAMES, messages.size());

        for(IMessage message : messages)
        {
            DigitalGroupCall call = assertInstanceOf(DigitalGroupCall.class, message);
            assertEquals(1234, call.getGroup().getValue());
            assertEquals(5678, call.getSource().getValue());
        }
    }

    @Test
    void doesNotSendAFrameWithMoreErrorsThanTheParityCheckCorrects()
    {
        boolean[] frame = frame(DIGITAL_GROUP_CALL, SOURCE);
        flipTwoCopies(frame, 0, 3);
        flipTwoCopies(frame, 0, 17);
        flipTwoCopies(frame, 0, 30);
        assertEquals(0, decode(samples(frame, FRAMES, 0, 0), false).size());
    }

    /**
     * Combined values of the 3 copies of each bit of a word: all reliable (3), with the listed bits at a value.
     */
    private static float[] sums(float value, int... bits)
    {
        float[] sums = new float[40];
        Arrays.fill(sums, 3f);

        for(int bit : bits)
        {
            sums[bit] = value;
        }

        return sums;
    }

    @Test
    void correctsOnlyTheLeastReliableBitsOfAWordWithFewUnreliableBits()
    {
        long error = 1L << (39 - 3);

        //The corrected bit is the least reliable bit
        float[] sums = sums(0.5f, 3);
        assertTrue(EDACSMessageFramer.isCorrectable(error, sums));

        //Six other bits are less reliable than the corrected bit
        sums = sums(0.2f, 10, 11, 12, 13, 14, 15);
        sums[3] = 0.5f;
        assertFalse(EDACSMessageFramer.isCorrectable(error, sums));

        //The corrected bit is the least reliable bit, but 10 bits of the word are unreliable (below 1)
        sums = sums(0.8f, 10, 11, 12, 13, 14, 15, 16, 17, 18);
        sums[3] = 0.1f;
        assertFalse(EDACSMessageFramer.isCorrectable(error, sums));

        //9 unreliable bits is the most a correctable word can have
        sums = sums(0.8f, 10, 11, 12, 13, 14, 15, 16, 17);
        sums[3] = 0.1f;
        assertTrue(EDACSMessageFramer.isCorrectable(error, sums));
    }

    @Test
    void requestsAFrequencyCorrectionThatOpposesTheCarrierOffset()
    {
        //The decoder's samples are radians per sample: at 48 kHz an offset of 0.05 is 0.05 * 48000 / (2 * PI) = 382 Hz
        float offset = 0.05f;
        List<Long> corrections = new ArrayList<>();
        EDACSDecoder decoder = new EDACSDecoder(false);
        decoder.setSourceEventListener(event -> {
            if(event.getEvent() == SourceEvent.Event.REQUEST_FREQUENCY_CORRECTION)
            {
                corrections.add(event.getValue().longValue());
            }
        });
        decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(48000.0));
        decoder.process(samples(frame(DIGITAL_GROUP_CALL, SOURCE), FRAMES, 0, offset));
        assertTrue(corrections.size() >= FRAMES - 1, "a correction request for each message");
        assertEquals(-382, corrections.getLast(), 2);
    }

}
