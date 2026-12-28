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

import io.github.dsheirer.module.decode.p25.hvd.HvdDemodulator;
import io.github.dsheirer.module.decode.p25.hvd.HvdFramer;
import io.github.dsheirer.sample.complex.ComplexSamples;

/**
 * Identifies Harris HVD-SMR by its framing. The MASTR V filing (OWDTR-0158-E, test report 4014262 section 6) specifies
 * four states at 19.2 kb/s. The sync and frame length are empirical observations from two 800 MHz recordings.
 *
 * The evidence is a pair of 48-bit frame syncs, detected at 9600 symbols per second, that are a whole number of 576
 * symbol frames apart. The payload isn't considered, so that an idle channel and a busy channel are identified alike.
 */
public class HvdSmrCandidate extends ProtocolCandidate
{
    public static final String NAME = "P25 HVD-SMR";
    /** The waveform is proprietary to this vendor */
    private static final String VENDOR = "Harris";
    /** Frames between syncs, to allow for syncs that are missed on a weak signal */
    private static final int MAX_FRAMES = 4;
    /** Half a symbol, in samples at four per symbol */
    private static final int TOLERANCE = HvdDemodulator.PHASES / 2;
    private HvdDemodulator mDemodulator;
    private long mLastSync;

    public HvdSmrCandidate()
    {
        super(NAME, CandidateGroup.PROTOCOL, 3, null);
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mLastSync = 0;
        HvdFramer framer = new HvdFramer(message -> {}, this::syncDetected, null);
        mDemodulator = new HvdDemodulator(sampleRate, framer::receive);
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        mDemodulator.process(samples.i(), samples.q());
    }

    private void syncDetected(long position, float phaseOffset)
    {
        if(mLastSync > 0)
        {
            long elapsed = position - mLastSync;
            long frames = Math.round((double)elapsed / HvdFramer.LENGTH);

            if(frames >= 1 && frames <= MAX_FRAMES && Math.abs(elapsed - frames * HvdFramer.LENGTH) <= TOLERANCE)
            {
                receiveEvidence("Waveform", "9600 baud, 48-bit P25 sync, 60 ms frames");
                getDetails().add(ProtocolDetails.VENDOR, VENDOR);
            }
        }

        mLastSync = position;
    }

    @Override
    public void stop()
    {
        //No resources to release.
    }
}
