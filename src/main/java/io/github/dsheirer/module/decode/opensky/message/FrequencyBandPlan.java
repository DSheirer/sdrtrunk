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
package io.github.dsheirer.module.decode.opensky.message;

import java.util.List;

/**
 * Channel number ranges and frequencies of each band.  The names only describe the frequencies: the bands' own names
 * aren't known.  Band numbers are not compact site channel type bytes.  The ranges include intermediate grid points and do
 * not assert channel alignment, licensing or device support.
 */
public enum FrequencyBandPlan
{
    /** 800 MHz, with 12.5 kHz steps between 866 and 869 MHz as before the band was reorganized */
    BAND_800_ORIGINAL(0,
        new Range(1, 600, 851_012_500, 806_012_500, 25_000),
        new Range(601, 602, 866_012_500, 821_012_500, 25_000),
        new Range(603, 638, 866_050_000, 821_050_000, 12_500),
        new Range(639, 640, 866_512_500, 821_512_500, 25_000),
        new Range(641, 676, 866_550_000, 821_550_000, 12_500),
        new Range(677, 678, 867_012_500, 822_012_500, 25_000),
        new Range(679, 714, 867_050_000, 822_050_000, 12_500),
        new Range(715, 716, 867_512_500, 822_512_500, 25_000),
        new Range(717, 752, 867_550_000, 822_550_000, 12_500),
        new Range(753, 754, 868_012_500, 823_012_500, 25_000),
        new Range(755, 830, 868_050_000, 823_050_000, 12_500)),
    /** 800 MHz, 25 kHz steps */
    BAND_800_GENERAL(1,
        new Range(1, 600, 851_012_500, 806_012_500, 25_000)),
    /** 800 MHz, 25 kHz steps, 12.5 kHz lower than the general band */
    BAND_800_OFFSET(2,
        new Range(1, 600, 851_000_000, 806_000_000, 25_000)),
    /** 700 MHz, from 764 MHz */
    BAND_700_LOWER(3,
        new Range(1, 477, 764_012_500, 794_012_500, 6_250)),
    /** 700 MHz, from 773 MHz */
    BAND_700_UPPER(4,
        new Range(481, 957, 773_012_500, 803_012_500, 6_250)),
    /** 700 MHz, from 764 MHz, with the receive frequencies of the upper band */
    BAND_700_LOWER_ALTERNATE_RECEIVE(5,
        new Range(1, 477, 764_012_500, 803_012_500, 6_250)),
    /** 700 MHz, from 773 MHz, with the receive frequencies of the lower band */
    BAND_700_UPPER_ALTERNATE_RECEIVE(6,
        new Range(481, 957, 773_012_500, 794_012_500, 6_250)),
    /** 900 MHz */
    BAND_900(7,
        new Range(1, 399, 935_012_500, 896_012_500, 12_500)),
    /**
     * 800 MHz, with 12.5 kHz steps below 854 MHz as after the band was reorganized.  The only band
     * observed in recordings.
     */
    BAND_800_REBANDED(8,
        new Range(1, 1, 851_012_500, 806_012_500, 25_000),
        new Range(2, 37, 851_037_500, 806_037_500, 12_500),
        new Range(38, 39, 851_487_500, 806_487_500, 25_000),
        new Range(40, 75, 851_537_500, 806_537_500, 12_500),
        new Range(76, 77, 851_987_500, 806_987_500, 25_000),
        new Range(78, 113, 852_037_500, 807_037_500, 12_500),
        new Range(114, 115, 852_487_500, 807_487_500, 25_000),
        new Range(116, 151, 852_537_500, 807_537_500, 12_500),
        new Range(152, 153, 852_987_500, 807_987_500, 25_000),
        new Range(154, 229, 853_037_500, 808_037_500, 12_500),
        new Range(230, 230, 853_987_500, 808_987_500, 25_000),
        new Range(231, 830, 854_012_500, 809_012_500, 25_000)),
    /** 470 MHz, 6.25 kHz steps */
    BAND_470_NARROW_9(9,
        new Range(1, 6_717, 470_012_500, 473_012_500, 6_250)),
    /** 470 MHz, 6.25 kHz steps, the same as band 9 */
    BAND_470_NARROW_10(10,
        new Range(1, 6_717, 470_012_500, 473_012_500, 6_250)),
    /** 470 MHz, 25 kHz steps */
    BAND_470_WIDE(11,
        new Range(1, 120, 470_012_500, 473_012_500, 25_000)),
    /** 700 MHz, from 769 MHz as after the band was reorganized */
    BAND_700_REBANDED(14,
        new Range(1, 12, 769_012_500, 799_012_500, 6_250),
        new Range(13, 948, 769_087_500, 799_087_500, 6_250),
        new Range(949, 957, 774_937_500, 804_937_500, 6_250)),
    /** 700 MHz, from 769 MHz, 6.25 kHz lower than the rebanded channels */
    BAND_700_REBANDED_OFFSET(15,
        new Range(1, 12, 769_006_250, 799_006_250, 6_250),
        new Range(13, 948, 769_081_250, 799_081_250, 6_250),
        new Range(949, 959, 774_931_250, 804_931_250, 6_250)),
    /** Band number without a plan */
    UNKNOWN(-1);

    /** Channel endpoints are inclusive. Frequencies and steps are in Hz. */
    public record Range(int first, int last, long forwardBase, long reverseBase, int step)
    {
        private boolean contains(int channel)
        {
            return first <= channel && channel <= last;
        }
    }

    public record Frequencies(long forward, long reverse)
    {
    }

    private final int mBand;
    private final List<Range> mRanges;

    FrequencyBandPlan(int band, Range... ranges)
    {
        mBand = band;
        mRanges = List.of(ranges);
    }

    /** Band number, or -1 for UNKNOWN */
    public int getBand()
    {
        return mBand;
    }

    /** Channel number ranges, in ascending order */
    public List<Range> getRanges()
    {
        return mRanges;
    }

    /** Returns the frequencies of a channel number, or null if it's outside the band's ranges. */
    public Frequencies getFrequencies(int channel)
    {
        for(Range range : mRanges)
        {
            if(range.contains(channel))
            {
                long offset = (long)(channel - range.first()) * range.step();
                return new Frequencies(range.forwardBase() + offset, range.reverseBase() + offset);
            }
        }

        return null;
    }

    /**
     * Plan of a band
     * @param band number
     * @return plan, or UNKNOWN
     */
    public static FrequencyBandPlan fromValue(int band)
    {
        for(FrequencyBandPlan plan : values())
        {
            if(plan.mBand == band)
            {
                return plan;
            }
        }

        return UNKNOWN;
    }

    /** Returns the frequencies of a channel number, or null if the band is unknown or it's outside the band's ranges. */
    public static Frequencies lookup(int band, int channel)
    {
        return fromValue(band).getFrequencies(channel);
    }
}
