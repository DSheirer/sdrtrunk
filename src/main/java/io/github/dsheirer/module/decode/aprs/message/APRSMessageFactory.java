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

/**
 * Creates the message class for an AX.25 frame.
 */
public class APRSMessageFactory
{
    //A position report can follow a TNC's beacon text in a frame that doesn't have a data type identifier
    private static final int MAXIMUM_POSITION_START = 40;
    private static final int ADDRESSEE_END = 10;

    /**
     * Constructor is hidden
     */
    private APRSMessageFactory()
    {
    }

    /**
     * Creates a message.
     * @param message with the frame content, including the frame check sequence (FCS), and at least two addresses.
     * @param valid true if the frame passed the FCS
     * @param timestamp when the frame was received
     * @return message, that is an AX.25 message when the frame doesn't carry APRS.
     */
    public static AX25Message create(BinaryMessage message, boolean valid, long timestamp)
    {
        AX25Message ax25 = new AX25Message(message, valid, timestamp);
        InformationField information = ax25.getInformation();

        if(!ax25.isAPRSFrame() || information.length() == 0)
        {
            return ax25;
        }

        return switch(information.getOctet(0))
        {
            case '!' -> information.is(1, '!') ? new UltimeterLoggingWeather(message, valid, timestamp) :
                new PositionReport(message, valid, timestamp, 0);
            case '=' -> new PositionReport(message, valid, timestamp, 0);
            case '/', '@' -> new TimestampedPositionReport(message, valid, timestamp);
            case '`', '\'', 0x1C, 0x1D -> new MicEReport(message, valid, timestamp);
            case ';' -> new ObjectReport(message, valid, timestamp);
            case ')' -> new ItemReport(message, valid, timestamp);
            case '>' -> new StatusReport(message, valid, timestamp);
            case ':' -> createAddressed(information, message, valid, timestamp);
            case 'T' -> information.is(1, '#') ? new TelemetryReport(message, valid, timestamp) :
                createUnknown(information, message, valid, timestamp);
            case '_' -> new PositionlessWeatherReport(message, valid, timestamp);
            case '$' -> createRawGPS(information, message, valid, timestamp);
            case '#', '*' -> new PeetBrosWeather(message, valid, timestamp);
            case '%' -> new AgreloBearing(message, valid, timestamp);
            case '?' -> new GeneralQuery(message, valid, timestamp);
            case '<' -> new StationCapabilities(message, valid, timestamp);
            case '[' -> new MaidenheadBeacon(message, valid, timestamp);
            case '{' -> new UserDefined(message, valid, timestamp);
            case '}' -> new ThirdParty(message, valid, timestamp);
            case ',' -> new TestData(message, valid, timestamp);
            case '&', '+', '.' -> new ReservedData(message, valid, timestamp);
            default -> createUnknown(information, message, valid, timestamp);
        };
    }

    /**
     * Creates a position report if there's one after other text, or an unknown message.
     */
    private static AX25Message createUnknown(InformationField information, BinaryMessage message, boolean valid,
                                             long timestamp)
    {
        int start = information.indexOf('!', 1);

        if(start > 0 && start < MAXIMUM_POSITION_START)
        {
            PositionReport report = new PositionReport(message, valid, timestamp, start);

            if(report.hasPosition())
            {
                return report;
            }
        }

        return new UnknownAPRS(message, valid, timestamp);
    }

    /**
     * Creates a message, bulletin, acknowledgement, query or telemetry definition
     */
    private static AX25Message createAddressed(InformationField information, BinaryMessage message, boolean valid,
                                               long timestamp)
    {
        if(!information.is(ADDRESSEE_END, ':'))
        {
            return new UnknownAPRS(message, valid, timestamp);
        }

        if(information.startsWith("BLN", 1))
        {
            if(!information.isDigit(4))
            {
                return new Announcement(message, valid, timestamp);
            }

            return information.getText(5, ADDRESSEE_END).isBlank() ? new Bulletin(message, valid, timestamp) :
                new GroupBulletin(message, valid, timestamp);
        }

        if(information.startsWith("NWS-", 1) || information.startsWith("NWS_", 1) ||
            information.startsWith("SKY", 1) || information.startsWith("CWA", 1) || information.startsWith("BOM", 1))
        {
            return new NWSBulletin(message, valid, timestamp);
        }

        int text = AddressedMessage.TEXT_START;

        if(information.startsWith("ack", text) && isIdentifier(information, text + 3))
        {
            return new MessageAcknowledge(message, valid, timestamp);
        }

        if(information.startsWith("rej", text) && isIdentifier(information, text + 3))
        {
            return new MessageReject(message, valid, timestamp);
        }

        if(information.startsWith("PARM.", text))
        {
            return new TelemetryParameterNames(message, valid, timestamp);
        }

        if(information.startsWith("UNIT.", text))
        {
            return new TelemetryUnits(message, valid, timestamp);
        }

        if(information.startsWith("EQNS.", text))
        {
            return new TelemetryCoefficients(message, valid, timestamp);
        }

        if(information.startsWith("BITS.", text))
        {
            return new TelemetryBitSense(message, valid, timestamp);
        }

        if(information.is(text, '?'))
        {
            return new DirectedQuery(message, valid, timestamp);
        }

        return new TextMessage(message, valid, timestamp);
    }

    /**
     * Indicates if the remaining text is a message identifier, so that a text message that starts with ack or rej isn't
     * mistaken for an acknowledgement.
     */
    private static boolean isIdentifier(InformationField information, int start)
    {
        return information.getText(start).trim().matches("[A-Za-z0-9]{1,5}(}[A-Za-z0-9]{0,5})?");
    }

    /**
     * Creates a message for GPS receiver output, or for the weather station that shares the data type identifier.
     */
    private static AX25Message createRawGPS(InformationField information, BinaryMessage message, boolean valid,
                                            long timestamp)
    {
        if(information.startsWith("ULTW", 1))
        {
            return new UltimeterPacketWeather(message, valid, timestamp);
        }

        return switch(information.getText(3, 6))
        {
            case "GGA" -> new RawGPSFix(message, valid, timestamp);
            case "GLL" -> new RawGPSGeographicPosition(message, valid, timestamp);
            case "RMC" -> new RawGPSNavigation(message, valid, timestamp);
            case "VTG" -> new RawGPSVelocity(message, valid, timestamp);
            case "WPL" -> new RawGPSWaypoint(message, valid, timestamp);
            default -> new RawGPS(message, valid, timestamp);
        };
    }
}
