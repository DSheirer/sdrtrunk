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

/** Link messages from the DART and Centerpoint Energy recordings */
class LinkMessageFactoryTest
{
    private static <T extends LinkMessage> T broadcast(Class<T> type, String hex)
    {
        return assertInstanceOf(type, LinkMessageFactory.create(HexFormat.of().parseHex(hex), true));
    }

    private static <T extends LinkMessage> T unit(Class<T> type, String hex)
    {
        return assertInstanceOf(type, LinkMessageFactory.create(HexFormat.of().parseHex(hex), false));
    }

    @Test
    void site()
    {
        SiteBroadcast site = broadcast(SiteBroadcast.class,
            "2A1EDA07424F41380477000500A93AF1FFA42B080202426801000003D60001427A01000003D600");
        assertEquals(2010, site.getSite());
        assertEquals("BOA8", site.getSiteName());
        assertEquals(214, site.getRegion());
        assertEquals(8, site.getTimeslotCount());
        assertEquals(List.of(360, 378), site.getChannels());
        assertEquals(List.of(2, 1), site.getChannelIndexes());
        assertEquals("32.7799, -96.8023", site.getLocation());
        assertEquals("SITE 2010 BOA8 REGION 214 CHANNELS [360 (857.2375 MHz), 378 (857.6875 MHz)] LOCATION 32.7799, -96.8023",
            site.toString());
        NeighborBroadcast neighbor = broadcast(NeighborBroadcast.class,
            "2A1F621B3730312C04D7090500005AF1FFA42B040101428801000000D600");
        assertEquals("33.0199, -96.0000", neighbor.getLocation());
        assertEquals(List.of(392), neighbor.getChannels());
    }

    /** Site channel in an unknown band has only the number */
    @Test
    void unknownBand()
    {
        NeighborBroadcast neighbor = broadcast(NeighborBroadcast.class,
            "2A1F621B3730312C04D7090500005AF1FFA42B040101408801000000D600");
        assertEquals(List.of("392"), neighbor.getFormattedChannels());
    }

    /** Neighbor names are sent in lower case, and names can be shorter than four characters */
    @Test
    void neighborName()
    {
        NeighborBroadcast neighbor = broadcast(NeighborBroadcast.class,
            "2A1F0E007468770004B9910400136CF1FFA42B0C030142D101000000110002421E01000000110003424F010000001100");
        assertEquals("THW", neighbor.getSiteName());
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
        assertEquals("CALLSIGN KNGK465 CHANNEL 313 (856.0625 MHz) LOCATION 32.9068, -96.6835", callsign.toString());
    }

    @Test
    void talkgroupSet()
    {
        TalkgroupSetBroadcast set = broadcast(TalkgroupSetBroadcast.class, "2A28562BBE80000002023508024108");
        assertEquals(11094, set.getGroup());
        assertEquals(List.of(2101, 2113), set.getTalkgroups());
        //Centerpoint Energy
        set = broadcast(TalkgroupSetBroadcast.class,
            "2A28A8EE208000000D026004028C0502F00502540602FC03021C0702E20402B80602320A02E407022805028007024808");
        assertEquals(61096, set.getGroup());
        assertEquals(List.of(1120, 1420, 1520, 1620, 1020, 1820, 1250, 1720, 2610, 2020, 1320, 1920, 2120),
            set.getTalkgroups());
    }

    /** Broadcasts that name the channels, from Centerpoint Energy */
    @Test
    void channelNames()
    {
        ChannelBroadcast channel = broadcast(ChannelBroadcast.class,
            "2A100E0001B9910400136CF1FF0054485732000004081E010204001100000000");
        assertEquals(14, channel.getSite());
        assertEquals(List.of(new ChannelInformation.Channel("THW2", 8, 286, 2, 17)), channel.getChannels());
        assertEquals("THIS CHANNEL AT SITE 14 CHANNELS [THW2:286 (855.3875 MHz)] LOCATION 29.9449, -95.5373", channel.toString());
        OtherChannelBroadcast other = broadcast(OtherChannelBroadcast.class,
            "2A110E0001B9910400136CF1FF0C000154485733000004084F010304001100000000");
        assertEquals("OTHER CHANNEL AT SITE 14 CHANNELS [THW3:335 (856.6125 MHz)] LOCATION 29.9449, -95.5373", other.toString());
        NeighborChannelBroadcast neighbor = broadcast(NeighborChannelBroadcast.class,
            "2A160C01000200030007000A000C00100012001300160018000E0000B9910400136CF1FF000C00037468773100000408D1010104001100" +
                "00000074687732000004081E01020400110000000074687733000004084F010304001100000000");
        assertEquals("NEIGHBOR 14 CHANNELS [THW1:465 (859.8625 MHz), THW2:286 (855.3875 MHz), " +
            "THW3:335 (856.6125 MHz)] LOCATION 29.9449, -95.5373", neighbor.toString());
        assertEquals(List.of(1, 2, 3), neighbor.getChannels().stream().map(ChannelInformation.Channel::index).toList());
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
        service = unit(ServiceMessage.class, "000B6800094907960500003FFF00");
        assertEquals(0x96, service.getType());
        assertTrue(service.getTalkgroupSets().isEmpty());
        service = unit(ServiceMessage.class,
            "000B6800204908965F00007FFF000000028E0AEEA8008000001AAA8E0AEE5A018000000555");
        assertEquals(List.of(new ServiceMessage.TalkgroupSet(61096, 0x1AAA), new ServiceMessage.TalkgroupSet(61018, 0x555)),
            service.getTalkgroupSets());
        assertEquals("SERVICE MESSAGE TYPE:96 TALKGROUP SETS [61096, 61018]", service.toString());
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
        assertEquals("TALKGROUP SET 11094 TALKGROUPS [2101, 2113]",
            broadcast(TalkgroupSetBroadcast.class, "2A28562BBE80000002023508024108").toString());
        assertEquals("UNKNOWN MSG:2A9901", broadcast(UnknownLinkMessage.class, "2A9901").toString());
    }

    @Test
    void rejectsWrongLengths()
    {
        for(String hex : List.of("2A", "2A1E", "2A204A1F03DA0700F20300", "2A21", "2A2800",
            "2A28562BBE800000030235080241", "2A10", "2A11", "2A16", "2A1600", "2A160C0100", "2A99", "0F02A401", "0F06", "0F06D4",
            "2A216C0505004D3FF1FF4239010000004B"))
        {
            broadcast(UnknownLinkMessage.class, hex);
        }

        String registration = "0003073100000A8038D7050204B0690200016A01146408073100000A80000A65022E2067000100";

        for(int x = 2; x < registration.length(); x += 2)
        {
            //Some of the shortened messages end with a complete element
            LinkMessageFactory.create(HexFormat.of().parseHex(registration.substring(0, x)), false).toString();
        }

        unit(UnknownLinkMessage.class, registration.substring(0, 30));
        unit(UnknownLinkMessage.class, "0003073100000A8038D7");
        unit(UnknownLinkMessage.class, "000B68000549079C00");
        //The same content in a frame to one unit isn't a broadcast
        unit(UnknownLinkMessage.class, "2A204A1F02DA0700F20300");
    }
}
