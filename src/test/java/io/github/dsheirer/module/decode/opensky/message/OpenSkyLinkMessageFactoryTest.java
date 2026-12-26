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
package io.github.dsheirer.module.decode.opensky.message;

import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Link messages from the DART recordings */
class OpenSkyLinkMessageFactoryTest
{
    private static <T extends OpenSkyLinkMessage> T broadcast(Class<T> type, String hex)
    {
        return assertInstanceOf(type, OpenSkyLinkMessageFactory.create(HexFormat.of().parseHex(hex), true));
    }

    private static <T extends OpenSkyLinkMessage> T unit(Class<T> type, String hex)
    {
        return assertInstanceOf(type, OpenSkyLinkMessageFactory.create(HexFormat.of().parseHex(hex), false));
    }

    @Test
    void site()
    {
        SiteBroadcast site = broadcast(SiteBroadcast.class,
            "2A1EDA07424F41380477000500A93AF1FFA42B080202426801000003D60001427A01000003D600");
        assertEquals(2010, site.getSite());
        assertEquals("BOA8", site.getSiteName());
        assertEquals(11172, site.getSystem());
        assertEquals(214, site.getRegion());
        assertEquals(8, site.getTimeslotCount());
        assertEquals(List.of(360, 378), site.getChannels());
        assertEquals(List.of(2, 1), site.getChannelIndexes());
        assertEquals("32.7799, -96.8023", site.getLocation());
        assertEquals("SITE 2010 BOA8 SYSTEM 11172 REGION 214 CHANNELS [360, 378] LOCATION 32.7799, -96.8023",
            site.toString());
        NeighborBroadcast neighbor = broadcast(NeighborBroadcast.class,
            "2A1F621B3730312C04D7090500005AF1FFA42B040101428801000000D600");
        assertEquals("33.0199, -96.0000", neighbor.getLocation());
        assertEquals(List.of(392), neighbor.getChannels());
    }

    @Test
    void neighborList()
    {
        NeighborListBroadcast list = broadcast(NeighborListBroadcast.class, "2A204A1F02DA0700F20300");
        assertEquals(8010, list.getSite());
        assertEquals(List.of(2010, 1010), list.getNeighbors());
    }

    @Test
    void callsign()
    {
        CallsignBroadcast callsign = broadcast(CallsignBroadcast.class,
            "2A216C0505004D3FF1FF4239010000084B4E474B34363500");
        assertEquals("CALLSIGN KNGK465 CHANNEL 313 LOCATION 32.9068, -96.6835", callsign.toString());
    }

    @Test
    void periodic()
    {
        assertEquals("562BBE80", broadcast(PeriodicBroadcast.class, "2A28562BBE80000002023508024108").getValue());
    }

    @Test
    void temporaryEquipmentIdentifiers()
    {
        //Three and two octet identifiers
        TeiAssignment assignment = broadcast(TeiAssignment.class, "0F02A4011A0001660082C5040F0F0032030000050F00000000");
        assertEquals(8418, assignment.getTei());
        assertEquals("A4011A000166", assignment.getEquipmentId());
        assertEquals("040F0F0032030000050F00000000", assignment.getParameters());
        assignment = broadcast(TeiAssignment.class, "0F02A4011E0242036843040F0F0032030000050F00000000");
        assertEquals(3361, assignment.getTei());
        assertEquals("A4011E024203", assignment.getEquipmentId());
        assertEquals(6837, broadcast(TeiRemoval.class, "0F06D46B").getTei());
        assertEquals(13915, broadcast(TeiRemoval.class, "0F0600D8B7").getTei());
    }

    @Test
    void registration()
    {
        RegistrationAccept registration = unit(RegistrationAccept.class,
            "0003073100000A8038D7050204B0690200016A01146408073100000A80000A65022E2067000100");
        assertEquals("10.128.56.215", registration.getAddress().toString());
        assertEquals("10.128.0.10", registration.getGateway().toString());
        assertEquals(11808, registration.getPort());
        assertEquals(1200, registration.getLifetime());
        //Has an additional element, and a longer last element
        registration = unit(RegistrationAccept.class, "0003073100000A803A0805020E106B02003C690200006A011464080731" +
            "00000A80000A65022E2067000A0049079600000007FF00");
        assertEquals("10.128.58.8", registration.getAddress().toString());
        assertEquals(3600, registration.getLifetime());
    }

    @Test
    void service()
    {
        assertTrue(unit(ServiceMessage.class, "000B68000449079C00").isSignOff());
        ServiceMessage service = unit(ServiceMessage.class, "000B68000849079A0000007FFF");
        assertFalse(service.isSignOff());
        assertEquals(ServiceMessage.TYPE_REGISTERED, service.getType());
        assertEquals(0x96, unit(ServiceMessage.class, "000B6800094907960500003FFF00").getType());
    }

    @Test
    void security()
    {
        SecurityMessage first = unit(SecurityMessage.class, "C1000420" + "00".repeat(125));
        assertTrue(first.hasMoreSegments());
        assertTrue(first.isEmpty());
        SecurityMessage last = unit(SecurityMessage.class, "4100000001");
        assertFalse(last.hasMoreSegments());
        assertFalse(last.isEmpty());
    }

    @Test
    void onlyUnknownMessagesShowRawContent()
    {
        assertEquals("REGISTRATION ACCEPT IP:10.128.56.215 LIFETIME:1200 GATEWAY:10.128.0.10:11808",
            unit(RegistrationAccept.class,
                "0003073100000A8038D7050204B0690200016A01146408073100000A80000A65022E2067000100").toString());
        assertEquals("SIGN OFF", unit(ServiceMessage.class, "000B68000449079C00").toString());
        assertEquals("SERVICE MESSAGE TYPE:9A", unit(ServiceMessage.class, "000B68000849079A0000007FFF").toString());
        assertEquals("ASSIGN TEI:8418 EQUIPMENT:A4011A000166", broadcast(TeiAssignment.class,
            "0F02A4011A0001660082C5040F0F0032030000050F00000000").toString());
        assertEquals("PERIODIC BROADCAST 562BBE80",
            broadcast(PeriodicBroadcast.class, "2A28562BBE80000002023508024108").toString());
        assertEquals("UNKNOWN MSG:2A9901", broadcast(UnknownLinkMessage.class, "2A9901").toString());
    }

    @Test
    void rejectsWrongLengths()
    {
        for(String hex : List.of("2A", "2A1E", "2A204A1F03DA0700F20300", "2A21", "2A2800", "2A99", "0F02A401", "0F06", "0F06D4",
            "2A216C0505004D3FF1FF4239010000004B"))
        {
            broadcast(UnknownLinkMessage.class, hex);
        }

        String registration = "0003073100000A8038D7050204B0690200016A01146408073100000A80000A65022E2067000100";

        for(int x = 2; x < registration.length(); x += 2)
        {
            //Some of the shortened messages end with a complete element
            OpenSkyLinkMessageFactory.create(HexFormat.of().parseHex(registration.substring(0, x)), false).toString();
        }

        unit(UnknownLinkMessage.class, registration.substring(0, 30));
        unit(UnknownLinkMessage.class, "0003073100000A8038D7");
        unit(UnknownLinkMessage.class, "000B68000549079C00");
        //The same content in a frame to one unit isn't a broadcast
        unit(UnknownLinkMessage.class, "2A204A1F02DA0700F20300");
    }
}
