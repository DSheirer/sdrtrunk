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
import java.util.List;
import java.util.StringJoiner;

/**
 * Coefficients of a station's analog telemetry channels (EQNS.), where value = a * raw * raw + b * raw + c.
 */
public class TelemetryCoefficients extends TelemetryDefinition
{
    private static final int COEFFICIENT_COUNT = 3;

    /**
     * Constructs an instance
     */
    public TelemetryCoefficients(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.TELEMETRY_COEFFICIENTS;
    }

    /**
     * Coefficients of an analog channel.  Omitted coefficients have the default value that leaves the raw value as is.
     * @param channel 1 - 5
     * @return coefficients a, b and c
     */
    public double[] getCoefficients(int channel)
    {
        List<String> values = getValues();
        double[] coefficients = {0, 1, 0};

        for(int x = 0; x < COEFFICIENT_COUNT; x++)
        {
            int index = (channel - 1) * COEFFICIENT_COUNT + x;

            if(index < values.size() && !values.get(index).isBlank())
            {
                try
                {
                    coefficients[x] = Double.parseDouble(values.get(index).trim());
                }
                catch(NumberFormatException _)
                {
                    //Keep the default
                }
            }
        }

        return coefficients;
    }

    /**
     * Converts a raw telemetry value
     * @param channel 1 - 5
     * @param raw value from the telemetry report
     * @return converted value
     */
    public double convert(int channel, double raw)
    {
        double[] coefficients = getCoefficients(channel);
        return (coefficients[0] * raw + coefficients[1]) * raw + coefficients[2];
    }

    @Override
    public String getDetails()
    {
        StringJoiner joiner = new StringJoiner(" ");
        joiner.add("STATION:" + getAddressee());

        for(int channel = 1; channel <= ANALOG_CHANNEL_COUNT; channel++)
        {
            double[] coefficients = getCoefficients(channel);
            joiner.add("A" + channel + ":" + coefficients[0] + "," + coefficients[1] + "," + coefficients[2]);
        }

        return joiner.toString();
    }
}
