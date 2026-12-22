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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.module.analyze.DataCandidate;
import io.github.dsheirer.module.decode.Decoder;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.sample.complex.ComplexSamples;
import io.github.dsheirer.sample.complex.IComplexSamplesListener;
import io.github.dsheirer.source.ISourceEventListener;
import io.github.dsheirer.source.SourceEvent;

/** Auxiliary decoder using the channel I/Q stream before FM audio filtering and squelch. */
public class DgpsDecoder extends Decoder implements IComplexSamplesListener, ISourceEventListener
{
    private DataCandidate mCandidate;
    private double mSampleRate;
    private final Listener<SourceEvent> mSourceListener = event -> {
        if(event.getEvent() == SourceEvent.Event.NOTIFICATION_SAMPLE_RATE_CHANGE)
        {
            mSampleRate = event.getValue().doubleValue();
            reset();
        }
    };
    private final Listener<ComplexSamples> mSamples = samples -> {
        if(mCandidate != null && isRunning())
        {
            mCandidate.receive(samples);
        }
    };

    @Override
    public void reset()
    {
        if(mSampleRate <= 0)
        {
            mCandidate = null;
            return;
        }
        mCandidate = new DataCandidate(DataCandidate.Mode.DGPS);
        mCandidate.setDgpsListener(getMessageListener()::receive);
        mCandidate.start(mSampleRate);
    }

    @Override
    public DecoderType getDecoderType()
    {
        return DecoderType.DGPS;
    }

    @Override
    public Listener<ComplexSamples> getComplexSamplesListener()
    {
        return mSamples;
    }

    @Override
    public Listener<SourceEvent> getSourceEventListener()
    {
        return mSourceListener;
    }
}
