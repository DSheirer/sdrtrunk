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

package io.github.dsheirer.module.analyze;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.survey.SurveyEntry;
import io.github.dsheirer.module.survey.SurveyFingerprint;
import io.github.dsheirer.module.survey.SurveySummary;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class IdenCandidateTest
{
    @Test
    void outboundSyncIdentifiesTrunkedSurveyChannel()
    {
        for(int rate: new int[]{25000, 44100, 48000, 50000})
        {
            CandidateResult result = analyze(rate, true, 60);
            assertTrue(result.score() > 0.9, result.toString());
            SurveyEntry entry = new SurveyEntry();
            SurveyFingerprint.apply(entry, new AnalysisSnapshot(AnalysisState.COMPLETE, 1000, 0, 0, Double.NaN,
                List.of(result), List.of(), null, 858412500), 1);
            assertEquals(SurveyEntry.Status.IDENTIFIED, entry.getStatus());
            assertEquals("iDEN", entry.getProtocol());
            assertEquals("Motorola", entry.getVendors());
            assertEquals("Trunked", entry.getChannelType());
            assertTrue(SurveySummary.isTrunkedProtocol(entry.getProtocol()));
            assertEquals(25000, entry.getBandwidth());
        }
    }

    @Test
    void rejectsUnrelatedFourCarrierDataAndWrongSlotPeriod()
    {
        assertEquals(0, analyze(50000, false, 60).score());
        assertEquals(0, analyze(50000, true, 59).score());
    }

    @Test
    void rejectsSilenceAndNoise()
    {
        IdenCandidate candidate = new IdenCandidate();
        candidate.start(50000);
        float[] i = new float[50000];
        float[] q = new float[i.length];
        candidate.receive(new ComplexSamples(i, q, 0));
        Random random = new Random(42);

        for(int n = 0; n < i.length; n++)
        {
            i[n] = (float)random.nextGaussian();
            q[n] = (float)random.nextGaussian();
        }

        candidate.receive(new ComplexSamples(i, q, 1000));
        assertTrue(candidate.isRunning());
        assertEquals(0, candidate.getScore());
    }

    //One second of rectangular 16-QAM with arbitrary initial timing, a carrier offset and irregular buffers.
    private CandidateResult analyze(int rate, boolean sync, int period)
    {
        ProtocolCandidate candidate = CandidateFactory.create().stream().filter(IdenCandidate.class::isInstance)
            .findFirst().orElseThrow();
        candidate.start(rate);
        Random random = new Random(17);
        int[][] angles = {{31, 31, -149}, {-102, 123, 168}, {102, -123, -168}, {-31, -31, 149}};
        double[] real = new double[4];
        double[] imag = new double[4];
        int previous = -1;
        int offset = 0;

        while(offset < rate)
        {
            int count = Math.min(rate - offset, 1 + random.nextInt(1024));
            float[] i = new float[count];
            float[] q = new float[count];

            for(int n = 0; n < count; n++)
            {
                double time = (offset + n + 117.3) / rate;
                int symbol = (int)(time * 4000) % period;

                for(int c = 0; c < 4; c++)
                {
                    if(symbol != previous)
                    {
                        if(sync && symbol < 3)
                        {
                            real[c] = 4.24 * Math.cos(Math.toRadians(angles[c][symbol]));
                            imag[c] = 4.24 * Math.sin(Math.toRadians(angles[c][symbol]));
                        }
                        else
                        {
                            real[c] = 2 * random.nextInt(4) - 3;
                            imag[c] = 2 * random.nextInt(4) - 3;
                        }
                    }

                    double phase = 2 * Math.PI * time * (-6750 + c * 4500 + 510);
                    i[n] += (float)(real[c] * Math.cos(phase) - imag[c] * Math.sin(phase));
                    q[n] += (float)(real[c] * Math.sin(phase) + imag[c] * Math.cos(phase));
                }

                previous = symbol;
            }

            candidate.receive(new ComplexSamples(i, q, 1000L * offset / rate));
            offset += count;
        }

        candidate.stop();
        return candidate.getResult();
    }
}
