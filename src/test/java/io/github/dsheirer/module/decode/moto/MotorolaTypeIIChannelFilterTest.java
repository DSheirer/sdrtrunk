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

import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.assertSame;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.bytes;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.impair;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.of;
import static io.github.dsheirer.module.decode.ChannelFilterTestSupport.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.ChannelFilterTestSupport.DecoderUnderTest;
import io.github.dsheirer.module.decode.moto.message.Words;
import io.github.dsheirer.source.SourceEvent;
import io.github.dsheirer.source.tuner.channel.ChannelSpecification;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The Motorola Type II decoder publishes no channel filter, since its automatic frequency control mixes out the carrier
 * offset ahead of its baseband filter, and it always applies its own filter: a channel filter flag on the sample rate
 * change leaves its output exactly as without the flag.
 */
public class MotorolaTypeIIChannelFilterTest
{
    private static final int WORD_LENGTH = 84;
    private static final int WORDS = 120;
    private static final int COMMAND_SYSTEM_STATUS = 0x3C0;
    private static final double SYMBOL_RATE = 3600.0;
    private static final double DEVIATION = 3000.0;
    private static final double CARRIER_OFFSET = 2500.0;
    private static final double NOISE = 0.05;

    /**
     * System status words, frequency modulated onto a carrier with a carrier offset that the automatic frequency
     * control removes.
     */
    private static float[][] signal(double sampleRate)
    {
        boolean[] bits = new boolean[(WORDS + 1) * WORD_LENGTH];

        for(int x = 0; x <= WORDS; x++)
        {
            System.arraycopy(Words.bits(x + 1, false, COMMAND_SYSTEM_STATUS), 0, bits, x * WORD_LENGTH, WORD_LENGTH);
        }

        int length = (int)(bits.length * sampleRate / SYMBOL_RATE);
        float[] i = new float[length];
        float[] q = new float[length];
        double phase = 0;

        for(int x = 0; x < length; x++)
        {
            int bit = Math.min(bits.length - 1, (int)(x * SYMBOL_RATE / sampleRate));
            phase += 2.0 * Math.PI * ((bits[bit] ? DEVIATION : -DEVIATION) + CARRIER_OFFSET) / sampleRate;
            i[x] = (float)Math.cos(phase);
            q[x] = (float)Math.sin(phase);
        }

        return new float[][]{i, q};
    }

    private static DecoderUnderTest decoder(List<String> output)
    {
        MotorolaTypeIIDecoder decoder = new MotorolaTypeIIDecoder(new DecodeConfigMotorolaTypeII());
        decoder.setMessageListener(message -> output.add("M" + message));
        decoder.setBufferListener(buffer -> output.add(bytes(buffer)));
        decoder.setSymbolListener(symbol -> output.add("Y" + Integer.toHexString(Float.floatToRawIntBits(symbol))));
        decoder.setSourceEventListener(event -> output.add("E" + event.getEvent() + " " + event.getValue()));
        decoder.start();
        return of(decoder.getSourceEventListener(), decoder::receive, decoder::stop);
    }

    /**
     * A flagged startup sample rate change leaves the output exactly as an unflagged one, at the specification's
     * minimum sample rate, at the 50 kHz that the polyphase channelizer delivers and at a rate that the decoder
     * decimates.  The decoder's frequency correction requests show that its automatic frequency control has moved the
     * channel by the carrier offset ahead of its baseband filter.
     */
    @Test
    void channelFilterFlagChangesNothing()
    {
        for(double rate : new double[]{25000.0, 50000.0, 25600.0, 100000.0, 200000.0})
        {
            float[][] raw = impair(signal(rate), rate, 8000.0, 1.0, NOISE, 1);
            List<String> unflagged = run(MotorolaTypeIIChannelFilterTest::decoder, raw, rate, false, null);
            List<String> flagged = run(MotorolaTypeIIChannelFilterTest::decoder, raw, rate, true, null);
            assertSame("Motorola Type II at " + rate + " Hz", unflagged, flagged);

            assertTrue(unflagged.stream().filter(item -> item.startsWith("M")).count() >= WORDS / 2,
                "Motorola Type II messages at " + rate + " Hz");
            List<Double> corrections = unflagged.stream()
                .filter(item -> item.startsWith("E" + SourceEvent.Event.REQUEST_FREQUENCY_CORRECTION))
                .map(item -> Double.parseDouble(item.substring(item.lastIndexOf(' ') + 1))).toList();
            assertFalse(corrections.isEmpty(), "Motorola Type II corrections at " + rate + " Hz");
            assertEquals(-CARRIER_OFFSET, corrections.getLast(), 50.0,
                "Motorola Type II automatic frequency control at " + rate + " Hz");
        }
    }

    /**
     * The configuration publishes no channel filter.
     */
    @Test
    void configurationPublishesNoFilter()
    {
        ChannelSpecification specification = new DecodeConfigMotorolaTypeII().getChannelSpecification();
        assertNull(specification.getChannelFilter());
        assertFalse(specification.hasChannelFilter());
    }
}
