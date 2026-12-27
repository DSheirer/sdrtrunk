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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dgps.DgpsDecoder;
import io.github.dsheirer.module.decode.dgps.message.DgpsMessage;
import io.github.dsheirer.sample.complex.ComplexSamples;

/** Detects DGPS reference station transmissions with the DGPS decoder. */
public class DgpsCandidate extends ProtocolCandidate
{
    public static final String NAME = "DGPS";
    private final DgpsDecoder mDecoder = new DgpsDecoder();

    public DgpsCandidate()
    {
        //A frame that passes both the frame and record checksums is strong evidence by itself.
        super(NAME, CandidateGroup.PROTOCOL, 1, null);
        mDecoder.setMessageListener(this::receiveDgps);
    }

    private void receiveDgps(IMessage message)
    {
        if(message instanceof DgpsMessage dgps)
        {
            receiveEvidence("2FSK 9600 baud", "REF to DGPS, CMR, valid FCS");

            if(dgps.station() >= 0)
            {
                getDetails().add(ProtocolDetails.REFERENCE_STATION, Integer.toString(dgps.station()));
            }

            getDetails().add(ProtocolDetails.SOURCE_LOCATION, dgps.getLocationText());
        }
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
