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
import io.github.dsheirer.bits.FragmentedIntField;
import java.util.StringJoiner;

/**
 * Telemetry report: T# followed by a sequence number, five analog values, eight digital values and a comment.  For
 * example: T#005,199,000,255,073,123,01101001
 */
public class TelemetryReport extends APRSMessage
{
    private static final int SEQUENCE_START = 2;
    private static final int ANALOG_CHANNEL_COUNT = 5;
    private static final int DIGITAL_CHANNEL_COUNT = 8;
    //Least significant bit of each ASCII digit
    private static final FragmentedIntField DIGITAL = FragmentedIntField.of(7, 15, 23, 31, 39, 47, 55, 63);
    private static final String NUMBER = "-?(\\d+\\.?\\d*|\\.\\d+)";
    private final String mSequence;
    private final double[] mAnalog = new double[ANALOG_CHANNEL_COUNT];
    private int mDigitalStart = -1;
    private int mCommentStart;

    /**
     * Constructs an instance
     */
    public TelemetryReport(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        InformationField information = getInformation();
        int end = information.indexOf(',', SEQUENCE_START);

        //Some devices don't have a comma after the MIC sequence identifier
        if(information.startsWith("MIC", SEQUENCE_START) && !information.is(SEQUENCE_START + 3, ','))
        {
            end = SEQUENCE_START + 2;
        }

        mSequence = end > 0 ? information.getText(SEQUENCE_START, information.is(end, ',') ? end : end + 1) :
            information.getText(SEQUENCE_START);
        int start = end > 0 ? end + 1 : information.length();

        for(int channel = 0; channel < ANALOG_CHANNEL_COUNT; channel++)
        {
            int next = information.indexOf(',', start);
            String value = next >= 0 ? information.getText(start, next) : information.getText(start);
            mAnalog[channel] = value.matches(NUMBER) ? Double.parseDouble(value) : Double.NaN;
            start = next >= 0 ? next + 1 : information.length();
        }

        mCommentStart = start;

        if(isDigital(start))
        {
            mDigitalStart = start;
            mCommentStart += DIGITAL_CHANNEL_COUNT;
        }
    }

    private boolean isDigital(int start)
    {
        for(int x = 0; x < DIGITAL_CHANNEL_COUNT; x++)
        {
            if(!getInformation().is(start + x, '0') && !getInformation().is(start + x, '1'))
            {
                return false;
            }
        }

        return true;
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.TELEMETRY;
    }

    /**
     * Sequence number, or MIC
     */
    public String getSequence()
    {
        return mSequence;
    }

    /**
     * Raw analog value
     * @param channel 1 - 5
     * @return value or NaN if it's missing or not a number
     */
    public double getAnalog(int channel)
    {
        return mAnalog[channel - 1];
    }

    /**
     * Indicates if the report has the digital values
     */
    public boolean hasDigital()
    {
        return mDigitalStart >= 0;
    }

    /**
     * Digital values, where the most significant bit is channel 1
     */
    public int getDigital()
    {
        return hasDigital() ? getInformation().getInt(DIGITAL, mDigitalStart) : 0;
    }

    /**
     * Digital value
     * @param channel 1 - 8
     */
    public boolean isDigitalSet(int channel)
    {
        return hasDigital() && getInformation().get((channel - 1) * 8 + 7, mDigitalStart);
    }

    /**
     * Comment
     */
    public String getComment()
    {
        return getInformation().getText(mCommentStart);
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");
        joiner.add("SEQUENCE:" + getSequence());

        for(int channel = 1; channel <= ANALOG_CHANNEL_COUNT; channel++)
        {
            double value = getAnalog(channel);

            if(!Double.isNaN(value))
            {
                joiner.add("A" + channel + ":" + (value == Math.rint(value) ? String.valueOf((long)value) :
                    String.valueOf(value)));
            }
        }

        if(hasDigital())
        {
            joiner.add("DIGITAL:" + getInformation().getText(mDigitalStart, mDigitalStart + DIGITAL_CHANNEL_COUNT));
        }

        if(!getComment().isEmpty())
        {
            joiner.add(getComment());
        }

        return joiner.toString();
    }
}
