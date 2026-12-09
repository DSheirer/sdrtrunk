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

package io.github.dsheirer.module.decode.tetra;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.event.DecodeEventType;
import io.github.dsheirer.module.decode.event.IDecodeEvent;
import io.github.dsheirer.module.decode.event.PlottableDecodeEvent;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSdsData;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipControlMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipLongLocationReport;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipShortLocationReport;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipValues;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Location information protocol (ETSI TS 100 392-18-1) PDU parsing and decoder state map events
 */
public class LipTest
{
    private static final int LIP = 0x0A;
    private static final double LATITUDE = -33.8568;
    private static final double LONGITUDE = 151.2153;
    //Resolution: 180/2^24 and 360/2^25 degrees
    private static final double TOLERANCE = 0.00002;

    private static int latitude(double degrees)
    {
        return (int)Math.round(degrees * (1 << 24) / 180.0) & 0xFFFFFF;
    }

    private static int longitude(double degrees)
    {
        return (int)Math.round(degrees * (1 << 25) / 360.0) & 0x1FFFFFF;
    }

    private static TetraContext context()
    {
        return new TetraContext(1000, 1, 1, 1, TetraLogicalChannel.SCH_F,
            new TetraAddress(TetraAddress.AddressType.SSI, 100, -1, -1), 0);
    }

    /**
     * SHORT LOCATION REPORT: PDU type 0, time elapsed, longitude, latitude, position error, horizontal velocity,
     * direction of travel, type of additional data and reason for sending
     */
    private static TetraBits shortReport(int positionError)
    {
        return new TetraBits().add(LIP, 8).add(0, 2).add(0, 2).add(longitude(LONGITUDE), 25)
            .add(latitude(LATITUDE), 24).add(positionError, 3).add(38, 7).add(4, 4).add(0, 1).add(3, 8);
    }

    private static SdsMessage sds(TetraBits bits)
    {
        return SdsMessageFactory.create(bits.message(), 3, context());
    }

    @Test
    public void valuesMatchSpecificationTables()
    {
        //Table 6.51 horizontal velocity examples
        assertEquals(28.0, LipValues.velocity(28));
        assertEquals(40.6, LipValues.velocity(38), 0.05);
        assertEquals(120, LipValues.velocity(67), 0.5);
        assertEquals(1005, LipValues.velocity(124), 1);
        assertNull(LipValues.velocity(127));
        //Table 6.49 horizontal position accuracy examples
        assertEquals("<26.8 M", LipValues.horizontalAccuracy(10));
        assertEquals("<1.2 KM", LipValues.horizontalAccuracy(30));
        //Table 6.62 location altitude
        assertEquals(-200, LipValues.altitude(1));
        assertEquals(1000, LipValues.altitude(1201));
        assertEquals(1002, LipValues.altitude(1202));
        assertEquals(2450, LipValues.altitude(1926));
        assertEquals(2525, LipValues.altitude(1927));
        assertEquals(11375, LipValues.altitude(2045));
        //Two's complement coordinates: south and west are negative
        assertEquals(-90.0, LipValues.latitude(0x800000));
        assertEquals(-180.0, LipValues.longitude(0x1000000));
        assertEquals(LATITUDE, LipValues.latitude(latitude(LATITUDE)), TOLERANCE);
        assertEquals(LONGITUDE, LipValues.longitude(longitude(LONGITUDE)), TOLERANCE);
    }

    @Test
    public void shortLocationReport()
    {
        LipShortLocationReport report = assertInstanceOf(LipShortLocationReport.class, sds(shortReport(1)));
        assertTrue(report.hasPosition());
        assertEquals(LATITUDE, report.getLatitude(), TOLERANCE);
        assertEquals(LONGITUDE, report.getLongitude(), TOLERANCE);
        assertEquals(40.6, report.getSpeed(), 0.05);
        assertEquals(90.0, report.getHeading());
        assertEquals("PUSH TO TALK", report.getReasonForSending());
        assertEquals("LIP SHORT LOCATION REPORT LAT:-33.85679 LON:151.21531 POSITION ERROR:<20 M SPEED:40.6 KM/H " +
            "HEADING:90 TIME ELAPSED:<5 SEC REASON:PUSH TO TALK", report.getDescription());
    }

    @Test
    public void shortLocationReportWithoutPosition()
    {
        LipShortLocationReport report = assertInstanceOf(LipShortLocationReport.class,
            sds(shortReport(LipValues.POSITION_ERROR_NOT_KNOWN)));
        assertFalse(report.hasPosition());
    }

    @Test
    public void longLocationReport()
    {
        TetraBits bits = new TetraBits().add(LIP, 8).add(1, 2).add(3, 4)
            //Time data: time of position, day 9 14:05:30
            .add(2, 2).add(9, 5).add(14, 5).add(5, 6).add(30, 6)
            //Location data: circle with altitude, uncertainty 10, altitude above WGS84 1201 (1000 m)
            .add(5, 4).add(longitude(LONGITUDE), 25).add(latitude(LATITUDE), 24).add(10, 6).add(0, 1).add(1201, 11)
            //Velocity data: horizontal velocity with direction of travel extended (64 = 90 degrees)
            .add(5, 3).add(20, 7).add(64, 8)
            //Acknowledgement request, reason for sending: emergency
            .add(1, 1).add(0, 1).add(2, 8)
            //Type 5: location message reference 42
            .add(6, 5).add(8, 6).add(42, 8)
            //Type 5: terminal identification, SSI 1234567
            .add(17, 5).add(28, 6).add(1, 4).add(1234567, 24);

        LipLongLocationReport report = assertInstanceOf(LipLongLocationReport.class, sds(bits));
        assertFalse(report.isTruncated());
        assertTrue(report.hasPosition());
        assertEquals(5, report.getLocationShape());
        assertEquals(LATITUDE, report.getLatitude(), TOLERANCE);
        assertEquals(LONGITUDE, report.getLongitude(), TOLERANCE);
        assertEquals(20.0, report.getSpeed());
        assertEquals(90.0, report.getHeading());
        assertEquals("EMERGENCY", report.getReasonForSending());
        assertEquals(1234567, report.getTerminalSsi());
        String description = report.getDescription();
        assertTrue(description.contains("ALTITUDE:1000 M"), description);
        assertTrue(description.contains("TIME:DAY 9 14:05:30 UTC"), description);
        assertTrue(description.contains("ACK REQUESTED MESSAGE REFERENCE:42 TERMINAL:SSI 1234567"), description);
    }

    @Test
    public void longLocationReportTruncatedOrWithoutShape()
    {
        TetraBits truncated = new TetraBits().add(LIP, 8).add(1, 2).add(3, 4).add(1, 2).add(0, 2).add(1, 4)
            .add(longitude(LONGITUDE), 25).add(latitude(LATITUDE), 10);
        LipLongLocationReport report = assertInstanceOf(LipLongLocationReport.class, sds(truncated));
        assertTrue(report.isTruncated());
        assertFalse(report.hasPosition());

        TetraBits noShape = new TetraBits().add(LIP, 8).add(1, 2).add(3, 4).add(0, 2).add(0, 4).add(0, 3)
            .add(0, 1).add(0, 1).add(0, 8);
        report = assertInstanceOf(LipLongLocationReport.class, sds(noShape));
        assertFalse(report.isTruncated());
        assertFalse(report.hasPosition());
        assertEquals("POWER ON", report.getReasonForSending());
    }

    @Test
    public void controlMessage()
    {
        TetraBits bits = new TetraBits().add(LIP, 8).add(1, 2).add(10, 4).add(1, 1).add(0xA5, 8);
        LipControlMessage message = assertInstanceOf(LipControlMessage.class, sds(bits));
        assertEquals("LIP LOCATION REPORTING ENABLE/DISABLE RESPONSE DATA:A5", message.getDescription());
    }

    /**
     * D-SDS-DATA: PDU type 15, calling party SSI, short data type 4 with length indicator, user data, no O-bit
     */
    private static List<IDecodeEvent> receive(TetraBits lip)
    {
        String data = lip.toString();
        TetraBits pdu = new TetraBits().add(15, 5).add(1, 2).add(615, 24).add(3, 2).add(data.length(), 11)
            .add(data).add(0, 1);
        DSdsData message = assertInstanceOf(DSdsData.class,
            TetraMessageFactory.createDownlinkCmce(pdu.message(), context()));
        TetraDecoderState state = new TetraDecoderState(1, new TetraNetworkState());
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);
        state.receive(message);
        return events;
    }

    @Test
    public void locationReportIsPlottedForTheSender()
    {
        List<IDecodeEvent> events = receive(shortReport(1));
        assertEquals(1, events.size());
        PlottableDecodeEvent event = assertInstanceOf(PlottableDecodeEvent.class, events.getFirst());
        assertEquals(DecodeEventType.GPS, event.getEventType());
        assertEquals(LATITUDE, event.getLocation().getLatitude(), TOLERANCE);
        assertEquals(LONGITUDE, event.getLocation().getLongitude(), TOLERANCE);
        assertEquals(90.0, event.getHeading());
        assertEquals(1, event.getTimeslot());
        Identifier from = event.getIdentifierCollection().getIdentifiers().stream()
            .filter(identifier -> identifier.getRole() == Role.FROM).findFirst().orElseThrow();
        assertEquals(615, from.getValue());
    }

    @Test
    public void reportWithoutPositionIsNotPlotted()
    {
        List<IDecodeEvent> events = receive(shortReport(LipValues.POSITION_ERROR_NOT_KNOWN));
        assertEquals(1, events.size());
        assertFalse(events.getFirst() instanceof PlottableDecodeEvent);
        assertEquals(DecodeEventType.GPS, events.getFirst().getEventType());
        assertTrue(events.getFirst().getDetails().contains("NOT AVAILABLE"), events.getFirst().getDetails());
    }
}
