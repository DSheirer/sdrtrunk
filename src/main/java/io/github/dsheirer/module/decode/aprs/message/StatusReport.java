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
import io.github.dsheirer.module.decode.aprs.message.component.APRSSymbol;
import io.github.dsheirer.module.decode.aprs.message.component.APRSTimestamp;
import io.github.dsheirer.module.decode.aprs.message.component.MaidenheadLocator;

/**
 * Status report: status text, that can start with a timestamp or with a Maidenhead locator and symbol, and can end with
 * the antenna heading and effective radiated power.
 */
public class StatusReport extends APRSMessage implements ILocatedMessage
{
    private static final IntField SYMBOL_TABLE = IntField.length8(0);
    private static final IntField SYMBOL_CODE = IntField.length8(8);
    private static final int SYMBOL_LENGTH = 2;
    //Beam heading and power: ^HP at the end of the text
    private static final IntField BEAM_IDENTIFIER = IntField.length8(0);
    private static final IntField BEAM_HEADING = IntField.length8(8);
    private static final IntField BEAM_POWER = IntField.length8(16);
    private static final int BEAM_LENGTH = 3;

    private APRSTimestamp mReportTime;
    private MaidenheadLocator mLocator;
    private APRSSymbol mSymbol;
    private int mTextStart = CONTENT_START;
    private int mTextEnd;

    /**
     * Constructs an instance
     */
    public StatusReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        InformationField information = getInformation();
        mTextEnd = information.length();
        APRSTimestamp reportTime = new APRSTimestamp(information, CONTENT_START, false);
        MaidenheadLocator locator = new MaidenheadLocator(information, CONTENT_START);

        if(reportTime.isValid())
        {
            mReportTime = reportTime;
            mTextStart += reportTime.getLength();
        }
        else if(locator.isValid())
        {
            int symbolStart = CONTENT_START + locator.getLength();
            int end = symbolStart + SYMBOL_LENGTH;
            APRSSymbol symbol = new APRSSymbol((char)information.getInt(SYMBOL_TABLE, symbolStart),
                (char)information.getInt(SYMBOL_CODE, symbolStart));

            //The text is separated from the symbol by a space
            if(symbol.isValid() && (end == information.length() || information.is(end, ' ')))
            {
                mLocator = locator;
                mSymbol = symbol;
                mTextStart = end;
            }
        }

        if(hasBeam(information.length() - BEAM_LENGTH))
        {
            mTextEnd -= BEAM_LENGTH;
        }
    }

    private boolean hasBeam(int start)
    {
        return start >= mTextStart && getInformation().getInt(BEAM_IDENTIFIER, start) == '^' &&
            getBeamHeading(start) >= 0 && getBeamPower(start) > 0;
    }

    /**
     * Heading: 0-9 for 0 to 90 degrees and A-Z for 100 to 350 degrees
     */
    private int getBeamHeading(int start)
    {
        int value = getInformation().getInt(BEAM_HEADING, start);
        return value >= '0' && value <= '9' ? (value - '0') * 10 : value >= 'A' && value <= 'Z' ?
            (value - 'A' + 10) * 10 : -1;
    }

    private int getBeamPower(int start)
    {
        int value = getInformation().getInt(BEAM_POWER, start) - '0';
        return value >= 1 && value <= 27 ? value * value * 10 : -1;
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.STATUS;
    }

    /**
     * Time that the station reports for the status, or null
     */
    public APRSTimestamp getReportTime()
    {
        return mReportTime;
    }

    /**
     * Status text
     */
    public String getText()
    {
        return getInformation().getText(mTextStart, mTextEnd);
    }

    /**
     * Indicates if the report has an antenna heading and power
     */
    public boolean hasBeam()
    {
        return mTextEnd < getInformation().length();
    }

    /**
     * Antenna heading in degrees, when the report has one
     */
    public int getBeamHeading()
    {
        return getBeamHeading(mTextEnd);
    }

    /**
     * Effective radiated power in watts, when the report has an antenna heading
     */
    public int getBeamPower()
    {
        return getBeamPower(mTextEnd);
    }

    @Override
    public boolean hasPosition()
    {
        return mLocator != null;
    }

    @Override
    public GeoPosition getGeoPosition()
    {
        return hasPosition() ? mLocator.getGeoPosition() : null;
    }

    @Override
    public String getDetails()
    {
        return (mReportTime != null ? "TIME:" + mReportTime + " " : "") +
            (mLocator != null ? "GRID:" + mLocator + " SYMBOL:" + mSymbol + " " : "") +
            (hasBeam() ? "ANTENNA:" + getBeamHeading() + " DEG ERP:" + getBeamPower() + "W " : "") + getText();
    }
}
