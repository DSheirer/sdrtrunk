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

package io.github.dsheirer.module.decode.aprs.message.component;

import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.aprs.message.InformationField;
import java.util.StringJoiner;

/**
 * Comment that follows a position.  Extracts the content that stations can embed anywhere in the comment: the altitude,
 * additional position precision (DAO) and base 91 telemetry.
 */
public class CommentField
{
    private static final String ALTITUDE_IDENTIFIER = "/A=";
    //Altitude: six digits, or a minus sign and five digits, relative to the identifier
    private static final IntField ALTITUDE_THOUSANDS = IntField.length24(24);
    private static final IntField ALTITUDE_UNITS = IntField.length24(48);
    private static final IntField ALTITUDE_NEGATIVE_THOUSANDS = IntField.length16(32);
    private static final int ALTITUDE_LENGTH = 9;
    //Datum and added precision: !DAO!
    private static final IntField DAO_START = IntField.length8(0);
    private static final IntField DAO_DATUM = IntField.length8(8);
    private static final IntField DAO_LATITUDE = IntField.length8(16);
    private static final IntField DAO_LONGITUDE = IntField.length8(24);
    private static final IntField DAO_END = IntField.length8(32);
    private static final int DAO_LENGTH = 5;
    //Base 91 telemetry between vertical bars: two characters for each value
    private static final IntField TELEMETRY_VALUE = IntField.length16(0);
    private static final int TELEMETRY_MINIMUM_LENGTH = 4;
    private static final int TELEMETRY_MAXIMUM_LENGTH = 14;

    private final InformationField mInformation;
    //Octets of the embedded content, that aren't part of the comment text
    private final boolean[] mRemoved;
    private final int mStart;
    private int mAltitude = InformationField.INVALID;
    private int mDaoStart = -1;
    private int[] mTelemetry;

    /**
     * Constructs an instance
     * @param information field
     * @param start octet of the comment
     */
    public CommentField(InformationField information, int start)
    {
        mInformation = information;
        mStart = Math.min(start, information.length());
        mRemoved = new boolean[information.length()];
        findTelemetry();
        findDao();
        findAltitude();
    }

    private void remove(int start, int length)
    {
        for(int x = start; x < start + length; x++)
        {
            mRemoved[x] = true;
        }
    }

    /**
     * Finds the first pair of vertical bars that contain an even number of base 91 characters.
     */
    private void findTelemetry()
    {
        for(int start = mStart; start < mInformation.length() && mTelemetry == null; start++)
        {
            if(mInformation.is(start, '|'))
            {
                int length = mInformation.indexOf('|', start + 1) - start - 1;

                if(length >= TELEMETRY_MINIMUM_LENGTH && length <= TELEMETRY_MAXIMUM_LENGTH && length % 2 == 0)
                {
                    int[] values = new int[length / 2];
                    boolean valid = true;

                    for(int x = 0; x < values.length; x++)
                    {
                        values[x] = mInformation.getBase91(TELEMETRY_VALUE, start + 1 + x * 2);
                        valid &= values[x] != InformationField.INVALID;
                    }

                    if(valid)
                    {
                        mTelemetry = values;
                        remove(start, length + 2);
                    }
                }
            }
        }
    }

    private void findDao()
    {
        for(int start = mStart; start <= mInformation.length() - DAO_LENGTH && mDaoStart < 0; start++)
        {
            if(!mRemoved[start] && !mRemoved[start + DAO_LENGTH - 1] &&
                mInformation.getInt(DAO_START, start) == '!' && mInformation.getInt(DAO_END, start) == '!')
            {
                int datum = mInformation.getInt(DAO_DATUM, start);
                boolean decimal = datum >= 'A' && datum <= 'Z' &&
                    mInformation.getDecimal(DAO_LATITUDE, start) != InformationField.INVALID &&
                    mInformation.getDecimal(DAO_LONGITUDE, start) != InformationField.INVALID;
                boolean base91 = datum >= 'a' && datum <= 'z' &&
                    mInformation.getBase91(DAO_LATITUDE, start) != InformationField.INVALID &&
                    mInformation.getBase91(DAO_LONGITUDE, start) != InformationField.INVALID;

                if(decimal || base91)
                {
                    mDaoStart = start;
                    remove(start, DAO_LENGTH);
                }
            }
        }
    }

    private void findAltitude()
    {
        for(int start = mStart; start <= mInformation.length() - ALTITUDE_LENGTH && !hasAltitude(); start++)
        {
            if(mInformation.startsWith(ALTITUDE_IDENTIFIER, start))
            {
                boolean negative = mInformation.is(start + ALTITUDE_IDENTIFIER.length(), '-');
                int thousands = mInformation.getDecimal(negative ? ALTITUDE_NEGATIVE_THOUSANDS : ALTITUDE_THOUSANDS, start);
                int units = mInformation.getDecimal(ALTITUDE_UNITS, start);

                if(thousands != InformationField.INVALID && units != InformationField.INVALID)
                {
                    int altitude = thousands * 1000 + units;
                    mAltitude = negative ? -altitude : altitude;
                    remove(start, ALTITUDE_LENGTH);
                }
            }
        }
    }

    /**
     * Indicates if the comment has an altitude
     */
    public boolean hasAltitude()
    {
        return mAltitude != InformationField.INVALID;
    }

    /**
     * Altitude in feet
     */
    public int getAltitude()
    {
        return mAltitude;
    }

    /**
     * Indicates if the comment has additional position precision
     */
    public boolean hasAdditionalPrecision()
    {
        return mDaoStart >= 0;
    }

    /**
     * Map datum identifier, where W is WGS-84
     */
    public char getDatum()
    {
        return (char)Character.toUpperCase(mInformation.getInt(DAO_DATUM, mDaoStart));
    }

    /**
     * Additional precision in degrees.  An upper case datum has the thousandths of a minute digit, and a lower case datum
     * has a base 91 portion of a hundredth of a minute.
     */
    private double getPrecision(IntField field)
    {
        if(!hasAdditionalPrecision())
        {
            return 0;
        }

        double minutes = Character.isUpperCase(mInformation.getInt(DAO_DATUM, mDaoStart)) ?
            mInformation.getDecimal(field, mDaoStart) / 1000.0 : mInformation.getBase91(field, mDaoStart) / 9100.0;
        return minutes / 60.0;
    }

    /**
     * Additional latitude magnitude in degrees
     */
    public double getAdditionalLatitude()
    {
        return getPrecision(DAO_LATITUDE);
    }

    /**
     * Additional longitude magnitude in degrees
     */
    public double getAdditionalLongitude()
    {
        return getPrecision(DAO_LONGITUDE);
    }

    /**
     * Indicates if the comment has base 91 telemetry
     */
    public boolean hasTelemetry()
    {
        return mTelemetry != null;
    }

    /**
     * Telemetry: the sequence number, up to five analog values, and the digital value when there are five analog values.
     */
    public int[] getTelemetry()
    {
        return mTelemetry.clone();
    }

    /**
     * Comment text without the embedded content
     */
    public String getText()
    {
        StringBuilder sb = new StringBuilder();
        int start = mStart;

        while(start < mRemoved.length)
        {
            int end = start;

            while(end < mRemoved.length && !mRemoved[end])
            {
                end++;
            }

            String text = mInformation.getText(start, end);

            if(!text.isEmpty())
            {
                //Retain the separation from the preceding text
                sb.append(sb.isEmpty() ? "" : " ").append(text);
            }

            start = end + 1;
        }

        return sb.toString();
    }

    @Override
    public String toString()
    {
        StringJoiner joiner = new StringJoiner(" ");

        if(hasAltitude())
        {
            joiner.add("ALTITUDE:" + getAltitude() + " FT");
        }

        if(hasTelemetry())
        {
            joiner.add("TELEMETRY #" + mTelemetry[0]);

            for(int x = 1; x < mTelemetry.length; x++)
            {
                joiner.add(x == 6 ? "DIGITAL:" + String.format("%8s", Integer.toBinaryString(mTelemetry[x] & 0xFF))
                    .replace(' ', '0') : "A" + x + ":" + mTelemetry[x]);
            }
        }

        String text = getText();

        if(!text.isEmpty())
        {
            joiner.add("COMMENT:" + text);
        }

        return joiner.toString();
    }
}
