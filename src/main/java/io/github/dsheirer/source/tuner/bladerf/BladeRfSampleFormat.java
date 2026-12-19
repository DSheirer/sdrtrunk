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

package io.github.dsheirer.source.tuner.bladerf;

import io.github.dsheirer.bladerf.SampleFormat;

/**
 * Sample format of the bladeRF sample stream.
 *
 * 16-bit samples carry the full 12 bits of the AD9361 ADC.  8-bit samples halve the USB traffic and need a bladeRF 2.0
 * with FPGA version 0.15.0 or later.  Oversampled rates, above 61.44 MHz, only work with 8-bit samples.  AUTO uses
 * 16-bit samples, or 8-bit samples at an oversampled rate.
 */
public enum BladeRfSampleFormat
{
    AUTO(null, "Automatic"),
    SC16(SampleFormat.SC16_Q11, "16-bit"),
    SC8(SampleFormat.SC8_Q7, "8-bit");

    public static final BladeRfSampleFormat DEFAULT = AUTO;
    private final SampleFormat mSampleFormat;
    private final String mLabel;

    BladeRfSampleFormat(SampleFormat sampleFormat, String label)
    {
        mSampleFormat = sampleFormat;
        mLabel = label;
    }

    /**
     * libbladeRF sample format, or null for AUTO.
     */
    public SampleFormat getSampleFormat()
    {
        return mSampleFormat;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }

    /**
     * Reason that the format can't be used, or null if it can.
     * @param eightBitSupported true for a bladeRF 2.0 with FPGA version 0.15.0 or later
     * @param oversampled true for a sample rate above 61.44 MHz
     */
    public String getRestriction(boolean eightBitSupported, boolean oversampled)
    {
        return switch(this)
        {
            case AUTO -> null;
            case SC16 -> oversampled ? "16-bit samples can't be used at sample rates above 61.44 MHz" : null;
            case SC8 -> eightBitSupported ? null : "8-bit samples need a bladeRF 2.0 with FPGA version 0.15.0 or later";
        };
    }

    /**
     * Indicates if the format can be used.
     * @param eightBitSupported true for a bladeRF 2.0 with FPGA version 0.15.0 or later
     * @param oversampled true for a sample rate above 61.44 MHz
     */
    public boolean isAllowed(boolean eightBitSupported, boolean oversampled)
    {
        return getRestriction(eightBitSupported, oversampled) == null;
    }

    /**
     * Format that the stream uses for this format: SC16 or SC8.
     * @param oversampled true for a sample rate above 61.44 MHz
     */
    public BladeRfSampleFormat resolve(boolean oversampled)
    {
        return this == AUTO ? (oversampled ? SC8 : SC16) : this;
    }
}
