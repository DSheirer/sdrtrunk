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

/**
 * LIP SHORT LOCATION REPORT PDU (ETSI TS 100 392-18-1 clause 6.2.1)
 */
public class LipShortLocationReport extends LipLocationReport
{
    private static final IntField TIME_ELAPSED = IntField.range(10, 11);
    private static final IntField LONGITUDE = IntField.range(12, 36);
    private static final IntField LATITUDE = IntField.range(37, 60);
    private static final IntField POSITION_ERROR = IntField.range(61, 63);
    private static final IntField HORIZONTAL_VELOCITY = IntField.range(64, 70);
    private static final IntField DIRECTION_OF_TRAVEL = IntField.range(71, 74);
    private static final int TYPE_OF_ADDITIONAL_DATA = 75;
    private static final IntField ADDITIONAL_DATA = IntField.range(76, 83);

    public LipShortLocationReport(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getTimeElapsed()
    {
        return getInt(TIME_ELAPSED);
    }

    public int getPositionError()
    {
        return getInt(POSITION_ERROR);
    }

    /**
     * The MS sets the position error to not known when it failed to acquire a location (clause 6.2.1 note 4)
     */
    @Override
    public boolean hasPosition()
    {
        return getPositionError() != LipValues.POSITION_ERROR_NOT_KNOWN;
    }

    @Override
    public double getLatitude()
    {
        return LipValues.latitude(getInt(LATITUDE));
    }

    @Override
    public double getLongitude()
    {
        return LipValues.longitude(getInt(LONGITUDE));
    }

    public int getHorizontalVelocity()
    {
        return getInt(HORIZONTAL_VELOCITY);
    }

    @Override
    public Double getSpeed()
    {
        return LipValues.velocity(getHorizontalVelocity());
    }

    /**
     * Direction of travel, or null when the speed is not known
     */
    @Override
    public Double getHeading()
    {
        return getSpeed() != null ? LipValues.direction(getInt(DIRECTION_OF_TRAVEL)) : null;
    }

    /**
     * Indicates if the additional data is user defined data rather than the reason for sending
     */
    public boolean hasUserDefinedData()
    {
        return getMessage().get(TYPE_OF_ADDITIONAL_DATA);
    }

    @Override
    public String getReasonForSending()
    {
        return hasUserDefinedData() ? null : LipValues.reasonForSending(getInt(ADDITIONAL_DATA));
    }

    @Override
    public String getPduName()
    {
        return "LIP SHORT LOCATION REPORT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" LAT:").append(LipValues.coordinate(getLatitude()));
        sb.append(" LON:").append(LipValues.coordinate(getLongitude()));
        sb.append(" POSITION ERROR:").append(LipValues.positionError(getPositionError()));
        sb.append(" SPEED:").append(LipValues.velocityLabel(getHorizontalVelocity()));

        if(getHeading() != null)
        {
            sb.append(" HEADING:").append(LipValues.format(getHeading()));
        }

        sb.append(" TIME ELAPSED:").append(LipValues.timeElapsed(getTimeElapsed()));

        if(hasUserDefinedData())
        {
            sb.append(" USER DATA:").append(getInt(ADDITIONAL_DATA));
        }
        else
        {
            sb.append(" REASON:").append(getReasonForSending());
        }
    }
}
