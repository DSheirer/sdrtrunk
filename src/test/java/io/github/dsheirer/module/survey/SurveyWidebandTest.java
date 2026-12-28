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

package io.github.dsheirer.module.survey;

import io.github.dsheirer.module.analyze.WidebandSurvey;
import io.github.dsheirer.sample.complex.ComplexSamples;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SurveyWidebandTest
{
    @Test
    void sharesOnlyCoincidentFramesAndPreservesMeasurements()
    {
        int rate = 1024000;
        SurveyWideband window = new SurveyWideband(rate, 454000000);
        WidebandSurvey shared = window.request();
        WidebandSurvey left = new WidebandSurvey(rate, -125000);
        WidebandSurvey right = new WidebandSurvey(rate, 75000);
        WidebandSurvey later = null;
        Random random = new Random(3098);

        for(int x = 0; x < 32; x++)
        {
            assertSame(shared, window.request());
        }

        for(int frame = 0; frame < 33; frame++)
        {
            window.beginBuffer();

            if(frame == 0)
            {
                later = window.request();
                assertNotSame(shared, later);
            }

            float[] i = new float[1024];
            float[] q = new float[1024];

            for(int x = 0; x < i.length; x++)
            {
                double angle = -2 * Math.PI * 125000 * x / rate;
                i[x] = (float)(Math.cos(angle) + random.nextGaussian() * 0.01);
                q[x] = (float)(Math.sin(angle) + random.nextGaussian() * 0.01);
            }

            ComplexSamples samples = new ComplexSamples(i, q, frame);
            left.receive(samples);
            right.receive(samples);
            window.receive(samples);

            if(frame == 31)
            {
                assertTrue(shared.isComplete());
                assertNull(later.measure());
                assertTrue(left.measure().width() > 0);
                assertEquals(left.measure(), shared.measure(-125000));
                assertEquals(right.measure(), shared.measure(75000));
            }
        }

        assertTrue(later.isComplete());
    }
}
