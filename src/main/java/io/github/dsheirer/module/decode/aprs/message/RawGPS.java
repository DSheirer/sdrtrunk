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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import java.util.List;

/**
 * Raw GPS receiver output: an NMEA 0183 sentence.  This class represents the sentence types that don't have a class of
 * their own, and is the base class for the ones that do.
 *
 * A sentence has comma separated fields of variable length, so they're accessed by position.
 */
public class RawGPS extends APRSMessage
{
    private static final int TALKER_START = 1;
    private static final int TYPE_START = 3;
    private static final int TYPE_END = 6;
    private static final IntField CHECKSUM = IntField.length16(8);
    private final int mChecksumStart;
    private final List<String> mFields;

    /**
     * Constructs an instance
     */
    public RawGPS(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mChecksumStart = getInformation().indexOf('*', CONTENT_START);
        String sentence = mChecksumStart >= 0 ? getInformation().getText(CONTENT_START, mChecksumStart) :
            getInformation().getText(CONTENT_START);
        mFields = List.of(sentence.split(",", -1));
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.NMEA_UNKNOWN;
    }

    /**
     * Talker identifier, for example GP for the Global Positioning System
     */
    public String getTalker()
    {
        return getInformation().getText(TALKER_START, TYPE_START);
    }

    /**
     * Sentence type, for example RMC
     */
    public String getSentenceType()
    {
        return getInformation().getText(TYPE_START, TYPE_END);
    }

    /**
     * Indicates if the sentence has a checksum
     */
    public boolean hasChecksum()
    {
        return mChecksumStart >= 0;
    }

    /**
     * Indicates if the sentence doesn't have a checksum, or if the checksum is correct
     */
    public boolean isChecksumValid()
    {
        if(!hasChecksum())
        {
            return true;
        }

        int checksum = 0;

        for(int octet = CONTENT_START; octet < mChecksumStart; octet++)
        {
            checksum ^= getInformation().getOctet(octet);
        }

        return getInformation().getHexadecimal(CHECKSUM, mChecksumStart) == checksum;
    }

    /**
     * Sentence field
     * @param index of the field, where 0 is the talker and type
     * @return field or an empty string
     */
    protected String getField(int index)
    {
        return index < mFields.size() ? mFields.get(index).trim() : "";
    }

    /**
     * Numeric sentence field
     * @return value or NaN if it's empty or not a number
     */
    protected double getNumber(int index)
    {
        String field = getField(index);
        return field.matches("-?(\\d+\\.?\\d*|\\.\\d+)") ? Double.parseDouble(field) : Double.NaN;
    }

    /**
     * Angle that is encoded as degrees and minutes, followed by a field with the hemisphere.
     * @param index of the angle field
     * @param positive hemisphere
     * @param negative hemisphere
     * @param maximum degrees
     * @return degrees or NaN if it's not valid
     */
    protected double getAngle(int index, String positive, String negative, int maximum)
    {
        double value = getNumber(index);
        String hemisphere = getField(index + 1);
        double minutes = value % 100;
        double degrees = Math.floor(value / 100) + minutes / 60;

        if(Double.isNaN(value) || value < 0 || minutes >= 60 || degrees > maximum ||
            !(hemisphere.equals(positive) || hemisphere.equals(negative)))
        {
            return Double.NaN;
        }

        return hemisphere.equals(positive) ? degrees : -degrees;
    }

    /**
     * Formats a time field: hhmmss
     */
    protected String getTime(int index)
    {
        String time = getField(index);
        return time.matches("\\d{6}.*") ? time.substring(0, 2) + ":" + time.substring(2, 4) + ":" +
            time.substring(4, 6) + "Z" : "";
    }

    @Override
    public String getDetails()
    {
        return (isChecksumValid() ? "" : "CHECKSUM ERROR ") + getInformation().getText(0);
    }
}
