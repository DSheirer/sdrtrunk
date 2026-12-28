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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One tuning window. Captures requested before the next tuner buffer share exactly the same FFT frames.
 * Only the tuner thread processes active measurements. A later request starts with a fresh spectrum.
 */
final class SurveyWideband
{
    private final double mRate;
    private final long mCenter;
    private final AtomicReference<WidebandSurvey> mPending = new AtomicReference<>();
    private final List<WidebandSurvey> mActive = new ArrayList<>();

    SurveyWideband(double rate, long center)
    {
        mRate = rate;
        mCenter = center;
    }

    long center()
    {
        return mCenter;
    }

    /** Called by the survey coordinator. Allocate the FFT off the tuner thread. */
    WidebandSurvey request()
    {
        WidebandSurvey pending = mPending.get();

        if(pending == null)
        {
            pending = new WidebandSurvey(mRate, 0);
            mPending.set(pending);
        }

        return pending;
    }

    void beginBuffer()
    {
        WidebandSurvey next = mPending.getAndSet(null);

        if(next != null)
        {
            mActive.add(next);
        }
    }

    void receive(ComplexSamples samples)
    {
        for(int index = mActive.size() - 1; index >= 0; index--)
        {
            WidebandSurvey survey = mActive.get(index);
            survey.receive(samples);

            if(survey.isComplete())
            {
                mActive.remove(index);
            }
        }
    }
}
