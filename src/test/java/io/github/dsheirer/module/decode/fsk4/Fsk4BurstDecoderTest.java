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

package io.github.dsheirer.module.decode.fsk4;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.map.MapService;
import io.github.dsheirer.module.analyze.Fsk4BurstCandidate;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyPlaylist;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.source.SourceEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class Fsk4BurstDecoderTest
{
    @Test
    void detectsBothPolaritiesAndRecoversNormalizedLevels()
    {
        for(int rate: new int[]{25000, 50000})
        {
            SurveyEntry entry = new SurveyEntry();
            entry.setProtocol(Fsk4BurstMessage.NAME);
            entry.setFrequency(440_450_000L);
            var channel = SurveyPlaylist.createChannel(entry, "Test");
            var modules = DecoderFactory.getAuxiliaryDecoders(channel.getAuxDecodeConfiguration());
            var decoder = assertInstanceOf(Fsk4BurstDecoder.class, modules.getFirst());
            var state = assertInstanceOf(Fsk4BurstDecoderState.class, modules.getLast());
            MapService map = new MapService(null, null);
            List<IDecodeEvent> events = new ArrayList<>();
            List<Fsk4BurstMessage> bursts = new ArrayList<>();
            state.addDecodeEventListener(events::add);
            state.addDecodeEventListener(map);
            state.start();
            decoder.setMessageListener(message -> {
                bursts.add((Fsk4BurstMessage)message);
                state.receive(message);
            });
            decoder.getSourceEventListener().receive(SourceEvent.sampleRateChange(rate));
            decoder.start();
            Fsk4BurstCandidate candidate = new Fsk4BurstCandidate();
            candidate.start(rate);
            for(ComplexSamples buffer: generate(rate, true, true))
            {
                decoder.getComplexSamplesListener().receive(buffer);
                candidate.receive(buffer);
            }

            assertEquals(1, candidate.getResult().validMessages());
            assertEquals(1, bursts.size());
            Fsk4BurstMessage message = bursts.getFirst();
            assertEquals(63, message.getBlockCount());
            assertEquals(3, message.getLevel(49));
            assertEquals(1, events.size());
            assertEquals(DecodeEventType.DATA_PACKET, events.getFirst().getEventType());
            assertTrue(map.getPlottableEntityModel().getAll().isEmpty());
        }
    }

    @Test
    void requiresSyncAndRecurringMarkers()
    {
        for(boolean sync: new boolean[]{true, false})
        {
            Fsk4BurstCandidate candidate = new Fsk4BurstCandidate();
            candidate.start(50000);
            generate(50000, sync, !sync).forEach(candidate::receive);
            assertEquals(0, candidate.getResult().validMessages());
        }
    }

    private static List<ComplexSamples> generate(int rate, boolean sync, boolean markers)
    {
        int[] header = {1,3,-1,-3,1,3,-1,3,-3,3,-1,1,-1,1,-3,-1,1,-3,3,3};
        int[] symbols = new int[80 + 63 * 50];
        Random random = new Random(435);
        for(int i = 0; i < symbols.length; i++)
        {
            if(i < 60)
            {
                symbols[i] = i < 56 && i % 4 >= 2 ? 3 : -3;
            }
            else if(i < 80)
            {
                symbols[i] = sync ? header[i - 60] : 1;
            }
            else
            {
                symbols[i] = (i - 80) % 50 == 49 ? (markers ? 3 : -3) : 2 * random.nextInt(4) - 3;
            }
        }

        List<ComplexSamples> buffers = new ArrayList<>();
        double phase = 0;
        int polarity = rate == 25000 ? -1 : 1;
        for(int start = 0; start < rate / 2; start += 137)
        {
            float[] i = new float[137];
            float[] q = new float[137];
            for(int j = 0; j < i.length; j++)
            {
                int index = (int)((start + j) * 9600.0 / rate) - 16;
                if(index >= 0 && index < symbols.length)
                {
                    phase += 2 * Math.PI * (300 + polarity * 1600 * symbols[index]) / rate;
                    i[j] = (float)Math.cos(phase);
                    q[j] = (float)Math.sin(phase);
                }
            }
            buffers.add(new ComplexSamples(i, q, 1000 + start * 1000L / rate));
        }
        return buffers;
    }
}
