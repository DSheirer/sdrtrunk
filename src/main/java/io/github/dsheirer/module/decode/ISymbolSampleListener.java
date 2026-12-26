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
package io.github.dsheirer.module.decode;

/**
 * Listener for a decoder's symbols with the demodulated deviation and complex samples across each symbol period, for
 * the modulation analysis display.  Decoders provide them only while a listener is registered, and they don't affect
 * decoding.
 */
public interface ISymbolSampleListener
{
    /**
     * Number of intervals in each symbol period trace.  Traces have one more point: index 0 is at the previous symbol
     * instant and index TRACE_POINTS is at this symbol instant.
     */
    int TRACE_POINTS = 10;

    /**
     * Modulation parameters, sent before the first symbol and whenever they change.
     */
    void modulation(SymbolModulation modulation);

    /**
     * Receives a demodulated symbol with traces across the symbol period that ends at the symbol instant.  The arrays
     * are reused by the decoder: copy them.
     * @param symbol decided by the decoder, in radians: the phase change from the previous symbol, nominally +/- PI/4
     * and +/- 3PI/4.
     * @param deviation instantaneous frequency deviation through the decoder's demodulator, in Hertz, including any
     * carrier offset, with TRACE_POINTS + 1 points.  Points are NaN where the decoder doesn't provide them.
     * @param magnitude signal magnitude ahead of the demodulator (arbitrary units), with TRACE_POINTS + 1 points.
     * Points are NaN where the decoder doesn't provide them.
     * @param i inphase samples ahead of the demodulator, without carrier recovery, with TRACE_POINTS + 1 points, or
     * null when the decoder doesn't provide them (frequency modulation).
     * @param q quadrature samples, or null.
     */
    void receive(float symbol, float[] deviation, float[] magnitude, float[] i, float[] q);

    /**
     * Notification that the next symbol doesn't immediately follow the previous symbol, for example when bursts are
     * missing.
     * @param symbols periods missing between the previous symbol and the next, beyond the usual one, or Float.NaN when
     * not known.
     */
    default void gap(float symbols)
    {
    }
}
