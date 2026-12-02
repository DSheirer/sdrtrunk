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

package io.github.dsheirer.module.decode.moto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.moto.message.AnalogGroupGrant;
import io.github.dsheirer.module.decode.moto.message.MotorolaTypeIIMessageFactory;
import io.github.dsheirer.module.decode.moto.message.SystemStatus;
import io.github.dsheirer.module.decode.moto.message.Words;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests the control channel symbol processor against a synthesized discriminator signal: 3,600 baud two-level data at
 * 5 samples per symbol, one 84-bit word after another.
 */
class MotorolaTypeIISymbolProcessorTest
{
    private static final int SAMPLES_PER_SYMBOL = 5;
    private static final int WORD_LENGTH = 84;
    private static final int COMMAND_SYSTEM_STATUS = 0x3C0;

    //The message factory holds this many words back to assemble messages of more than one word
    private static final int HELD = MotorolaTypeIIMessageFactory.WORDS_REQUIRED - 1;

    /**
     * Creates a stream of system status words, each with its position in the stream as the address.
     */
    private static boolean[] stream(int count)
    {
        boolean[] bits = new boolean[(count + 1) * WORD_LENGTH];

        //One extra word so that the last counted word is followed by a sync pattern
        for(int x = 0; x <= count; x++)
        {
            System.arraycopy(Words.bits(x + 1, false, COMMAND_SYSTEM_STATUS), 0, bits, x * WORD_LENGTH, WORD_LENGTH);
        }

        return bits;
    }

    /**
     * Creates discriminator samples for the bits.
     * @param offset count of idle samples ahead of the first bit, which sets the sample phase of the symbols.
     * @param samplesPerSymbol actual symbol period, to model a transmitter clock that differs from the receiver.
     * @param carrierOffset added to every sample
     */
    private static float[] modulate(boolean[] bits, int offset, double samplesPerSymbol, float carrierOffset)
    {
        float[] samples = new float[offset + (int)(bits.length * samplesPerSymbol)];

        for(int x = offset; x < samples.length; x++)
        {
            int bit = Math.min(bits.length - 1, (int)((x - offset) / samplesPerSymbol));
            samples[x] = (bits[bit] ? 0.5f : -0.5f) + carrierOffset;
        }

        return samples;
    }

    private static List<Integer> decode(MotorolaTypeIIDecoder decoder, float[] samples)
    {
        List<Integer> addresses = new ArrayList<>();
        MotorolaTypeIISymbolProcessor processor = new MotorolaTypeIISymbolProcessor(decoder, message -> {
            if(message instanceof SystemStatus status)
            {
                addresses.add(status.getWord(0).getAddress());
            }
        }, new Bandplan(new DecodeConfigMotorolaTypeII()));
        processor.process(samples);
        return addresses;
    }

    private static List<Integer> decode(float[] samples)
    {
        return decode(new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII()), samples);
    }

    private static void assertInOrderWithoutRepeats(List<Integer> addresses)
    {
        for(int x = 1; x < addresses.size(); x++)
        {
            assertTrue(addresses.get(x) > addresses.get(x - 1), "word " + addresses.get(x) + " follows word " +
                addresses.get(x - 1));
        }
    }

    @Test
    void decodesEveryWordOnceOnEachSamplePhase()
    {
        int count = 100;

        for(int offset = 0; offset < SAMPLES_PER_SYMBOL; offset++)
        {
            List<Integer> addresses = decode(modulate(stream(count), offset, SAMPLES_PER_SYMBOL, 0));
            assertEquals(count - HELD, addresses.size(), "sample phase " + offset);
            assertInOrderWithoutRepeats(addresses);
            assertEquals(1, addresses.get(0));
        }
    }

    @Test
    void followsSymbolClockThatDrifts()
    {
        //200 ppm slips a whole symbol every 5,000 symbols, so this stream crosses every sample phase ten times
        int count = 600;
        List<Integer> addresses = decode(modulate(stream(count), 0, SAMPLES_PER_SYMBOL * 1.0002, 0));
        assertTrue(addresses.size() >= count - HELD - 5, "decoded " + addresses.size() + " of " + count);
        assertInOrderWithoutRepeats(addresses);
    }

    @Test
    void rejectsCorruptedWordAndKeepsTheWordsEitherSideOfIt()
    {
        int count = 60;
        int corrupted = 30;
        boolean[] bits = stream(count);
        int start = (corrupted - 1) * WORD_LENGTH + Words.SYNC_LENGTH;

        //Three bit errors spread across the frame are more than the code corrects
        bits[start + 3] = !bits[start + 3];
        bits[start + 30] = !bits[start + 30];
        bits[start + 60] = !bits[start + 60];

        List<Integer> addresses = decode(modulate(bits, 2, SAMPLES_PER_SYMBOL, 0));
        assertFalse(addresses.contains(corrupted));
        assertEquals(count - HELD - 1, addresses.size(), "only the corrupted word is lost");
        assertInOrderWithoutRepeats(addresses);
    }

    @Test
    void wordsBeforeTheSignalIsLostAreProcessed()
    {
        int count = 20;
        float[] signal = modulate(stream(count), 0, SAMPLES_PER_SYMBOL, 0);

        //No signal for the time of ten words
        float[] samples = new float[signal.length + 10 * WORD_LENGTH * SAMPLES_PER_SYMBOL];
        System.arraycopy(signal, 0, samples, 0, signal.length);
        assertEquals(count, decode(samples).size());
    }

    /**
     * Creates a stream of words: a status update, the two words of an analog group grant, then status updates.
     */
    private static boolean[] grantStream()
    {
        int count = 12;
        boolean[] bits = new boolean[count * WORD_LENGTH];

        for(int x = 0; x < count; x++)
        {
            boolean[] word = x == 1 ? Words.bits(0x9B19, true, 0x308) : x == 2 ? Words.bits(0x98F3, true, 0x0E4) :
                Words.bits(x + 1, false, COMMAND_SYSTEM_STATUS);
            System.arraycopy(word, 0, bits, x * WORD_LENGTH, WORD_LENGTH);
        }

        return bits;
    }

    @Test
    void messageIsNotAssembledAcrossAFrequencyChange()
    {
        float[] samples = modulate(grantStream(), 0, SAMPLES_PER_SYMBOL, 0);

        //The change comes between the two words of the grant.  The framer holds the first word until the sync
        //pattern of the second word has followed it, so the change is tested either side of that sync pattern:
        //with the first word still in the framer, and with the first word in the queue.
        int[] splits = {2 * WORD_LENGTH * SAMPLES_PER_SYMBOL + 2,
            (2 * WORD_LENGTH + Words.SYNC_LENGTH) * SAMPLES_PER_SYMBOL + 2};

        for(int split : splits)
        {
            for(boolean frequencyChange : new boolean[]{false, true})
            {
                List<IMessage> messages = new ArrayList<>();
                MotorolaTypeIISymbolProcessor processor = new MotorolaTypeIISymbolProcessor(
                    new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII()), messages::add,
                    new Bandplan(new DecodeConfigMotorolaTypeII()));
                processor.process(Arrays.copyOfRange(samples, 0, split));

                if(frequencyChange)
                {
                    processor.frequencyChanged();
                }

                processor.process(Arrays.copyOfRange(samples, split, samples.length));
                assertEquals(!frequencyChange, messages.stream().anyMatch(m -> m instanceof AnalogGroupGrant),
                    "split " + split);
            }
        }
    }

    @Test
    void decoderDemodulatesComplexSamples()
    {
        //50 kHz is what the polyphase channelizer delivers.  27,343.75 Hz is what the heterodyne channelizer
        //delivers from a 7 MSPS tuner, and is below twice the stop frequency of the channel filter.
        for(double sampleRate : new double[]{50000.0, 27343.75, 25000.0})
        {
            decodeComplexSamples(sampleRate);
        }
    }

    /**
     * Frequency modulates words onto a carrier, with 3 kHz deviation at 3,600 baud, and decodes them.
     */
    private static void decodeComplexSamples(double sampleRate)
    {
        int count = 60;
        boolean[] bits = stream(count);
        int length = (int)(bits.length * sampleRate / 3600.0);
        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0;

        for(int x = 0; x < length; x++)
        {
            int bit = Math.min(bits.length - 1, (int)(x * 3600.0 / sampleRate));
            phase += 2.0 * Math.PI * (bits[bit] ? 3000.0 : -3000.0) / sampleRate;
            i[x] = (float)Math.cos(phase);
            q[x] = (float)Math.sin(phase);
        }

        MotorolaTypeIIDecoder decoder = new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII());
        List<Integer> addresses = new ArrayList<>();
        decoder.setMessageListener(message -> {
            if(message instanceof SystemStatus status)
            {
                addresses.add(status.getWord(0).getAddress());
            }
        });
        decoder.setSampleRate(sampleRate);

        //In buffers of a size that does not divide the samples of a symbol or of a word
        for(int offset = 0; offset < length; offset += 1000)
        {
            int end = Math.min(length, offset + 1000);
            decoder.receive(new ComplexSamples(Arrays.copyOfRange(i, offset, end), Arrays.copyOfRange(q, offset, end),
                0L));
        }

        assertTrue(addresses.size() >= count - HELD - 2, "decoded " + addresses.size() + " of " + count + " at " +
            sampleRate + " Hz");
        assertInOrderWithoutRepeats(addresses);
    }

    @Test
    void measuresTheCarrierOffsetAndProvidesTheBitStream()
    {
        MotorolaTypeIIDecoder decoder = new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII());
        List<Double> corrections = new ArrayList<>();
        decoder.setSourceEventListener(event -> {
            if(event.getEvent() == SourceEvent.Event.REQUEST_FREQUENCY_CORRECTION)
            {
                corrections.add(event.getValue().doubleValue());
            }
        });
        List<ByteBuffer> buffers = new ArrayList<>();
        decoder.setBufferListener(buffers::add);

        //Demodulated sample values are radians per sample.  At 50 kHz, 0.05 radians per sample is 398 Hz.
        decoder.setSampleRate(50000.0);
        assertEquals(200 - HELD, decode(decoder, modulate(stream(200), 0, SAMPLES_PER_SYMBOL, 0.05f)).size());
        assertFalse(corrections.isEmpty());
        assertEquals(-398.0, corrections.get(corrections.size() - 1), 10.0);
        assertFalse(buffers.isEmpty(), "200 words of 84 bits fill the 512 byte buffer");
    }
}
