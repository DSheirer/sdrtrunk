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

package io.github.dsheirer.module.decode.aprs;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.module.decode.aprs.message.*;
import io.github.dsheirer.module.decode.aprs.message.component.CourseSpeed;
import io.github.dsheirer.module.decode.aprs.message.component.PowerHeightGain;
import io.github.dsheirer.module.decode.aprs.message.component.WeatherData;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * APRS message parsing tests, with packets from the APRS specification and from the test suite of the reference parser.
 */
public class APRSMessageTest
{
    private static final Set<APRSMessageType> TESTED = EnumSet.noneOf(APRSMessageType.class);

    private static <T extends AX25Message> T parse(Class<T> type, String content)
    {
        return assertInstanceOf(type, APRSTestPackets.content(content));
    }

    private static <T extends AX25Message> T packet(Class<T> type, String packet)
    {
        return assertInstanceOf(type, APRSTestPackets.message(packet));
    }

    private static void position(double latitude, double longitude, AX25Message message)
    {
        GeoPosition position = assertInstanceOf(ILocatedMessage.class, message).getGeoPosition();
        assertNotNull(position, message.toString());
        assertEquals(latitude, position.getLatitude(), 0.00006, message.toString());
        assertEquals(longitude, position.getLongitude(), 0.00006, message.toString());
    }

    @Test
    void addresses()
    {
        AX25Message message = packet(PositionReport.class, "OH2RDP-1>BEACON-15,OH2RDG*,WIDE:!6028.51N/02505.68E#PHG7220/" +
            "RELAY,WIDE, OH2AP Jarvenpaa");
        assertEquals("OH2RDP-1>BEACON-15,OH2RDG*,WIDE", message.getHeader());
        assertTrue(message.isRepeated());
        position(60.4752, 25.0947, message);
        assertInstanceOf(PowerHeightGain.class, ((PositionReport)message).getDataExtension());
        assertEquals("OH2RDP-1", message.getIdentifiers().getFirst().getValue());
        assertEquals(1, message.getIdentifiers().size());
    }

    @Test
    void uncompressedPosition()
    {
        PositionReport report = parse(PositionReport.class, "!602 .  S/0250 .  W#PHG7220/RELAY");
        position(-60.4167, -25.0833, report);
        assertEquals(3, report.getPosition().getAmbiguity());
        report = parse(PositionReport.class, "=60  .  S/025  .  W#");
        position(-60.5, -25.5, report);
        assertEquals(4, report.getPosition().getAmbiguity());
        assertTrue(report.isMessagingCapable());
        report = parse(PositionReport.class, "!6253.52N/02739.47E>036/010/A=000465 |!!!!!!!!!!!!!!|");
        position(62.8920, 27.6578, report);
        assertInstanceOf(CourseSpeed.class, report.getDataExtension());
        assertEquals(36, report.getCourse());
        assertEquals(10, report.getSpeedKnots());
        assertEquals(465, report.getComment().getAltitude());
        assertTrue(report.getComment().hasTelemetry());
        assertFalse(parse(PositionReport.class, "!9953.52N/02739.47E>").hasPosition());
        position(60.4752, 25.0947, parse(PositionReport.class, "TNC beacon !6028.51N/02505.68E#"));
    }

    @Test
    void timestampedPosition()
    {
        TimestampedPositionReport report = parse(TimestampedPositionReport.class,
            "/180000z0609.31S/10642.85E>058/010/A=000079 13.8V");
        position(-6.15517, 106.71417, report);
        assertEquals(79, report.getComment().getAltitude());
        assertEquals(-79, parse(TimestampedPositionReport.class, "/180000z0609.31S/10642.85E>058/010/A=-00079")
            .getComment().getAltitude());
        position(41.55055, -90.49155, parse(TimestampedPositionReport.class,
            "/102033h4133.03NX09029.49Wv204/000!W33! 12.3V 21C/A=000665"));
    }

    @Test
    void compressedPosition()
    {
        PositionReport report = parse(PositionReport.class, "!I0-X;T_Wv&{-Aigate testing");
        position(60.0520, 24.5045, report);
        assertEquals("igate testing", report.getComment().getText());
        report = parse(PositionReport.class, "!//zPHTfVv>!V_ Tero, Green Volvo 960, GGL-880|!!!!!!!!!!!!!!|");
        position(60.3582, 24.8084, report);
        assertEquals(107.57, report.getSpeedKph(), 0.01);
        report = parse(PositionReport.class, "=/5L!!<*e7>7P[");
        position(49.5, -72.75, report);
        assertEquals(88, report.getCourse());
        assertEquals(36.2, report.getSpeedKnots(), 0.05);
        position(60.15273, 24.66222, parse(PositionReport.class, "!/0(yiTc5y>{2O http://aprs.fi/!w11!"));
        assertFalse(parse(TimestampedPositionReport.class, "@075111h/@@.Y:*lol ").hasPosition());
        TimestampedPositionReport weather = parse(TimestampedPositionReport.class,
            "@011444z/:JF!T/W-_e!bg001t054r000p010P010h65b10073WS 2300 {UIV32N}");
        assertNotNull(weather.getWeather());
        assertEquals(54, weather.getWeather().getTemperature());
        assertEquals(65, weather.getWeather().getHumidity());
        assertEquals(10073, weather.getWeather().getPressure());
        assertEquals(0, weather.getSpeedKnots());
    }

    @Test
    void micE()
    {
        MicEReport report = packet(MicEReport.class, "OH7LZB-13>SX15S6:'I',l \u001C>/]");
        position(-38.2560, 145.1860, report);
        assertFalse(report.isCurrent());
        report = packet(MicEReport.class, "OH7LZB-2>TQ4W2V:`c51!f?>/]\"3x}=");
        position(41.7877, -71.4202, report);
        assertEquals(57, report.getSpeedKnots());
        assertEquals(35, report.getCourse());
        assertEquals(6, report.getAltitude());
        assertTrue(report.isCurrent());
        assertFalse(packet(MicEReport.class, "OZ2BRN-4>5U2V08:`'O<l!{,,\"4R}").hasPosition());
        report = packet(MicEReport.class, "OH7LZB-2>TQ4W2V:`c51!f?>/'102030FFff commeeeent");
        assertArrayEquals(new int[] {16, 32, 48, 255, 255}, report.getTelemetry());
        assertEquals("commeeeent", report.getComment().getText());
        assertArrayEquals(new int[] {16, 32}, packet(MicEReport.class, "OH7LZB-2>TQ4W2V:`c51!f?>/'1020 text").getTelemetry());
        assertArrayEquals(new int[] {16, 32}, packet(MicEReport.class, "OH7LZB-2>TQ4W2V:`c51!f?>/`1020").getTelemetry());
        report = packet(MicEReport.class, "OH2JCQ-9>VP1U88:'5'9\"^Rj/]\"4-}Foo !w66!Bar");
        position(60.26471, 25.18821, report);
        assertTrue(report.hasAltitude());
    }

    @Test
    void objectAndItem()
    {
        ObjectReport object = parse(ObjectReport.class, ";LEADER   *092345z4903.50N/07201.75W>088/036");
        position(49.0583, -72.0292, object);
        assertTrue(object.isLive());
        assertEquals("LEADER", object.getName().trim());
        assertEquals(88, object.getCourse());
        assertFalse(parse(ObjectReport.class, ";LEADER   _092345z4903.50N/07201.75W>088/036").isLive());
        ItemReport item = parse(ItemReport.class, ")AID #2!4903.50N/07201.75WA");
        position(49.0583, -72.0292, item);
        assertEquals("AID #2", item.getName());
        assertTrue(item.isLive());
        assertFalse(parse(ItemReport.class, ")G/WB4APR_53  .  N\\002  .  Wd").isLive());
    }

    @Test
    void status()
    {
        StatusReport report = parse(StatusReport.class, ">092345zNet Control Center");
        assertEquals("Net Control Center", report.getText());
        assertNotNull(report.getReportTime());
        assertFalse(report.hasPosition());
        report = parse(StatusReport.class, ">IO91SX/- My house");
        assertTrue(report.hasPosition());
        assertEquals("My house", report.getText().trim());
        report = parse(StatusReport.class, ">IO91SX/- ^B7");
        assertTrue(report.hasBeam());
        assertEquals(110, report.getBeamHeading());
        assertEquals(490, report.getBeamPower());
        report = parse(StatusReport.class, ">Nashville,TN>>Toronto,ON");
        assertEquals("Nashville,TN>>Toronto,ON", report.getText());
        assertTrue(parse(MaidenheadBeacon.class, "[IO91SX] 35 miles NNW of London").hasPosition());
    }

    @Test
    void messages()
    {
        TextMessage message = parse(TextMessage.class, ":OH7LZB   :Testing, 1 2 3{42");
        assertEquals("OH7LZB", message.getAddressee());
        assertEquals("Testing, 1 2 3", message.getText());
        assertEquals("42", message.getMessageId());
        assertNull(message.getReplyAcknowledge());
        assertTrue(message.getIdentifiers().stream().anyMatch(i -> i.getRole() == Role.TO && i.getValue().equals("OH7LZB")));
        message = parse(TextMessage.class, ":OH7LZB   :Testing, 1 2 3{42}f001");
        assertEquals("42", message.getMessageId());
        assertEquals("f001", message.getReplyAcknowledge());
        assertFalse(parse(TextMessage.class, ":OH7LZB   :Set {a b c d}").hasMessageId());
        assertEquals("42", parse(MessageAcknowledge.class, ":OH7LZB   :ack42").getReferencedMessageId());
        assertEquals("42", parse(MessageAcknowledge.class, ":OH7LZB   :ack42}").getReferencedMessageId());
        assertEquals("42", parse(MessageReject.class, ":OH7LZB   :rej42").getReferencedMessageId());
        parse(TextMessage.class, ":OH7LZB   :acknowledged with thanks");
        assertEquals('3', parse(Bulletin.class, ":BLN3     :Snow expected in Tampa RSN").getBulletinNumber());
        assertEquals('Q', parse(Announcement.class, ":BLNQ     :Mt St Helen digi will be QRT").getAnnouncementIdentifier());
        assertEquals("WX", parse(GroupBulletin.class, ":BLN4WX   :Stand by your snowplows").getGroup());
        parse(NWSBulletin.class, ":NWS-WARN :092010z,THUNDER_STORM,AR_ASHLEY,{S9JbA");
        assertEquals("STATIONS HEARD DIRECT", parse(DirectedQuery.class, ":KH2Z     :?APRSD").getDescription());
        parse(UnknownAPRS.class, ":short");
    }

    @Test
    void telemetry()
    {
        TelemetryReport report = parse(TelemetryReport.class, "T#324,000,038,255,.12,50.12,01000001");
        assertEquals("324", report.getSequence());
        assertEquals(38, report.getAnalog(2));
        assertEquals(0.12, report.getAnalog(4), 1e-9);
        assertEquals(50.12, report.getAnalog(5), 1e-9);
        assertEquals(0x41, report.getDigital());
        assertTrue(report.isDigitalSet(2));
        assertFalse(report.isDigitalSet(1));
        report = parse(TelemetryReport.class, "T#001,42");
        assertEquals(42, report.getAnalog(1));
        assertTrue(Double.isNaN(report.getAnalog(2)));
        assertFalse(report.hasDigital());
        assertTrue(Double.isNaN(parse(TelemetryReport.class, "T#1,1,-,3").getAnalog(2)));
        report = parse(TelemetryReport.class, "T#MIC199,000,255,073,123,01101001");
        assertEquals("MIC", report.getSequence());
        assertEquals(199, report.getAnalog(1));
        assertEquals("Btemp", parse(TelemetryParameterNames.class,
            ":N0QBF-11 :PARM.Battery,Btemp,ATemp,Pres,Alt,Camra,Chut").getAnalog().get(1));
        assertEquals("Camra", parse(TelemetryParameterNames.class,
            ":N0QBF-11 :PARM.Battery,Btemp,ATemp,Pres,Alt,Camra,Chut").getDigital().getFirst());
        assertEquals("v/100", parse(TelemetryUnits.class, ":N0QBF-11 :UNIT.v/100,deg.F,deg.F,Mbar,Kft,Click,OPEN")
            .getAnalog().getFirst());
        TelemetryCoefficients coefficients = parse(TelemetryCoefficients.class,
            ":N0QBF-11 :EQNS.0,5.2,0,0,.53,-32,3,4.39,49,-32,3,18,1,2,3");
        assertEquals(520, coefficients.convert(1, 100), 1e-9);
        assertEquals(21, coefficients.convert(2, 100), 1e-9);
        assertEquals(3 * 4 + 4.39 * 2 + 49, coefficients.convert(3, 2), 1e-9);
        TelemetryBitSense sense = parse(TelemetryBitSense.class, ":N0QBF-11 :BITS.10110000,N0QBF's Big Balloon");
        assertEquals(0xB0, sense.getSense());
        assertTrue(sense.isActiveHigh(1));
        assertFalse(sense.isActiveHigh(2));
        assertEquals("N0QBF's Big Balloon", sense.getTitle());
    }

    @Test
    void weather()
    {
        WeatherData weather = parse(PositionReport.class,
            "=6030.35N/02443.91E_150/002g004t039r001P002p004h00b10125XRSW").getWeather();
        assertEquals(150, weather.getWindDirection());
        assertEquals(2, weather.getWindSpeed());
        assertEquals(4, weather.getGust());
        assertEquals(39, weather.getTemperature());
        assertEquals(1, weather.getRainHour());
        assertEquals(2, weather.getRainMidnight());
        assertEquals(4, weather.getRain24Hours());
        assertEquals(100, weather.getHumidity());
        assertEquals(10125, weather.getPressure());
        PositionlessWeatherReport report = parse(PositionlessWeatherReport.class,
            "_12032359c180s001g002t033r010p040P080b09860h98Os010L500");
        assertEquals(180, report.getWeather().getWindDirection());
        assertEquals(33, report.getWeather().getTemperature());
        assertEquals(98, report.getWeather().getHumidity());
        assertTrue(report.getReportTime().isValid());

        UltimeterPacketWeather packet = parse(UltimeterPacketWeather.class,
            "$ULTW0053002D028D02FA2813000D87BD000103E8015703430010000C");
        assertEquals(83, packet.getWindGust());
        assertEquals(63, packet.getWindDirection());
        assertEquals(653, packet.getTemperature());
        assertEquals(10259, packet.getPressure());
        assertEquals(1000, packet.getHumidity());
        assertEquals(16, packet.getTodayRain());
        assertEquals(12, packet.getWindSpeed());
        packet = parse(UltimeterPacketWeather.class, "$ULTW00000000FFEA0000296F000A9663000103E80016025D");
        assertEquals(-22, packet.getTemperature());
        assertEquals(UltimeterWeather.UNAVAILABLE, packet.getTodayRain());

        UltimeterLoggingWeather logging = parse(UltimeterLoggingWeather.class,
            "!!00000066013D000028710166--------0158053201200210");
        assertEquals(143, logging.getWindDirection());
        assertEquals(317, logging.getTemperature());
        assertEquals(358, logging.getIndoorTemperature());
        assertEquals(10353, logging.getPressure());
        assertEquals(UltimeterWeather.UNAVAILABLE, logging.getHumidity());
        assertEquals(288, logging.getTodayRain());
        assertEquals(528, logging.getWindSpeed());

        PeetBrosWeather peet = parse(PeetBrosWeather.class, "#50B7500820082");
        assertEquals(1125, peet.getWindDirection());
        assertEquals(11, peet.getWindSpeed());
        assertEquals(61, peet.getTemperature());
        assertEquals(130, peet.getTotalRain());
        assertEquals(130, peet.getTodayRain());
        assertTrue(peet.isMetric());
        assertFalse(parse(PeetBrosWeather.class, "*7007600000000").isMetric());
    }

    @Test
    void rawGPS()
    {
        RawGPSNavigation rmc = parse(RawGPSNavigation.class,
            "$GPRMC,145526,A,3349.0378,N,08406.2617,W,23.726,27.9,121207,4.9,W*7A");
        position(33.8173, -84.1044, rmc);
        assertEquals(43.94, rmc.getSpeedKph(), 0.01);
        assertEquals(27.9, rmc.getCourse(), 0.001);
        assertTrue(rmc.isChecksumValid());
        rmc = parse(RawGPSNavigation.class, "$GPRMC,145526,A,3349.0378,N,08406.2618,W,23.726,27.9,121207,4.9,W*7A");
        assertFalse(rmc.hasPosition());
        assertFalse(parse(RawGPSNavigation.class, "$GPRMC,145526,V,,,,,,,121207,,").hasPosition());
        RawGPSFix gga = parse(RawGPSFix.class, "$GPGGA,102705,5157.9762,N,00029.3256,W,1,04,2.0,75.7,M,47.6,M,,");
        position(51.96627, -0.48876, gga);
        assertEquals(75.7, gga.getAltitude());
        position(25.99817, -80.22667, parse(RawGPSGeographicPosition.class,
            "$GPGLL,2559.8904,N,08013.6002,W,012345.123,A"));
        RawGPSVelocity vtg = parse(RawGPSVelocity.class, "$GPVTG,318.7,T,,M,35.1,N,65.0,K");
        assertEquals(318.7, vtg.getCourse());
        assertEquals(35.1, vtg.getSpeedKnots());
        RawGPSWaypoint wpl = parse(RawGPSWaypoint.class, "$GPWPL,4917.16,N,12310.64,W,003");
        position(49.286, -123.17733, wpl);
        assertEquals("003", wpl.getLocatedName());
        assertEquals("GSA", parse(RawGPS.class, "$GPGSA,A,3,04,05,,09,12").getSentenceType());
    }

    @Test
    void otherTypes()
    {
        AgreloBearing bearing = parse(AgreloBearing.class, "%175/8");
        assertTrue(bearing.hasBearing());
        assertEquals(175, bearing.getBearing());
        assertEquals(8, bearing.getQuality());
        GeneralQuery query = parse(GeneralQuery.class, "?APRS? 34.02,-117.15,0200");
        assertEquals("APRS", query.getQuery());
        assertEquals(-117.15, query.getTarget().getLongitude(), 1e-9);
        assertEquals(200, query.getRadius());
        assertNull(parse(GeneralQuery.class, "?IGATE?").getTarget());
        assertEquals("43", parse(StationCapabilities.class, "<IGATE,MSG_CNT=43,LOC_CNT=14").getCapabilities().get("MSG_CNT"));
        assertEquals("Q", parse(UserDefined.class, "{Q1qwerty").getUserIdentifier());
        assertTrue(parse(UserDefined.class, "{{zasdf").isExperimental());
        parse(TestData.class, ",191146,V,4214.2466,N,07303.5181,W,417.238,114.5,091099,14.7,W/GPS FIX");
        parse(ReservedData.class, "&reserved");
        parse(UnknownAPRS.class, "Hello world");
        ThirdParty thirdParty = parse(ThirdParty.class, "}OH2JCQ-9>VP1U88,TCPIP,OH2RDP*:'5'9\"^Rj/]\"4-}Foo !w66!Bar");
        MicEReport nested = assertInstanceOf(MicEReport.class, thirdParty.getThirdPartyMessage());
        position(60.26471, 25.18821, nested);
        assertEquals("OH2JCQ-9>VP1U88,TCPIP,OH2RDP*", nested.getHeader());
        assertNull(parse(ThirdParty.class, "}nonsense").getThirdPartyMessage());
        assertNull(parse(ThirdParty.class, "}LONGCALLSIGN>APRS:>status").getThirdPartyMessage());
    }

    @Test
    void ax25Frames()
    {
        byte[] frame = APRSTestPackets.frame("N0CALL>N1CALL:x");
        //Receive ready, with the poll/final flag and N(R) = 3
        byte[] content = java.util.Arrays.copyOf(frame, 15);
        content[14] = 0x71;
        AX25Message message = APRSTestPackets.message(APRSTestPackets.addFCS(content), true);
        assertEquals(AX25Message.class, message.getClass());
        assertEquals(AX25FrameType.RECEIVE_READY, message.getFrameType());
        assertEquals(3, message.getReceiveSequence());
        assertTrue(message.isPollFinal());
        //Information frame with N(S) = 2 and N(R) = 5
        content = java.util.Arrays.copyOf(frame, 17);
        content[14] = (byte)0xA4;
        message = APRSTestPackets.message(APRSTestPackets.addFCS(content), true);
        assertEquals(AX25FrameType.INFORMATION, message.getFrameType());
        assertEquals(2, message.getSendSequence());
        assertEquals(5, message.getReceiveSequence());
        assertEquals("x", message.getInformation().getText(0));
    }

    /**
     * Frames with an FCS error are also parsed, so any content must parse without an exception.
     */
    @Test
    void malformedContent()
    {
        String[] samples = {"!6028.51N/02505.68E#PHG7220/A=000123 !W12! |!!!!|", "=/5L!!<*e7>7P[", "@092345z4903.50N/07201.75W_220/004g005t077r000p000P000h50b09900",
            "/092345z4903.50N/07201.75W\\088/036/270/729", ";LEADER   *092345z4903.50N/07201.75W@088/036/HC/150^200/0980>090&030%040",
            ")AID #2!4903.50N/07201.75WA", ">IO91SX/- ^B7", ">092345ztext", "[IO91SX] text", ":OH7LZB   :text{42}ab",
            ":BLN4WX   :x", ":N0QBF-11 :EQNS.0,5.2,0,0,.53,-32", ":N0QBF-11 :BITS.10110000,title", ":N0QBF-11 :PARM.a,b,c,d,e,f",
            ":KH2Z     :?APRSD", ":OH7LZB   :ack42", ":OH7LZB   :rej42", ":BLN3     :x", ":N0QBF-11 :UNIT.v,deg.F",
            ":NWS-WARN :092010z,THUNDER_STORM,AR_ASHLEY", "T#324,000,038,255,.12,50.12,01000001", "_12032359c180s001g002t033r010",
            "$ULTW0053002D028D02FA2813000D87BD", "!!00000066013D000028710166", "#50B7500820082", "$GPRMC,145526,A,3349.0378,N,08406.2617,W,23.726,27.9,121207,4.9,W*7A",
            "$GPGGA,102705,5157.9762,N,00029.3256,W,1,04,2.0,75.7,M", "$GPGLL,2559.8904,N,08013.6002,W,012345,A",
            "$GPVTG,318.7,T,,M,35.1,N", "$GPWPL,4917.16,N,12310.64,W,003", "%175/8", "?APRS? 34.02,-117.15,0200", "<IGATE,MSG_CNT=43",
            "{Q1qwerty", "}OH2JCQ-9>VP1U88,TCPIP*:!6028.51N/02505.68E#", ",x", "&x", "`c51!f?>/'102030FFff text", "'5'9\"^Rj/]\"4-}Foo !w66!Bar", "Hello"};
        Random random = new Random(1);

        for(String sample : samples)
        {
            for(int length = 0; length <= sample.length(); length++)
            {
                exercise(sample.substring(0, length), random);
            }

            for(int x = 0; x < 1500; x++)
            {
                char[] characters = sample.toCharArray();

                for(int y = 0; y <= random.nextInt(4); y++)
                {
                    characters[random.nextInt(characters.length)] = (char)random.nextInt(256);
                }

                exercise(new String(characters), random);
            }
        }

        assertEquals(EnumSet.complementOf(EnumSet.of(APRSMessageType.AX25)), EnumSet.copyOf(TESTED.stream()
            .filter(type -> type != APRSMessageType.AX25).toList()), "Message types without a sample");
    }

    private static void exercise(String content, Random random)
    {
        byte[] frame = APRSTestPackets.frame("OH7LZB-2>TQ4W2V:" + content);

        if(random.nextInt(4) == 0)
        {
            //The framer verifies the first two addresses
            frame[14 + random.nextInt(frame.length - 14)] ^= (byte)(1 << random.nextInt(8));
        }

        AX25Message message = APRSTestPackets.message(frame, false);

        try
        {
            TESTED.add(message.getMessageType());
            assertNotNull(message.toString());
            assertNotNull(message.getIdentifiers());

            if(message instanceof ILocatedMessage located)
            {
                assertEquals(located.hasPosition(), located.getGeoPosition() != null);
                assertTrue(Double.isFinite(located.getCourse()) && Double.isFinite(located.getSpeedKph()));
                located.getLocatedName();
            }
        }
        catch(RuntimeException e)
        {
            throw new AssertionError("Content: " + content, e);
        }
    }
}
