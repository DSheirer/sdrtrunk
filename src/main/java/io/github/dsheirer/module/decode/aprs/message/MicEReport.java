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
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.aprs.message.component.CommentField;
import io.github.dsheirer.module.decode.aprs.message.component.MicEMessageCode;
import io.github.dsheirer.module.decode.aprs.message.component.MicEPosition;
import java.util.Arrays;
import java.util.StringJoiner;

/**
 * Mic-E report: a compact position report where the destination address has part of the content.  The position can be
 * followed by telemetry, an altitude and status text.  The data type identifier is ` for current or ' for old (last
 * known) GPS data, or 0x1C and 0x1D respectively for the earliest devices.
 */
public class MicEReport extends APRSMessage implements ILocatedMessage
{
    private static final int STATUS_START = 9;
    private static final IntField TELEMETRY_VALUE = IntField.length16(0);
    private static final int TELEMETRY_VALUE_LENGTH = 2;
    private static final IntField ALTITUDE = IntField.length24(0);
    private static final IntField ALTITUDE_IDENTIFIER = IntField.length8(24);
    private static final int ALTITUDE_LENGTH = 4;
    private static final int ALTITUDE_DATUM = 10000;
    private static final double METERS_TO_FEET = 3.28084;

    private final MicEPosition mPosition;
    private final CommentField mComment;
    private int[] mTelemetry = new int[0];
    private int mAltitude = InformationField.INVALID;

    /**
     * Constructs an instance
     */
    public MicEReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        InformationField information = getInformation();
        mPosition = new MicEPosition(message, information, CONTENT_START);
        int start = STATUS_START;

        //Two (channels 1 and 3) or five telemetry channels as hexadecimal values.  The same identifiers are also used to
        //indicate the device type, so it's telemetry only when all of the values are present.
        if(information.is(start, '`'))
        {
            mTelemetry = getTelemetry(start + 1, 2);
        }
        else if(information.is(start, '\''))
        {
            mTelemetry = getTelemetry(start + 1, 5);

            if(mTelemetry.length == 0)
            {
                mTelemetry = getTelemetry(start + 1, 2);
            }
        }

        if(mTelemetry.length > 0)
        {
            start += 1 + mTelemetry.length * TELEMETRY_VALUE_LENGTH;
        }
        else if(isDeviceType(information.getOctet(start)))
        {
            start++;
        }

        if(information.getInt(ALTITUDE_IDENTIFIER, start) == '}' &&
            information.getBase91(ALTITUDE, start) != InformationField.INVALID)
        {
            mAltitude = information.getBase91(ALTITUDE, start) - ALTITUDE_DATUM;
            start += ALTITUDE_LENGTH;
        }

        mComment = new CommentField(information, start);
    }

    /**
     * Reads the telemetry values
     * @return values or an empty array if there's a value that isn't valid
     */
    private int[] getTelemetry(int start, int count)
    {
        int[] values = new int[count];

        for(int x = 0; x < count; x++)
        {
            values[x] = getInformation().getHexadecimal(TELEMETRY_VALUE, start + x * TELEMETRY_VALUE_LENGTH);

            if(values[x] == InformationField.INVALID)
            {
                return new int[0];
            }
        }

        return values;
    }

    /**
     * Indicates if the first status character is a device type
     */
    private static boolean isDeviceType(int character)
    {
        return character == '>' || character == ']' || character == '`' || character == '\'' || character == ' ';
    }

    /**
     * Device family that the first status character indicates, or null
     */
    public String getDevice()
    {
        if(mTelemetry.length > 0)
        {
            return null;
        }

        return switch(getInformation().getOctet(STATUS_START))
        {
            case '>' -> "Kenwood Handheld";
            case ']' -> "Kenwood Mobile";
            case '`' -> "Messaging Capable";
            case '\'' -> "Tracker";
            default -> null;
        };
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.MIC_E;
    }

    /**
     * Indicates if the GPS data is current, or is the last known data
     */
    public boolean isCurrent()
    {
        return getDataTypeIdentifier() == '`' || getDataTypeIdentifier() == 0x1C;
    }

    /**
     * Message (status) code
     */
    public MicEMessageCode getMessageCode()
    {
        return mPosition.getMessageCode();
    }

    /**
     * Position as encoded, without the additional precision from the status text.
     */
    public MicEPosition getPosition()
    {
        return mPosition;
    }

    @Override
    public boolean hasPosition()
    {
        return mPosition.isValid();
    }

    @Override
    public GeoPosition getGeoPosition()
    {
        return hasPosition() ? LocationReport.addPrecision(mPosition, mComment) : null;
    }

    @Override
    public double getCourse()
    {
        return hasPosition() ? mPosition.getCourse() : 0;
    }

    @Override
    public double getSpeedKnots()
    {
        return hasPosition() ? mPosition.getSpeed() : 0;
    }

    /**
     * Indicates if the report has an altitude
     */
    public boolean hasAltitude()
    {
        return mAltitude != InformationField.INVALID;
    }

    /**
     * Altitude in meters
     */
    public int getAltitude()
    {
        return mAltitude;
    }

    /**
     * Telemetry values, or an empty array.  Two values are for channels 1 and 3.
     */
    public int[] getTelemetry()
    {
        return mTelemetry.clone();
    }

    /**
     * Status text
     */
    public CommentField getComment()
    {
        return mComment;
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");

        if(hasPosition())
        {
            joiner.add(ILocatedMessage.format(getGeoPosition()));

            if(mPosition.getAmbiguity() > 0)
            {
                joiner.add("AMBIGUITY:" + mPosition.getAmbiguity());
            }

            joiner.add("SYMBOL:" + mPosition.getSymbol());
            joiner.add("HDG:" + mPosition.getCourse() + " SPD:" + mPosition.getSpeed() + " KTS");
            joiner.add("STATUS:" + getMessageCode());
        }
        else
        {
            joiner.add("INVALID POSITION");
        }

        if(!isCurrent())
        {
            joiner.add("(LAST KNOWN)");
        }

        if(hasAltitude())
        {
            joiner.add(String.format("ALTITUDE:%.0f FT", getAltitude() * METERS_TO_FEET));
        }

        if(mTelemetry.length > 0)
        {
            joiner.add("TELEMETRY:" + Arrays.toString(mTelemetry));
        }

        if(getDevice() != null)
        {
            joiner.add("DEVICE:" + getDevice());
        }

        if(!mComment.toString().isEmpty())
        {
            joiner.add(mComment.toString());
        }

        return joiner.toString();
    }
}
