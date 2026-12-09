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

package io.github.dsheirer.module.decode.tetra.message.sds.lip;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.Locale;

/**
 * LIP LONG LOCATION REPORT PDU (ETSI TS 100 392-18-1 clause 6.2.2).  The time, location and velocity data are
 * variable length, selected by their type information elements, and are followed by optional type 5 elements
 * (clause 6.4) up to the end of the PDU.
 */
public class LipLongLocationReport extends LipLocationReport
{
    private static final int CONTENT_START = 14;
    private static final IntField[] WIDTH = new IntField[26];

    static
    {
        for(int width = 1; width < WIDTH.length; width++)
        {
            WIDTH[width] = IntField.range(0, width - 1);
        }
    }

    private static final String[] SHAPE = {"NO SHAPE", "POINT", "CIRCLE", "ELLIPSE", "POINT WITH ALTITUDE",
        "CIRCLE WITH ALTITUDE", "ELLIPSE WITH ALTITUDE", "CIRCLE WITH ALTITUDE AND UNCERTAINTY",
        "ELLIPSE WITH ALTITUDE AND UNCERTAINTY", "ARC", "POINT AND POSITION ERROR", "RESERVED 11", "RESERVED 12",
        "RESERVED 13", "RESERVED 14", "SHAPE EXTENSION"};

    //Type 5 element identifiers (clause 6.3.86)
    private static final int EXTENDED_USER_DEFINED_DATA = 1;
    private static final int LOCATION_MESSAGE_REFERENCE = 6;
    private static final int RESULT_CODE = 12;
    private static final int SDS_TYPE_1_VALUE = 13;
    private static final int STATUS_VALUE = 15;
    private static final int TERMINAL_OR_LOCATION_IDENTIFICATION = 17;
    private static final int TYPE_5_EXTENSION = 31;

    //Address or identification types (clause 6.3.2)
    private static final int ADDRESS_SSI = 1;
    private static final int ADDRESS_SSI_MNI = 2;
    private static final int ADDRESS_SSI_EXTERNAL = 9;
    private static final int ADDRESS_SSI_MNI_EXTERNAL = 10;

    private int mPointer;
    private boolean mTruncated;
    private int mLocationShape = -1;
    private boolean mHasPosition;
    private double mLatitude;
    private double mLongitude;
    private Double mSpeed;
    private Double mHeading;
    private String mReasonForSending;
    private int mTerminalSsi;
    private final StringBuilder mTime = new StringBuilder();
    private final StringBuilder mLocation = new StringBuilder();
    private final StringBuilder mVelocity = new StringBuilder();
    private final StringBuilder mAdditional = new StringBuilder();

    public LipLongLocationReport(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
        mPointer = CONTENT_START;

        if(parseTime() && parseLocation() && parseVelocity() && parseAdditionalData())
        {
            parseType5Elements();
        }
    }

    /**
     * Reads the next field and advances the pointer, or flags the PDU as truncated
     */
    private int read(int width)
    {
        if(mTruncated || mPointer + width > length())
        {
            mTruncated = true;
            mPointer = length();
            return 0;
        }

        int value = getInt(WIDTH[width], mPointer);
        mPointer += width;
        return value;
    }

    private boolean parseTime()
    {
        switch(read(2))
        {
            case 0 -> mTime.append("NONE");
            case 1 -> mTime.append("ELAPSED ").append(LipValues.timeElapsed(read(2)));
            case 2 ->
            {
                int day = read(5);
                int hour = read(5);
                int minute = read(6);
                int second = read(6);
                mTime.append(String.format(Locale.US, "DAY %d %02d:%02d:%02d UTC", day, hour, minute, second));
            }
            default ->
            {
                mTime.append("RESERVED");
                return false;
            }
        }

        return !mTruncated;
    }

    private boolean parseLocation()
    {
        mLocationShape = read(4);

        if(mTruncated)
        {
            return false;
        }

        if(mLocationShape == 0 || mLocationShape > 10)
        {
            mLocation.append(SHAPE[mLocationShape]);
            //Reserved shapes and the shape extension have an unknown length, so nothing more can be parsed
            return mLocationShape == 0;
        }

        double longitude = LipValues.longitude(read(25));
        double latitude = LipValues.latitude(read(24));
        mLocation.append("LAT:").append(LipValues.coordinate(latitude)).append(" LON:")
            .append(LipValues.coordinate(longitude));

        switch(mLocationShape)
        {
            case 2 -> uncertainty(read(6));
            case 3 -> ellipse(false, false);
            case 4 -> altitude();
            case 5 ->
            {
                uncertainty(read(6));
                altitude();
            }
            case 6 -> ellipse(true, false);
            case 7 ->
            {
                uncertainty(read(6));
                altitude();
                mLocation.append(" ALTITUDE UNCERTAINTY:").append(LipValues.altitudeAccuracy(read(3)));
            }
            case 8 -> ellipse(true, true);
            case 9 ->
            {
                int inner = read(16) * 2;
                int outer = read(16) * 2;
                double start = LipValues.angle(read(8));
                double stop = LipValues.angle(read(8));
                mLocation.append(" ARC RADIUS:").append(inner).append("-").append(outer).append(" M ANGLE:")
                    .append(LipValues.format(start)).append("-").append(LipValues.format(stop));
                confidence();
            }
            case 10 -> mLocation.append(" POSITION ERROR:").append(LipValues.positionError(read(3)));
            default ->
            {
            }
        }

        if(mTruncated)
        {
            return false;
        }

        mLatitude = latitude;
        mLongitude = longitude;
        mHasPosition = true;
        return true;
    }

    private void uncertainty(int value)
    {
        mLocation.append(" UNCERTAINTY:").append(LipValues.horizontalAccuracy(value));
    }

    private void altitude()
    {
        int type = read(1);
        mLocation.append(" ALTITUDE:").append(LipValues.altitudeLabel(type, read(11)));
    }

    private void confidence()
    {
        mLocation.append(" CONFIDENCE:").append(LipValues.confidence(read(3)));
    }

    private void ellipse(boolean altitude, boolean altitudeAccuracy)
    {
        String major = LipValues.horizontalAccuracy(read(6));
        String minor = LipValues.horizontalAccuracy(read(6));
        double angle = LipValues.angle(read(8));
        mLocation.append(" ELLIPSE:").append(major).append(" X ").append(minor).append(" ANGLE:")
            .append(LipValues.format(angle));

        if(altitude)
        {
            altitude();
        }

        if(altitudeAccuracy)
        {
            mLocation.append(" ALTITUDE ACCURACY:").append(LipValues.altitudeAccuracy(read(3)));
        }

        confidence();
    }

    private boolean parseVelocity()
    {
        int type = read(3);

        if(mTruncated || type == 0)
        {
            return !mTruncated;
        }

        int horizontal = read(7);
        mSpeed = LipValues.velocity(horizontal);
        mVelocity.append("SPEED:").append(LipValues.velocityLabel(horizontal));
        boolean uncertainty = type == 2 || type == 4 || type == 6 || type == 7;

        if(uncertainty)
        {
            mVelocity.append(" UNCERTAINTY:").append(LipValues.velocityUncertainty(read(3)));
        }

        if(type == 3 || type == 4 || type == 7)
        {
            boolean down = read(1) == 1;
            mVelocity.append(" VERTICAL:").append(down ? "DOWN " : "UP ").append(LipValues.velocityLabel(read(7)));

            if(uncertainty)
            {
                mVelocity.append(" UNCERTAINTY:").append(LipValues.velocityUncertainty(read(3)));
            }
        }

        if(type >= 5)
        {
            mHeading = LipValues.angle(read(8));
            mVelocity.append(" HEADING:").append(LipValues.format(mHeading));

            if(uncertainty)
            {
                mVelocity.append(" UNCERTAINTY:").append(read(3));
            }
        }

        return !mTruncated;
    }

    private boolean parseAdditionalData()
    {
        boolean acknowledgementRequest = read(1) == 1;
        boolean userDefinedData = read(1) == 1;
        int data = read(8);

        if(mTruncated)
        {
            return false;
        }

        if(userDefinedData)
        {
            mAdditional.append(" USER DATA:").append(data);
        }
        else
        {
            mReasonForSending = LipValues.reasonForSending(data);
            mAdditional.append(" REASON:").append(mReasonForSending);
        }

        if(acknowledgementRequest)
        {
            mAdditional.append(" ACK REQUESTED");
        }

        return true;
    }

    /**
     * Parses the optional type 5 elements: identifier (5 bits), length (6 bits) and when the length is 0, the length
     * extension (7 bits) in octets (value 1 is 8 octets).
     */
    private void parseType5Elements()
    {
        //A type 5 element needs at least 12 bits: identifier, length and one data bit
        while(!mTruncated && mPointer + 12 <= length())
        {
            int identifier = read(5);
            int elementLength = read(6);

            if(elementLength == 0)
            {
                int extension = read(7);
                elementLength = extension == 0 ? 0 : (extension + 7) * 8;
            }

            if(mTruncated || elementLength == 0 || identifier == TYPE_5_EXTENSION ||
                mPointer + elementLength > length())
            {
                return;
            }

            int start = mPointer;
            describeElement(identifier, start, elementLength);
            mPointer = start + elementLength;
        }
    }

    private void describeElement(int identifier, int start, int elementLength)
    {
        switch(identifier)
        {
            case LOCATION_MESSAGE_REFERENCE -> mAdditional.append(" MESSAGE REFERENCE:").append(value(start, 8));
            case RESULT_CODE -> mAdditional.append(" RESULT:").append(LipValues.resultCode(value(start, 8)));
            case SDS_TYPE_1_VALUE -> mAdditional.append(" SDS TYPE-1:").append(value(start, 16));
            case STATUS_VALUE -> mAdditional.append(" STATUS:").append(value(start, 16));
            case TERMINAL_OR_LOCATION_IDENTIFICATION -> terminal(start, elementLength);
            case EXTENDED_USER_DEFINED_DATA -> mAdditional.append(" EXTENDED USER DATA:")
                .append(toHex(start, elementLength));
            default -> mAdditional.append(" ELEMENT ").append(identifier).append(':')
                .append(toHex(start, elementLength));
        }
    }

    /**
     * Value of a field that starts at the index
     */
    private int value(int start, int width)
    {
        return start + width <= length() ? getInt(WIDTH[width], start) : 0;
    }

    /**
     * Terminal or location identification (clause 6.3.77): address type (4 bits) and address
     */
    private void terminal(int start, int elementLength)
    {
        int type = value(start, 4);
        mAdditional.append(" TERMINAL:").append(LipValues.addressType(type));

        if((type == ADDRESS_SSI || type == ADDRESS_SSI_MNI || type == ADDRESS_SSI_EXTERNAL ||
            type == ADDRESS_SSI_MNI_EXTERNAL) && elementLength >= 28)
        {
            mTerminalSsi = value(start + 4, 24);
            mAdditional.append(' ').append(mTerminalSsi);

            if((type == ADDRESS_SSI_MNI || type == ADDRESS_SSI_MNI_EXTERNAL) && elementLength >= 52)
            {
                mAdditional.append(" MCC:").append(value(start + 28, 10)).append(" MNC:")
                    .append(value(start + 38, 14));
            }
        }
        else if(elementLength > 4)
        {
            mAdditional.append(' ').append(toHex(start + 4, elementLength - 4));
        }
    }

    /**
     * Number of bits parsed, from the start of the message to the end of the last information element that was parsed
     */
    public int getParsedLength()
    {
        return mPointer;
    }

    /**
     * Location shape (clause 6.3.49)
     */
    public int getLocationShape()
    {
        return mLocationShape;
    }

    /**
     * Indicates if the PDU ended before all of its mandatory information elements
     */
    public boolean isTruncated()
    {
        return mTruncated;
    }

    @Override
    public boolean hasPosition()
    {
        return mHasPosition;
    }

    @Override
    public double getLatitude()
    {
        return mLatitude;
    }

    @Override
    public double getLongitude()
    {
        return mLongitude;
    }

    @Override
    public Double getSpeed()
    {
        return mSpeed;
    }

    @Override
    public Double getHeading()
    {
        return mHeading;
    }

    @Override
    public String getReasonForSending()
    {
        return mReasonForSending;
    }

    @Override
    public int getTerminalSsi()
    {
        return mTerminalSsi;
    }

    @Override
    public String getPduName()
    {
        return "LIP LONG LOCATION REPORT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(!mLocation.isEmpty())
        {
            sb.append(' ').append(mLocation);
        }

        if(!mVelocity.isEmpty())
        {
            sb.append(' ').append(mVelocity);
        }

        sb.append(" TIME:").append(mTime);
        sb.append(mAdditional);

        if(mTruncated)
        {
            sb.append(" TRUNCATED");
        }
    }
}
