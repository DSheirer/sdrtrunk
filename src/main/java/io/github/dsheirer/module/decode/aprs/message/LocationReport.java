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
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.aprs.message.component.BearingReport;
import io.github.dsheirer.module.decode.aprs.message.component.CommentField;
import io.github.dsheirer.module.decode.aprs.message.component.CompressedPosition;
import io.github.dsheirer.module.decode.aprs.message.component.CourseSpeed;
import io.github.dsheirer.module.decode.aprs.message.component.DataExtension;
import io.github.dsheirer.module.decode.aprs.message.component.APRSSymbol;
import io.github.dsheirer.module.decode.aprs.message.component.Position;
import io.github.dsheirer.module.decode.aprs.message.component.StormData;
import io.github.dsheirer.module.decode.aprs.message.component.WeatherData;
import java.util.StringJoiner;

/**
 * Base class for the messages that have a position with a map symbol, optionally followed by a data extension, weather,
 * a bearing or storm data that depends on the symbol, and a comment.
 */
public abstract class LocationReport extends APRSMessage implements ILocatedMessage
{
    private Position mPosition;
    private DataExtension mDataExtension;
    private WeatherData mWeather;
    private BearingReport mBearing;
    private StormData mStorm;
    private CommentField mComment;

    /**
     * Constructs an instance
     */
    protected LocationReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    /**
     * Parses the content that starts with a position.  Subclasses invoke this from the constructor.
     * @param start octet of the position
     */
    protected void parsePosition(int start)
    {
        InformationField information = getInformation();
        mPosition = Position.create(information, start);

        if(!mPosition.isValid())
        {
            mComment = new CommentField(information, start);
            return;
        }

        int end = start + mPosition.getLength();
        APRSSymbol symbol = mPosition.getSymbol();

        if(symbol.isWeatherStation())
        {
            WeatherData weather = mPosition instanceof CompressedPosition compressed && compressed.hasCourseSpeed() ?
                new WeatherData(information, end, compressed.getCourse(), (int)Math.round(compressed.getSpeed())) :
                new WeatherData(information, end);

            //A weather station symbol can also be sent without weather
            if(weather.getEnd() > end)
            {
                mWeather = weather;
                end = weather.getEnd();
            }
        }
        else if(!(mPosition instanceof CompressedPosition))
        {
            mDataExtension = DataExtension.create(information, end, symbol);

            if(mDataExtension != null)
            {
                end += DataExtension.LENGTH;
            }
        }

        if(symbol.isDirectionFinding())
        {
            BearingReport bearing = new BearingReport(information, end);

            if(bearing.isValid())
            {
                mBearing = bearing;
                end += BearingReport.LENGTH;
            }
        }
        else if(symbol.isStorm())
        {
            StormData storm = new StormData(information, end);

            if(storm.isValid())
            {
                mStorm = storm;
                end = storm.getEnd();
            }
        }

        mComment = new CommentField(information, end);
    }

    @Override
    public boolean hasPosition()
    {
        return mPosition.isValid();
    }

    /**
     * Position as encoded, without the additional precision from the comment.
     */
    public Position getPosition()
    {
        return mPosition;
    }

    @Override
    public GeoPosition getGeoPosition()
    {
        return hasPosition() ? addPrecision(mPosition, mComment) : null;
    }

    /**
     * Applies the additional precision from the comment to the position.
     */
    static GeoPosition addPrecision(Position position, CommentField comment)
    {
        double latitude = position.getLatitude();
        double longitude = position.getLongitude();
        return new GeoPosition(latitude + Math.copySign(comment.getAdditionalLatitude(), latitude),
            longitude + Math.copySign(comment.getAdditionalLongitude(), longitude));
    }

    @Override
    public double getCourse()
    {
        if(mDataExtension instanceof CourseSpeed courseSpeed)
        {
            return courseSpeed.getCourse();
        }

        //The course and speed of a weather station are the wind
        return mWeather == null && hasPosition() && mPosition instanceof CompressedPosition compressed &&
            compressed.hasCourseSpeed() ? compressed.getCourse() : 0;
    }

    @Override
    public double getSpeedKnots()
    {
        if(mDataExtension instanceof CourseSpeed courseSpeed)
        {
            return courseSpeed.getSpeed();
        }

        return mWeather == null && hasPosition() && mPosition instanceof CompressedPosition compressed &&
            compressed.hasCourseSpeed() ? compressed.getSpeed() : 0;
    }

    /**
     * Data extension or null
     */
    public DataExtension getDataExtension()
    {
        return mDataExtension;
    }

    /**
     * Weather or null
     */
    public WeatherData getWeather()
    {
        return mWeather;
    }

    /**
     * Direction finding bearing or null
     */
    public BearingReport getBearing()
    {
        return mBearing;
    }

    /**
     * Storm data or null
     */
    public StormData getStorm()
    {
        return mStorm;
    }

    /**
     * Comment
     */
    public CommentField getComment()
    {
        return mComment;
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");

        if(!hasPosition())
        {
            joiner.add("INVALID POSITION");
        }
        else
        {
            joiner.add(ILocatedMessage.format(getGeoPosition()));

            if(mPosition.getAmbiguity() > 0)
            {
                joiner.add("AMBIGUITY:" + mPosition.getAmbiguity());
            }

            joiner.add("SYMBOL:" + mPosition.getSymbol());

            if(mPosition instanceof CompressedPosition compressed && mWeather == null)
            {
                if(compressed.hasCourseSpeed())
                {
                    joiner.add(String.format("HDG:%d SPD:%.1f KTS", compressed.getCourse(), compressed.getSpeed()));
                }
                else if(compressed.hasRange())
                {
                    joiner.add(String.format("RANGE:%.1f MILES", compressed.getRange()));
                }
                else if(compressed.hasAltitude())
                {
                    joiner.add(String.format("ALTITUDE:%.0f FT", compressed.getAltitude()));
                }
            }
        }

        Object[] parts = {mDataExtension, mWeather, mBearing, mStorm, mComment};

        for(Object part : parts)
        {
            if(part != null && !part.toString().isEmpty())
            {
                joiner.add(part.toString());
            }
        }

        return joiner.toString();
    }
}
