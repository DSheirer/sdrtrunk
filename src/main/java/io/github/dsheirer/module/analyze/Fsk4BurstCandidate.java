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

import io.github.dsheirer.module.decode.fsk4.Fsk4BurstDecoder;
import io.github.dsheirer.module.decode.fsk4.Fsk4BurstMessage;
import io.github.dsheirer.sample.complex.ComplexSamples;

/** Detects the recurring physical framing independently of the HDLC/CMR candidate. */
public class Fsk4BurstCandidate extends ProtocolCandidate
{
    public static final String NAME = Fsk4BurstMessage.NAME;
    private final Fsk4BurstDecoder mDecoder = new Fsk4BurstDecoder();

    public Fsk4BurstCandidate()
    {
        super(NAME, CandidateGroup.PROTOCOL, 3, null);
        mDecoder.setMessageListener(message -> receiveEvidence("Framing", "50-symbol blocks, unverified payload"));
    }

    @Override
    public boolean isBaseband()
    {
        return true;
    }

    @Override
    protected void startDecoder(double sampleRate)
    {
        mDecoder.setSampleRate(sampleRate);
        mDecoder.start();
    }

    @Override
    protected void process(ComplexSamples samples)
    {
        mDecoder.getComplexSamplesListener().receive(samples);
    }

    @Override
    public void stop()
    {
        mDecoder.stop();
    }
}
