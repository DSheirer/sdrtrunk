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
package io.github.dsheirer.module.decode.analog;

/**
 * Listener for an analog decoder's channel samples, for the modulation analysis display.
 */
public interface IAnalogSampleListener
{
    /**
     * Receives the channel filtered complex samples ahead of the decoder's demodulator.  Called on the decoder thread:
     * the arrays belong to the decoder, so copy anything kept after this call returns.
     * @param modulation of the channel
     * @param sampleRate of the samples
     * @param channelBandwidth of the channel, in Hertz
     * @param i inphase samples
     * @param q quadrature samples
     * @param squelched true when the decoder's squelch is closed at the end of the samples
     */
    void receive(AnalogModulation modulation, double sampleRate, double channelBandwidth, float[] i, float[] q,
                 boolean squelched);
}
