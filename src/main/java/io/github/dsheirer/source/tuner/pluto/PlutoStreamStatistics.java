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

package io.github.dsheirer.source.tuner.pluto;

/**
 * Snapshot of the PlutoSDR sample stream over its USB link, for display.
 * @param streaming true when samples are streaming
 * @param receivers streamed (1 or 2)
 * @param bytesPerSecond measured over the last second
 * @param expectedBytesPerSecond for the sample rate and receivers
 * @param sampleRate measured complex sample rate per receiver over the last second
 * @param expectedSampleRate set sample rate
 * @param usbLoad measured bytes per second as a fraction of what USB 2.0 sustains
 * @param overflows since the stream started: times the Pluto's buffer overflowed and dropped samples
 * @param overflowsLastSecond in the last second
 * @param millisecondsSinceOverflow since the last overflow, or -1 when there hasn't been one
 * @param overflowDetection true when the Pluto reports overflows (its debug register is readable)
 * @param timeouts of buffer refills since the stream started
 */
public record PlutoStreamStatistics(boolean streaming, int receivers, double bytesPerSecond,
                                    double expectedBytesPerSecond, double sampleRate, double expectedSampleRate,
                                    double usbLoad, long overflows, long overflowsLastSecond,
                                    long millisecondsSinceOverflow, boolean overflowDetection, long timeouts)
{
    public static final PlutoStreamStatistics IDLE = new PlutoStreamStatistics(false, 0, 0, 0, 0, 0, 0, 0, 0, -1,
            false, 0);

    /**
     * Measured rate as a fraction of the set rate, or 0 when unknown.  Below about 0.99, samples are being lost.
     */
    public double rateRatio()
    {
        return expectedSampleRate > 0 ? sampleRate / expectedSampleRate : 0;
    }
}
