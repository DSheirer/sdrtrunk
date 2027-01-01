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
        assertEquals(-92, site.getPowerProduct());
        assertEquals(43, site.getMaximumTransmitPower());
        assertTrue(site.hasDataLink());
        assertEquals(List.of(new SiteInformation.ChannelRecord(2, 66, 360, 0, 3, 214),
            new SiteInformation.ChannelRecord(1, 66, 378, 0, 3, 214)), site.getChannelRecords());
        assertEquals("BOA8", site.getSiteName());
        assertEquals(214, site.getServiceProviderNetworkId());
        assertEquals(8, site.getTimeslotCount());
        assertEquals(List.of(360, 378), site.getChannels());
        assertEquals(List.of(2, 1), site.getChannelIndexes());
        assertEquals("32.7799, -96.8023", site.getLocation());
        assertEquals("SITE 2010 BOA8 SPNI 214 CHANNELS [360 (857.2375 MHz), 378 (857.6875 MHz)] LOCATION 32.7799, " +
            "-96.8023 POWER PRODUCT -92 MAX TRANSMIT 43 dBm", site.toString());
        //The same site without the flag for the first channel, and then for the second channel
        assertTrue(broadcast(SiteBroadcast.class, "2A1EDA07424F41380477000500A93AF1FFA42B0802024268010000" +
            "01D60001427A01000003D600").toString().endsWith("NO DATA LINK"));
        assertTrue(broadcast(SiteBroadcast.class, "2A1EDA07424F41380477000500A93AF1FFA42B0802024268010000" +
            "03D60001427A01000001D600").hasDataLink());
        NeighborBroadcast neighbor = broadcast(NeighborBroadcast.class,
            "2A1F621B3730312C04D7090500005AF1FFA42B040101428801000000D600");
        assertEquals("33.0199, -96.0000", neighbor.getLocation());
        assertEquals(List.of(392), neighbor.getChannels());
        assertEquals(0, neighbor.getChannelRecords().getFirst().flags());
        assertFalse(neighbor.toString().contains("DATA LINK"));
    }

    @Test
    void compactChannels()
    {
        String header = "2A1EDA07424F41380477000500A93AF1FFA42B0802";
        String records = "0139010003D600027A01003412001100";
        SiteBroadcast site = broadcast(SiteBroadcast.class, header + records);
        assertEquals(4, site.getSiteProtocol());

        assertEquals(List.of(new SiteInformation.ChannelRecord(1, 0x39, 1, -1, 3, 214),
            new SiteInformation.ChannelRecord(2, 0x7A, 1, 0x1234, 0, 17)), site.getChannelRecords());
        assertEquals(List.of("1 (935.0125 MHz)", "1 (769.00625 MHz)"), site.getFormattedChannels());
        for(int n = 0; n < records.length(); n += 2)
        {
            broadcast(UnknownLinkMessage.class, header + records.substring(0, n));
        }
        broadcast(UnknownLinkMessage.class, header + records + "00");
        String prefix = "2A216C0505004D3FF1FF";
        CallsignBroadcast call = broadcast(CallsignBroadcast.class, prefix + "3901000441424300");
        assertEquals("ABC", call.getCallsign());
        assertEquals(7, call.getBand());
        assertEquals(-1, call.getSecondChannel());
        assertEquals(0x1234, broadcast(CallsignBroadcast.class, prefix + "42010034120441424300").getSecondChannel());
        broadcast(UnknownLinkMessage.class, prefix + "39010004414243");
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
        assertEquals(List.of(new NeighborListBroadcast.Neighbor(2010, 0),
            new NeighborListBroadcast.Neighbor(1010, 0)), list.getNeighborRecords());
        var synthetic = broadcast(NeighborListBroadcast.class, "2A204A1F02DA0780F203FF");
        assertEquals(List.of(new NeighborListBroadcast.Neighbor(2010, -128),
            new NeighborListBroadcast.Neighbor(1010, -1)), synthetic.getNeighborRecords());
        assertEquals("SITE 8010 NEIGHBORS [2010, 1010]", list.toString());
        assertEquals("SITE 8010 NEIGHBORS [2010 BIAS:-128, 1010 BIAS:-1]", synthetic.toString());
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
        assertEquals(30, set.getSequence());
        assertEquals(new TalkgroupSetMessage.Flags(true, false, true), set.getFlags());
        assertEquals("TALKGROUP SET 11094 SEQUENCE:30 TYPE:1 TALKGROUPS [2101, 2113]", set.toString());
        assertEquals(0x80, set.getAttributes());
        assertEquals(0, set.getRawParameter());
        assertEquals(List.of(new TalkgroupSetBroadcast.Member(2, 2101),
            new TalkgroupSetBroadcast.Member(2, 2113)), set.getMembers());
        assertEquals(List.of(2101, 2113), set.getTalkgroups());
        //Centerpoint Energy
        set = broadcast(TalkgroupSetBroadcast.class,
            "2A28A8EE208000000D026004028C0502F00502540602FC03021C0702E20402B80602320A02E407022805028007024808");
        assertEquals(61096, set.getGroup());
        assertEquals(0, set.getSequence());
        assertEquals(new TalkgroupSetMessage.Flags(false, false, true), set.getFlags());
        assertTrue(set.toString().startsWith("TALKGROUP SET 61096 SEQUENCE:0 TYPE:0 TALKGROUPS [1120, "));
        assertEquals(List.of(1120, 1420, 1520, 1620, 1020, 1820, 1250, 1720, 2610, 2020, 1320, 1920, 2120),
            set.getTalkgroups());
    }

    @Test
    void mixedSetMembers()
    {
        String header = "2A28562BBE80000003";
        String body = "0235080100D600C80178024108";
        var set = broadcast(TalkgroupSetBroadcast.class, header + body);
        assertEquals(List.of(2101, 2113), set.getTalkgroups());
        assertEquals(0x00D600C80178L, set.getMembers().get(1).value());
        assertEquals("214-200-0376", set.getRadios().getFirst().toString());
        for(int end = 0; end < body.length(); end += 2)
        {
            broadcast(UnknownLinkMessage.class, header + body.substring(0, end));
        }
        broadcast(UnknownLinkMessage.class, header + "0335080100D600C80178024108");
        broadcast(UnknownLinkMessage.class, header + body + "00");
    }

    @Test
    void candidatePositionRecord()
    {
        String hex = "2A22ABFF000000000000F03F00000000000004C00000000000000840" +
            "010000000200000003000000FFFFFFFF";
        var record = broadcast(PositionRecordBroadcast.class, hex);
        assertEquals(255, record.getPositionRecord().getHeaderOctet(1));
        assertEquals(1.0, record.getPositionRecord().getDouble(0));
        assertEquals(-2.5, record.getPositionRecord().getDouble(1));
        assertEquals(3.0, record.getPositionRecord().getDouble(2));
        assertEquals(1L, record.getPositionRecord().getUnsignedWord(0));
        assertEquals(4294967295L, record.getPositionRecord().getUnsignedWord(3));
        assertTrue(record.toString().contains(hex));
        broadcast(UnknownLinkMessage.class, hex.substring(0, hex.length() - 2));
        broadcast(UnknownLinkMessage.class, hex + "00");
        unit(UnknownLinkMessage.class, hex);
    }

    @Test
    void positionRecordFields()
    {
        // Synthetic little-endian radians and floats for 12:34:56.5 UTC.
        String hex = "2A220001FE1410B2C84EE23F87F333ED4408FBBF0000000000000000" +
            "80F03047000040400000804000000000";
        var record = broadcast(PositionRecordBroadcast.class, hex);
        assertEquals(32.7799, record.getPositionRecord().getLatitudeDegrees(), 1e-6);
        assertEquals(-96.8023, record.getPositionRecord().getLongitudeDegrees(), 1e-6);
        assertEquals(45296.5f, record.getPositionRecord().getUtcSecondsOfDay());
        assertEquals(3.0f, record.getPositionRecord().getEastVelocity());
        assertEquals(4.0f, record.getPositionRecord().getNorthVelocity());
        assertTrue(record.toString().contains("32.779900,-96.802300 UTC SECONDS:45296.5 VELOCITY E:3.0 N:4.0 M/S"));
        String noFix = hex.replace("2A2200", "2A2208");
        assertEquals("POSITION RECORD STATUS:NO_FIX RAW:" + noFix, broadcast(PositionRecordBroadcast.class, noFix).toString());
        assertFalse(broadcast(PositionRecordBroadcast.class, hex.replace("FE1410B2C84EE23F",
            "0000000000000040")).getPositionRecord().hasPlausiblePosition());
        assertFalse(broadcast(PositionRecordBroadcast.class, hex.replace("87F333ED4408FBBF",
            "000000000000F87F")).getPositionRecord().hasPlausiblePosition());
        String invalid = hex.replace("80F0304700004040", "00C0A8470000807F");
        String display = broadcast(PositionRecordBroadcast.class, invalid).toString();
        assertFalse(display.contains("UTC"));
        assertFalse(display.contains("VELOCITY"));
    }

    @Test
    void positionRecordStatus()
    {
        String site = "2A220000FE1410B2C84EE23F87F333ED4408FBBF" + "00".repeat(24);
        var record = broadcast(PositionRecordBroadcast.class, site);
        assertEquals(PositionRecord.PositionStatus.NORMAL, record.getPositionRecord().getPositionStatus());
        assertTrue(record.getPositionRecord().isPossibleSiteFallback());
        assertTrue(record.toString().contains("32.779900,-96.802300 POSSIBLE SITE FALLBACK"));
        assertFalse(record.toString().contains("UTC"));
        assertFalse(record.toString().contains("VELOCITY"));
        var missing = broadcast(PositionRecordBroadcast.class, "2A22FFFF" + "00".repeat(40));
        assertEquals(PositionRecord.PositionStatus.UNAVAILABLE, missing.getPositionRecord().getPositionStatus());
        assertFalse(missing.getPositionRecord().hasPlausiblePosition());
        var other = broadcast(PositionRecordBroadcast.class, "2A22FF00" + site.substring(8));
        assertEquals(PositionRecord.PositionStatus.UNKNOWN, other.getPositionRecord().getPositionStatus());
        assertFalse(other.getPositionRecord().isPossibleSiteFallback());
        var moving = broadcast(PositionRecordBroadcast.class, site.substring(0, 64) + "0000803F" + site.substring(72));
        assertFalse(moving.getPositionRecord().isPossibleSiteFallback());
        assertTrue(moving.toString().contains("UTC SECONDS:0.0 VELOCITY E:1.0"));
    }

    @Test
    void shortTalkgroupSet()
    {
        //Synthetic control values, including an unsigned group and the five-bit sequence boundary.
        var shortForm = broadcast(TalkgroupSetShortBroadcast.class, "2A29A8EE5F");
        assertEquals(61096, shortForm.getGroup());
        assertEquals(31, shortForm.getSequence());
        assertEquals(new TalkgroupSetMessage.Flags(false, true, false), shortForm.getFlags());
        assertEquals("TALKGROUP SET REMOVAL GROUP:61096 SEQUENCE:31 CONTROL:5F", shortForm.toString());
        var full = broadcast(TalkgroupSetBroadcast.class, "2A28A8EE5F81341201026004");
        assertTrue(shortForm.matches(full));
        assertFalse(shortForm.matches(null));
        assertTrue(broadcast(TalkgroupSetShortBroadcast.class, "2A29A8EE1F").matches(full));
        assertFalse(broadcast(TalkgroupSetShortBroadcast.class, "2A29A8EE00").matches(full));
        assertFalse(broadcast(TalkgroupSetShortBroadcast.class, "2A29A9EE5F").matches(full));
        assertEquals(shortForm.getControl(), full.getControl());
        assertEquals(0x81, full.getAttributes());
        assertEquals(0x1234, full.getRawParameter());
        broadcast(UnknownLinkMessage.class, "2A29");
        broadcast(UnknownLinkMessage.class, "2A29A8EE");
        broadcast(UnknownLinkMessage.class, "2A29A8EE5F00");
        broadcast(UnknownLinkMessage.class, "2A22A8EE5F");
        unit(UnknownLinkMessage.class, "2A29A8EE5F");
    }

    /** Sets and their removals, as recorded from Centerpoint Energy site 7 on December 29, 2026 */
    @Test
    void recordedTalkgroupSetRemovals()
    {
        String[][] recorded = {
            {"2A28A8EE208000000D026004028C0502F00502540602FC03021C0702E20402B80602320A02E407022805028007024808",
                "2A29A8EE20", "TALKGROUP SET REMOVAL GROUP:61096 SEQUENCE:0 CONTROL:20"},
            {"2A285AEE218000000C02560402820502E605024A0602120702F20302D80402AE06021E0502DA07027607023E08",
                "2A295AEE21", "TALKGROUP SET REMOVAL GROUP:61018 SEQUENCE:1 CONTROL:21"},
            {"2A2861EE228000000D026004028C0502540602F005021C0702FC0302320A02B80602E20402280502E407024808028007",
                "2A2961EE22", "TALKGROUP SET REMOVAL GROUP:61025 SEQUENCE:2 CONTROL:22"},
            {"2A2882EE2C8000000302E60502820502D804",
                "2A2982EE2C", "TALKGROUP SET REMOVAL GROUP:61058 SEQUENCE:12 CONTROL:2C"}};

        for(String[] removed : recorded)
        {
            var removal = broadcast(TalkgroupSetShortBroadcast.class, removed[1]);
            assertEquals(removed[2], removal.toString());

            for(String[] other : recorded)
            {
                assertEquals(removed == other, removal.matches(broadcast(TalkgroupSetBroadcast.class, other[0])));
            }
        }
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
        var parameters = new TeiAssignment.LinkParameters(50, 3, 0, 5, 15);
        assertEquals(parameters, assignment.getLinkParameters().orElseThrow());
        assertEquals("A4011A000166", assignment.getEquipmentId());
        assertEquals("040F0F0032030000050F00000000", assignment.getParameters());
        assignment = broadcast(TeiAssignment.class, "0F02A4011E0242036843040F0F0032030000050F00000000");
        assertEquals(3361, assignment.getTei());
        assertEquals(parameters, assignment.getLinkParameters().orElseThrow());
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
        assertEquals(-1, registration.getLifetimeMinutes(), "Not in the messages of 2020 and 2024");
        //Has an additional element, and a longer last element
        registration = unit(RegistrationAccept.class, "0003073100000A803A0805020E106B02003C690200006A011464080731" +
            "00000A80000A65022E2067000A0049079600000007FF00");
        assertEquals("10.128.58.8", registration.getAddress().toString());
        assertEquals(3600, registration.getLifetime());
        assertEquals(60, registration.getLifetimeMinutes());
        EmbeddedServiceMessage embedded = registration.getServiceMessage().orElseThrow();
        assertEquals(ServiceType.NETWORK_ACKNOWLEDGE, embedded.getServiceType());
        assertEquals(7, embedded.getVersion());
        assertEquals(0x07FF, embedded.getProfilePositions());
        assertTrue(registration.toString().endsWith(":11808 SERVICE:NETWORK ACKNOWLEDGE POSITIONS:07FF"));
        //Centerpoint Energy
        registration = unit(RegistrationAccept.class,
            "0003073100000A6A5EB3050202586B02000A690200006A01146408073100000A6A000A65022E2067000100");
        assertEquals(600, registration.getLifetime());
        assertEquals(10, registration.getLifetimeMinutes());
        assertTrue(registration.getServiceMessage().isEmpty());
        assertTrue(registration.isAccepted());
        assertTrue(registration.isVoiceAccepted());
        assertEquals(0, registration.getVoiceStatus());
        assertEquals(0, registration.getTransactionStamp());
        assertEquals(20, registration.getMaximumCompressionContexts());
    }

    /** These haven't been observed in recordings */
    @Test
    void registrationRefused()
    {
        RegistrationAccept registration = unit(RegistrationAccept.class, "0003073100000A6A5EB3040102");
        assertFalse(registration.isAccepted());
        assertFalse(registration.isVoiceAccepted());
        assertEquals(2, registration.getResult());
        assertEquals(-1, registration.getVoiceStatus());
        assertEquals(-1, registration.getTransactionStamp());
        assertEquals(-1, registration.getMaximumCompressionContexts());
        assertEquals("REGISTRATION REFUSED IP:10.106.94.179 REASON:2", registration.toString());
        //Accepted, but not for voice
        registration = unit(RegistrationAccept.class, "0003073100000A6A5EB30502025867000102");
        assertTrue(registration.isAccepted());
        assertFalse(registration.isVoiceAccepted());
        assertEquals("REGISTRATION ACCEPT IP:10.106.94.179 VOICE REFUSED STATUS:2 LIFETIME:600",
            registration.toString());
        assertTrue(unit(RegistrationAccept.class, "0003073100000A6A5EB367000101").isVoiceAccepted());
        //Element with a two-octet length
        registration = unit(RegistrationAccept.class, "0003073100000A6A5EB3660002ABCD05020258");
        assertEquals(600, registration.getLifetime());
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
        assertEquals(List.of(new ServiceMessage.TalkgroupSet(61096, 0, 0x80, 0x1AAA),
            new ServiceMessage.TalkgroupSet(61018, 1, 0x80, 0x555)),
            service.getTalkgroupSets());
        assertEquals("SERVICE MESSAGE TYPE:96 NETWORK ACKNOWLEDGE TALKGROUP SETS [61096 SEQUENCE:0, 61018 SEQUENCE:1]", service.toString());
        assertEquals(8, service.getVersion());
        ServiceMessage later = unit(ServiceMessage.class,
            "000B6800204909965F00007FFF000000028E0AEEA8008000001AAA8E0AEE5A018000000555");
        assertEquals(service.getTalkgroupSets(), later.getTalkgroupSets(), "Versions after 8 have the same fields");
        //The same set's broadcast has the same sequence number and attributes
        TalkgroupSetBroadcast set = broadcast(TalkgroupSetBroadcast.class, "2A28A8EE2080000001026004");
        assertEquals(service.getTalkgroupSets().getFirst().group(), set.getGroup());
        assertEquals(service.getTalkgroupSets().getFirst().sequence(), set.getSequence());
        assertEquals(service.getTalkgroupSets().getFirst().attributes(), set.getAttributes());
    }

    /** Recorded acknowledgement with the inhibit octet set, and forms of the message that don't inhibit the radio */
    @Test
    void radioInhibited()
    {
        ServiceMessage inhibited = unit(ServiceMessage.class, "000B6800094907960400007FFF01");
        assertTrue(inhibited.isRadioInhibited());
        assertEquals("SERVICE MESSAGE TYPE:96 NETWORK ACKNOWLEDGE RADIO INHIBITED", inhibited.toString());
        ServiceMessage normal = unit(ServiceMessage.class, "000B6800094907960400007FFF00");
        assertFalse(normal.isRadioInhibited());
        assertFalse(normal.toString().contains("INHIBITED"));
        assertFalse(unit(ServiceMessage.class, "000B6800094907960400007FFF02").isRadioInhibited());
        assertFalse(unit(ServiceMessage.class, "000B6800094906960400007FFF01").isRadioInhibited());
        assertFalse(unit(ServiceMessage.class, "000B68000849079A0A00007FFF").isRadioInhibited());
    }

    /** Consecutive messages to a unit of Centerpoint Energy, and other forms of the message */
    @Test
    void serviceSequenceAndProfile()
    {
        String sets = "00007FFF000000028E0AEEA8008000001AAA8E0AEE5A018000000555";
        ServiceMessage first = unit(ServiceMessage.class, "000B680020490896CD" + sets);
        ServiceMessage second = unit(ServiceMessage.class, "000B680020490896CE" + sets);
        assertEquals(0xCD, first.getSequence());
        assertEquals(0xCE, second.getSequence());
        assertEquals(0x7FFF, second.getProfilePositions());
        assertEquals(0, second.getSecondaryProfilePositions());

        for(ServiceMessage.TalkgroupSet set: second.getTalkgroupSets())
        {
            assertEquals(0, set.members() & ~second.getProfilePositions(), "Members are positions in the profile");
        }

        ServiceMessage registered = unit(ServiceMessage.class, "000B68000849079A0A00007FFF");
        assertEquals(10, registered.getSequence());
        assertEquals(0x7FFF, registered.getProfilePositions());
        ServiceMessage signOff = unit(ServiceMessage.class, "000B68000449079C00");
        assertEquals(-1, signOff.getSequence());
        assertEquals(-1, signOff.getProfilePositions());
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
        assertTrue(first.getResult().isEmpty());
        assertTrue(last.getResult().isEmpty());
        assertEquals(-1, last.getResultCode());
        assertEquals("SECURITY LAST SEGMENT NO KEYS", unit(SecurityMessage.class, "4100000000").toString());
    }

    /** Synthetic key exchange confirmations */
    @Test
    void securityResult()
    {
        SecurityMessage failure = unit(SecurityMessage.class, "410408");
        assertEquals(SecurityResult.ALGORITHM_NOT_SUPPORTED, failure.getResult().orElseThrow());
        assertEquals("SECURITY KEY EXCHANGE RESULT:ALGORITHM_NOT_SUPPORTED", failure.toString());
        assertEquals(SecurityResult.AUTHENTIC,
            unit(SecurityMessage.class, "4104007B10" + "5A".repeat(16)).getResult().orElseThrow());
        assertEquals(SecurityResult.MDIS_BUSY, unit(SecurityMessage.class, "41040C").getResult().orElseThrow());
        assertEquals("SECURITY KEY EXCHANGE RESULT:UNKNOWN(13)", unit(SecurityMessage.class, "41040D").toString());

        //Other content that starts with the type of a confirmation
        for(String other : List.of("41040800", "410400", "4104007B10" + "5A".repeat(15), "4104007A10" + "5A".repeat(16),
            "C10408", "410508"))
        {
            assertTrue(unit(SecurityMessage.class, other).getResult().isEmpty(), other);
        }
    }

    @Test
    void onlyUnknownMessagesShowRawContent()
    {
        assertEquals("REGISTRATION ACCEPT IP:10.128.56.215 LIFETIME:1200 GATEWAY:10.128.0.10:11808",
            unit(RegistrationAccept.class,
                "0003073100000A8038D7050204B0690200016A01146408073100000A80000A65022E2067000100").toString());
        assertEquals("SIGN OFF", unit(ServiceMessage.class, "000B68000449079C00").toString());
        assertEquals("SERVICE MESSAGE TYPE:9A PROFILE ACKNOWLEDGE", unit(ServiceMessage.class, "000B68000849079A0000007FFF").toString());
        assertEquals("ASSIGN TEI:8418 EQUIPMENT:A4011A000166", broadcast(TeiAssignment.class,
            "0F02A4011A0001660082C5040F0F0032030000050F00000000").toString());
        assertEquals("TALKGROUP SET 11094 SEQUENCE:30 TYPE:1 TALKGROUPS [2101, 2113]",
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

    @Test
    void opcodes()
    {
        for(Opcode opcode : Opcode.values())
        {
            assertEquals(opcode, Opcode.fromValue(opcode.getValue(), opcode.isBroadcast()));
            assertEquals(Opcode.UNKNOWN, Opcode.fromValue(opcode.getValue(), !opcode.isBroadcast()), "Other kind of frame");
        }

        assertEquals(Opcode.UNKNOWN, Opcode.fromValue(0x2A13, true));
        assertEquals(Opcode.TALKGROUP_SET_REMOVAL, broadcast(TalkgroupSetShortBroadcast.class, "2A29A8EE20").getOpcode());
        //A broadcast's opcode in a frame to one unit
        assertInstanceOf(UnknownLinkMessage.class,
            LinkMessageFactory.create(HexFormat.of().parseHex("2A29A8EE20"), false));
    }

    @Test
    void serviceTypes()
    {
        ServiceMessage other = unit(ServiceMessage.class, "000B6800044A079C00");
        assertFalse(other.isSignOff());
        assertEquals(ServiceType.UNKNOWN, other.getServiceType());
        assertEquals(ServiceType.DEREGISTRATION_ACKNOWLEDGE, unit(ServiceMessage.class, "000B68000449079C00").getServiceType());
        assertEquals(ServiceType.REGISTRATION_REQUEST, unit(ServiceMessage.class, "000B68000449076400").getServiceType());
        assertEquals("SERVICE MESSAGE TYPE:99 PAGE", unit(ServiceMessage.class, "000B68000449079900").toString());
        assertEquals("SERVICE MESSAGE TYPE:FE", unit(ServiceMessage.class, "000B6800044907FE00").toString());
    }

    @Test
    void teiManagementMessages()
    {
        assertEquals("TEI CHECK (0F04) TEI:6837", broadcast(TeiManagement.class, "0F04D46B").toString());
        assertEquals("TEI CHECK RESPONSE (0F05) TEI:6837",
            broadcast(TeiManagement.class, "0F05010203040506D46B").toString());
        assertEquals(Opcode.TEI_REQUEST, broadcast(TeiManagement.class, "0F01010203040506000F0F001E030000050F0000").getOpcode());
        broadcast(UnknownLinkMessage.class, "0F04D4");
        broadcast(UnknownLinkMessage.class, "0F04D46B00");
        broadcast(UnknownLinkMessage.class, "0F05010203040506");
        broadcast(UnknownLinkMessage.class, "0F01010203040506");
        unit(UnknownLinkMessage.class, "0F04D46B");
        String prefix = "0F0201020304050601";
        assertTrue(broadcast(TeiAssignment.class, prefix + "0000000123804567FF").getLinkParameters().isEmpty());
        assertEquals(new TeiAssignment.LinkParameters(291, 128, 17767, 255, 254),
            broadcast(TeiAssignment.class, prefix + "0000000123804567FFFE").getLinkParameters().orElseThrow());
    }

    @Test
    void callServiceEnvelope()
    {
        String hex = "000B68001B4907B680" + "00".repeat(12) + "0001012C138812345678FF";
        var message = unit(ServiceMessage.class, hex);
        assertEquals(ServiceType.CALL_REJECT, message.getServiceType());
        assertEquals(128, message.getSequence());
        assertEquals(255, message.getCallService().orElseThrow().getReason().orElseThrow());
        assertTrue(message.toString().contains("RADIO:001-300-5000 REF:305419896 REASON:255"));
        assertEquals(ServiceType.UNKNOWN, unit(ServiceMessage.class, "000B6800044907B601").getServiceType());
        assertTrue(unit(ServiceMessage.class, hex.replace("4907", "4A07")).getCallService().isEmpty());
    }

    @Test
    void connectPartyRoles()
    {
        String caller = "0141" + "00".repeat(19) + "0158" + "00".repeat(8) + "000100020003";
        String called = "0142" + "00".repeat(19) + "0159" + "00".repeat(8) + "000400050006";
        String hex = "000B6800554907C101" + caller + called + "1234FEDCBA9801";
        var call = unit(ServiceMessage.class, hex).getCallService().orElseThrow();
        assertEquals(new CallService.Party("A", "X", new TalkgroupSetBroadcast.Radio(1, 2, 3)),
            call.getCallingParty().orElseThrow());
        assertEquals(new CallService.Party("B", "Y", new TalkgroupSetBroadcast.Radio(4, 5, 6)),
            call.getCalledParty().orElseThrow());
        assertEquals(call.getRadio(), call.getCallingParty().orElseThrow().radio());
        assertEquals(call.getSecondParty(), call.getCalledParty());
        assertTrue(call.toString().contains("CALLER RADIO:001-002-0003 NAME:A ALIAS:X"));
        assertTrue(call.toString().contains("CALLED RADIO:004-005-0006 NAME:B ALIAS:Y"));
    }

    @Test
    void callGroups()
    {
        for(String type: List.of("B7", "C1", "C2"))
        {
            String prefix = "4907" + type + "01" + "00".repeat(type.equals("C1") ? 74 : 18);
            for(int group: new int[]{0, 1, 32769, 65535})
            {
                String payload = prefix + "%04X".formatted(group) + "FEDCBA9801";
                var call = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
                    .getCallService().orElseThrow();
                assertEquals(0xFEDCBA98L, call.getReference().orElseThrow());
                assertEquals(group, call.getRawCallGroup().orElseThrow());
                assertEquals(group == 0 ? -1 : group, call.getCallGroup().orElse(-1));
                assertEquals(group != 0, call.toString().contains("CALL GROUP:" + group));
            }
        }
    }

    @Test
    void callCountdowns()
    {
        for(int value: new int[]{0, 1, 255})
        {
            String timer = "%02X".formatted(value);
            String setup = "000B68001B4907BE01" + "00".repeat(22) + timer;
            String connect = "000B6800554907C101" + "00".repeat(80) + timer;
            var response = unit(ServiceMessage.class, setup).getCallService().orElseThrow();
            var connected = unit(ServiceMessage.class, connect).getCallService().orElseThrow();
            assertEquals(value, response.getCountdownSeconds().orElseThrow());
            assertEquals(value, connected.getTimer().orElseThrow());
            assertEquals(60 * value + 1, connected.getCountdownSeconds().orElseThrow());
            if(value == 0)
            {
                assertTrue(response.toString().contains("TIMER:0 (idle)"));
                assertTrue(connected.toString().contains("TIMER:0 (~1s)"));
            }
        }
    }

    /** The same code has a different meaning in a reject and a release */
    @Test
    void radioCallReasons()
    {
        assertEquals(RadioCallReason.ACCEPT_RETRY_LIMIT, RadioCallReason.fromValue(ServiceType.CALL_REJECT, 0x12));
        assertEquals(RadioCallReason.CALL_SETUP_TIMEOUT, RadioCallReason.fromValue(ServiceType.CALL_RELEASE, 0x12));
        assertEquals(RadioCallReason.UNKNOWN, RadioCallReason.fromValue(ServiceType.CALL_RELEASE, 0x01));
        assertEquals(RadioCallReason.UNKNOWN, RadioCallReason.fromValue(ServiceType.CALL_REJECT, 0xFF));
        var call = unit(ServiceMessage.class, "000B68001B4907B67F" + "00".repeat(22) + "05")
            .getCallService().orElseThrow();
        assertEquals(RadioCallReason.OUTGOING_SETUP_IN_PROGRESS, call.getRadioReason().orElseThrow());
        assertTrue(call.toString().endsWith("REASON:5 OUTGOING_SETUP_IN_PROGRESS"));
    }

    @Test
    void networkCallReasons()
    {
        String hex = "000B6800174907BF7F" + "00".repeat(18);
        String[] labels = {"UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE", "NETWORK_ERROR", "NETWORK_ERROR",
            "BUSY", "UNAVAILABLE", "UNAVAILABLE", "NETWORK_ERROR", "NETWORK_ERROR", "UNAVAILABLE_OR_TIMED_OUT",
            "BUSY", "UNKNOWN", "HANGUP_OR_REJECT", "UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE", "UNAVAILABLE",
            "TIMED_OUT_OR_UNAVAILABLE_OR_REJECT", "NETWORK_ERROR", "UNAVAILABLE", "UNAVAILABLE", "NETWORK_ERROR"};
        for(int code = 0; code <= labels.length; code++)
        {
            var message = unit(ServiceMessage.class, hex + "%02X".formatted(code));
            assertEquals(ServiceType.CALL_SETUP_FAILURE, message.getServiceType());
            var call = message.getCallService().orElseThrow();
            assertEquals(code, call.getReason().orElseThrow());
            assertEquals(code == labels.length ? "UNKNOWN" : labels[code], call.getNetworkReason().orElseThrow().name());
        }
        assertEquals(NetworkCallReason.UNKNOWN, NetworkCallReason.fromValue(255));
        assertTrue(unit(ServiceMessage.class, hex + "01").getCallService().orElseThrow().getRadioReason().isEmpty());
        assertTrue(unit(ServiceMessage.class, hex.replace("BF", "B6").replace("0017", "001B") +
            "0000000005").getCallService().orElseThrow().getNetworkReason().isEmpty());
    }

    @Test
    void receivedAlertSubtypes()
    {
        for(int version: new int[]{6, 7})
        {
            String prefix = "490" + version + "7D" + "00".repeat(version == 6 ? 48 : 50);
            for(int code: new int[]{1, 6, 7, 8, 14, 17, 255})
            {
                String body = prefix + "03%02X4142".formatted(code);
                var alert = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body))
                    .getAlertService().orElseThrow();
                assertEquals(code, alert.getSubtypeCode().orElseThrow());
                var expected = switch(code)
                {
                    case 1 -> AlertSubtype.TEXT;
                    case 6 -> AlertSubtype.RADIO_INHIBIT;
                    case 7 -> AlertSubtype.RADIO_UNINHIBIT;
                    case 8 -> AlertSubtype.REMOTE_UNIT_MONITOR;
                    case 14 -> AlertSubtype.POSSIBLE_CALL_ALIAS;
                    default -> AlertSubtype.UNKNOWN;
                };
                assertEquals(expected, alert.getSubtype().orElseThrow());
                assertTrue(alert.toString().contains("SUBTYPE:" + expected + " (" + code + ")"));
                assertEquals(code == 1 ? "AB" : "", alert.getText());
            }
        }
    }

    @Test
    void alertAcknowledgementParties()
    {
        String original = "414243" + "00".repeat(8) + "000100020003";
        String responder = "58595A" + "00".repeat(8) + "000400050006";
        for(String header: List.of("49067AFF", "49077AFF"))
        {
            String body = header + original + responder + (header.startsWith("4907") ? "0101" : "");
            var alert = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body))
                .getAlertService().orElseThrow();
            assertEquals("ABC", alert.getOriginalSenderName());
            assertEquals("001-002-0003", alert.getOriginalSenderRadio().orElseThrow().toString());
            assertEquals("XYZ", alert.getName());
            assertEquals("004-005-0006", alert.getRadio().orElseThrow().toString());
            assertTrue(alert.getAlias().isEmpty());
            assertTrue(alert.getDisplayTime().isEmpty());
        }
    }

    @Test
    void alertStatus()
    {
        String[] progress = {"DELIVERING", "BUSY", "DESTINATION_DOWN", "NOT_REGISTERED", "UNKNOWN_MESSAGE"};
        String[] result = {"DELIVERED", "BUSY", "UNKNOWN_MESSAGE", "NOT_REGISTERED", "UNREACHABLE", "PARTIAL", "IGNORED"};
        for(String type: List.of("7B", "7C"))
        {
            String[] names = type.equals("7B") ? progress : result;
            String prefix = "000B6800214907" + type + "FA" + "00".repeat(28);
            for(int i = 0; i <= names.length; i++)
            {
                int code = i == names.length ? 255 : i;
                var message = unit(ServiceMessage.class, prefix + "%02X".formatted(code));
                var alert = message.getAlertService().orElseThrow();
                assertEquals(250, message.getSequence());
                assertEquals(code, alert.getStatusCode().orElseThrow());
                assertEquals(i == names.length ? "UNKNOWN" : names[i], alert.getStatus().orElseThrow().name());
                assertTrue(message.getCallService().isEmpty());
            }
            assertEquals(ServiceType.UNKNOWN, unit(ServiceMessage.class, prefix.replace("0021", "0020")).getServiceType());
        }
    }

    @Test
    void emergencyClear()
    {
        String body = "4904837F" + "00".repeat(11) + "0001012C1388ABCD";
        var clear = unit(ServiceMessage.class, "000B680017" + body);
        assertEquals(127, clear.getSequence());
        var fields = clear.getEmergencyService().orElseThrow();
        assertEquals("001-300-5000", fields.getRadio().toString());
        assertEquals(0xABCD, fields.getCounter());
        assertTrue(fields.getPosition().isEmpty());
        assertTrue(clear.toString().contains("COUNTER:43981"));
        var ack = unit(ServiceMessage.class, "000B6800044904857F");
        assertEquals(127, ack.getSequence());
        assertTrue(ack.getEmergencyService().isEmpty());
        assertTrue(ack.getServiceType().matchesRequest(clear.getServiceType(), clear.getSequence(), ack.getSequence()));
    }

    @Test
    void serviceResponses()
    {
        int[][] pairs = {{0x82, 0x84}, {0x83, 0x85}, {0xB4, 0xBE}, {0xB4, 0xBF},
            {0xB5, 0xC1}, {0xB5, 0xC2}, {0xB7, 0xC3}, {0x78, 0x7B}, {0x7C, 0x79}, {0x7D, 0x7A}};
        for(int[] pair: pairs)
        {
            ServiceType request = ServiceType.fromValue(pair[0]);
            ServiceType response = ServiceType.fromValue(pair[1]);
            assertTrue(response.matchesRequest(request, 255, 255));
            assertEquals(pair[0] == 0xB5, response.matchesRequest(request, 0, 1));
            assertFalse(response.matchesRequest(request, -1, -1));
            assertFalse(response.matchesRequest(request, 256, 256));
            assertFalse(response.matchesRequest(ServiceType.UNKNOWN, 1, 1));
            assertFalse(request.matchesRequest(response, 1, 1));
        }
        assertFalse(ServiceType.ALERT_RESULT.matchesRequest(ServiceType.ALERT_REQUEST, 1, 1));
    }

    @Test
    void registrationFields()
    {
        var ack = unit(ServiceMessage.class, "000B68000849079A0A80010002");
        assertEquals(0x8001, ack.getSecondaryProfilePositions());
        assertEquals(2, ack.getProfilePositions());
        assertEquals(-1, unit(ServiceMessage.class, "000B68000749079A0A800100").getSecondaryProfilePositions());

        var nak = unit(ServiceMessage.class, "000B680005490797FE09");
        assertEquals(254, nak.getSequence());
        assertEquals(9, nak.getRegistrationReasonCode());
        assertEquals(RegistrationReason.SERVER_BUSY, nak.getRegistrationReason());
        assertEquals(RegistrationReason.BAD_PASSWORD, RegistrationReason.fromValue(6));
        assertEquals(RegistrationReason.BAD_PASSWORD, RegistrationReason.fromValue(13));
        var unknown = unit(ServiceMessage.class, "000B680005490797FEFF");
        assertEquals(255, unknown.getRegistrationReasonCode());
        assertEquals(RegistrationReason.UNKNOWN, unknown.getRegistrationReason());
        assertEquals(-1, unit(ServiceMessage.class, "000B68000549079BFE09").getRegistrationReasonCode());
        assertEquals(-1, unit(ServiceMessage.class, "000B680004490797FE").getRegistrationReasonCode());
        assertEquals(-1, unit(ServiceMessage.class, "000B680003490797").getSequence());
    }

    @Test
    void presenceFragments()
    {
        String body = "490798FE80" + "0801230000020605" + "0E8001FFFFFE00010E" + "06000100028000";
        var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
        var segment = message.getPresenceService().orElseThrow();
        assertEquals(2, segment.getEntries().size());
        var first = assertInstanceOf(PresenceFragment.class, segment.getEntries().getFirst());
        assertEquals(-1, first.getPrefix());
        assertEquals(0x123, first.getTotalLength());
        assertEquals(6, first.getItemCount().orElseThrow());
        assertEquals(133, first.getMinimumTotalLength().orElseThrow());
        assertFalse(first.hasItemCountMismatch());
        assertEquals(0, first.getFragmentNumber());
        assertEquals(2, first.getPayloadLength());
        var second = assertInstanceOf(PresenceFragment.class, segment.getEntries().getLast());
        assertEquals(0x8001, second.getPrefix());
        assertEquals(65535, second.getTotalLength());
        assertEquals(254, second.getFragmentNumber());
        assertTrue(second.getItemCount().isEmpty());
        assertEquals(1, second.getPayloadLength());
        assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
        assertTrue(message.toString().contains("NUMBER:254 OCTETS:1 TOTAL:65535"));
    }

    @Test
    void presenceFragmentItems()
    {
        String payload = "03" + "FF0200" + "0605" + "010000" + "000201" + "AB";
        for(int total: new int[]{269, 270})
        {
            String body = "490798FE800E0001%04X00000D".formatted(total) + payload + "06000100028000";
            var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
            var segment = message.getPresenceService().orElseThrow();
            var fragment = assertInstanceOf(PresenceFragment.class, segment.getEntries().getFirst());
            var items = fragment.getItems();
            assertEquals(List.of(255, 1, 0), items.stream().map(PresenceFragmentItem::getType).toList());
            assertEquals(List.of(2, 0, 258), items.stream().map(PresenceFragmentItem::getLength).toList());
            assertEquals(List.of(true, true, false), items.stream().map(PresenceFragmentItem::isComplete).toList());
            assertEquals(270, fragment.getMinimumTotalLength().orElseThrow());
            assertEquals(total < 270, fragment.hasItemCountMismatch());
            assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
        }
    }

    @Test
    void presenceFragmentCounts()
    {
        //The fragment only has the item count, so this checks the total length and not the length of the fragment
        for(int count: new int[]{0, 1, 64, 65})
        {
            int minimum = 37 + 16 * count;
            for(int total: new int[]{minimum - 1, minimum, minimum + 1})
            {
                String body = "490798010008%04X000001%02X06000100028000".formatted(total, count);
                var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
                var segment = message.getPresenceService().orElseThrow();
                var fragment = assertInstanceOf(PresenceFragment.class, segment.getEntries().getFirst());
                assertEquals(count, fragment.getItemCount().orElseThrow());
                assertEquals(minimum, fragment.getMinimumTotalLength().orElseThrow());
                assertEquals(count > 64 || total < minimum, fragment.hasItemCountMismatch());
                assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
            }
        }
    }

    @Test
    void presenceSegment()
    {
        var message = unit(ServiceMessage.class, "000B68000F490798FE800512340680010002ABCD");
        assertEquals(254, message.getSequence());
        var segment = message.getPresenceService().orElseThrow();
        assertEquals(128, segment.getSegment());
        assertEquals(5, segment.getFirstTag());
        var removal = assertInstanceOf(GroupRemoval.class, segment.getEntries().getFirst());
        assertEquals(0x1234, removal.getId());
        assertTrue(message.toString().contains("GROUP REMOVAL:4660"));
        var positions = segment.getPositions().orElseThrow();
        assertEquals(0x8001, positions.getSecondaryPositions());
        assertEquals(2, positions.getSelectedPositions());
        assertEquals(0xABCD, positions.getRawValue());
        assertTrue(message.toString().contains("SELECTED POSITIONS:0002"));
        assertTrue(unit(ServiceMessage.class, "000B680004490798FE").getPresenceService().isEmpty());
        assertTrue(unit(ServiceMessage.class, "000B680005490799FE00").getPresenceService().isEmpty());
    }

    @Test
    void presencePlainDestinationChecks()
    {
        int[] codes = {0, 1, 2, 3, 4, 5, 6, 255};
        for(int code: codes)
        {
            String payload = "490798FE000A04%02X".formatted(code) + "00".repeat(24);
            var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
                .getPresenceService().orElseThrow();
            var parameters = assertInstanceOf(PresenceParameters.class, segment.getEntries().getFirst());
            assertEquals(code, parameters.getDestinationCode(PresenceDestinationFormat.PLAIN));
            assertEquals(code != 0, parameters.isIncomingCallEnabled());
            assertEquals(switch(code)
            {
                case 0, 1 -> PlainDestinationCheck.REJECT;
                case 2, 3 -> PlainDestinationCheck.NO_PREFIX_CHECK;
                case 4 -> PlainDestinationCheck.SAME_AGENCY;
                case 5 -> PlainDestinationCheck.SAME_REGION_AND_AGENCY;
                default -> PlainDestinationCheck.UNKNOWN;
            }, parameters.getPlainDestinationCheck());
        }
    }

    @Test
    void presenceDestinations()
    {
        String payload = "490798FE000AFE05" + "00".repeat(24) + "0B084031320030303700";
        var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
            .getPresenceService().orElseThrow();
        var parameters = assertInstanceOf(PresenceParameters.class, segment.getEntries().get(0));
        var list = assertInstanceOf(PresenceTextList.class, segment.getEntries().get(1));
        var destinations = list.getDestinations();
        assertEquals("FE050000000000", parameters.getPrefix());
        assertEquals(List.of(new PresenceTextList.Destination(0, "@12"),
            new PresenceTextList.Destination(1, "007")), destinations);
        assertEquals(254, parameters.getDestinationCode(destinations.getFirst().getFormat()));
        assertEquals(5, parameters.getDestinationCode(destinations.getLast().getFormat()));
    }

    @Test
    void presenceAlias()
    {
        for(String raw: List.of("414243444546474849", "414200FFFFFFFFFFFF", "410142434445464748"))
        {
            String payload = "49079801000A" + "00".repeat(13) + raw + "80000100";
            var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
                .getPresenceService().orElseThrow();
            var parameters = assertInstanceOf(PresenceParameters.class, segment.getEntries().getFirst());
            assertEquals(raw, parameters.getBlock());
            assertEquals(128, parameters.getFlag());
            assertEquals(raw.startsWith("4101") ? "" : raw.contains("00") ? "AB" : "ABCDEFGHI",
                parameters.getAlias());
        }
    }

    @Test
    void presenceEntries()
    {
        String payload = "490798FE00" + "09010280011002" + "000102030405060708090A0B0C0D0EFF" +
            "0A01020304050607FEDCBA988000112233445566778899FAABCD020001FFFF" +
            "0B06414200434400" + "0600020003ABCD";
        var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
            .getPresenceService().orElseThrow();
        assertEquals(3, segment.getEntries().size());
        var table = assertInstanceOf(ProfileTable.class, segment.getEntries().get(0));
        assertEquals(0x8001, table.getProfileMask());
        assertEquals(16, table.getValues().size());
        assertEquals(255, table.getValues().getLast());
        var fields = assertInstanceOf(PresenceParameters.class, segment.getEntries().get(1));
        assertEquals(0xFEDCBA98L, fields.getValue());
        assertEquals(0xABCD, fields.getReference());
        assertEquals(List.of(1, 65535), fields.getValues());
        var text = assertInstanceOf(PresenceTextList.class, segment.getEntries().get(2));
        assertEquals(List.of("AB", "CD"), text.getStrings());
        assertEquals(3, segment.getPositions().orElseThrow().getSelectedPositions());
    }

    @Test
    void presenceProfileZeroFallback()
    {
        String profile = "02004449535041544348444953501234FE00010002040000FFFF0001FFFF";
        for(int flag: new int[]{0, 1, 128, 255})
        {
            String payload = "49059801000AFF04%02X".formatted(flag) + "FF" + "00".repeat(22) + profile;
            var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(payload.length() / 2, payload))
                .getPresenceService().orElseThrow();
            var parameters = assertInstanceOf(PresenceParameters.class, segment.getEntries().getFirst());
            assertEquals(flag != 0, parameters.isProfileZeroFallbackEnabled());
            var definition = assertInstanceOf(ProfileDefinition.class, segment.getEntries().get(1));
            assertEquals(0, definition.getIndex());
            assertTrue(definition.getGroupPosition(0).isEmpty());
            assertTrue(definition.getGroupPosition(2).isEmpty());
            assertEquals(1, definition.getGroupPosition(65535).orElseThrow());
            assertEquals(2, definition.getGroupPosition(1).orElseThrow());
        }
    }

    @Test
    void presenceDefinitions()
    {
        String common = "020F4449535041544348444953501234FE00010002";
        String tail = "0300010000FFFF06000100028000";
        for(int version: new int[]{5, 6, 7, 8, 9})
        {
            String body = "490" + version + "980100" + common + (version == 5 ? "" : "123456789ABC") + tail;
            var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body))
                .getPresenceService().orElseThrow();
            var profile = assertInstanceOf(ProfileDefinition.class, segment.getEntries().getFirst());
            assertEquals(15, profile.getIndex());
            assertEquals("DISPATCH", profile.getName());
            assertEquals("DISP", profile.getShortName());
            assertEquals(EmergencyMode.UNKNOWN, profile.getEmergencyMode());
            assertEquals(0xFE, profile.getAttribute());
            assertEquals(1, profile.getEmergencyClearMask());
            assertEquals(List.of(1), profile.getEmergencyClearGroups());
            assertEquals(2, profile.getSecond());
            assertEquals(0x1234, profile.getEmergencyGroup().orElseThrow());
            assertTrue(profile.getEmergencyPosition().isEmpty());
            assertEquals(version == 5 ? List.of() : List.of(0x1234, 0x5678, 0x9ABC), profile.getExtension());
            assertEquals(List.of(1, 0, 65535), profile.getPositions());
            assertEquals(version == 5 ? -1 : 0x9ABC, profile.getConfiguredScanMask().orElse(-1));
            assertEquals(version == 5 ? List.of() : List.of(65535), profile.getConfiguredScanGroups());
            assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
        }
    }

    @Test
    void presenceGroups()
    {
        String fields = "FFFF464952450000000000FE000706000100028000";
        String body = "4907980100" + "07" + fields + "0D0000" + "0D000101" + fields +
            "0D12348ABCDEFEDC" + fields + "06000100028000";
        var segment = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body))
            .getPresenceService().orElseThrow();
        assertEquals(4, segment.getEntries().size());
        var group = assertInstanceOf(GroupDefinition.class, segment.getEntries().getFirst());
        assertEquals("FIRE", group.getName());
        assertEquals(65535, group.getId());
        assertEquals(7, group.getBodyLength());
        assertInstanceOf(EmptyReference.class, segment.getEntries().get(1));
        var local = assertInstanceOf(GroupDefinition.class, segment.getEntries().get(2));
        assertEquals(1, local.getAddress().orElseThrow().control());
        var extended = assertInstanceOf(GroupDefinition.class, segment.getEntries().getLast());
        assertEquals(new GroupDefinition.Address(0x8A, 0xABCDE, 0xFEDC), extended.getAddress().orElseThrow());
        assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
    }

    @Test
    void presenceGroupSelection()
    {
        String profile = "02" + "00".repeat(20) + "0006000100040300000045FFFF";
        String group = "070045464952450000000000000000";
        String body = "4907980100" + profile + group;
        var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
        var segment = message.getPresenceService().orElseThrow();
        var definition = assertInstanceOf(ProfileDefinition.class, segment.getEntries().getFirst());
        assertEquals(69, definition.getFirstGroup().orElseThrow());
        assertEquals(69, definition.getPriorityGroup(ScanPriority.PRIORITY_1).orElseThrow());
        assertTrue(definition.getPriorityGroup(ScanPriority.PRIORITY_2).isEmpty());
        assertEquals("FIRE", segment.getGroupName(69).orElseThrow());
        assertEquals("All Call", segment.getGroupName(65535).orElseThrow());
        assertTrue(segment.getGroupName(0).isEmpty());
        assertTrue(message.toString().contains("PRIORITY 1:69 (FIRE)"));

        for(String extra: List.of(group.replace("46495245", "454D5320"), "0D00018000010002" + group.substring(2)))
        {
            String combined = body + extra;
            var conflict = unit(ServiceMessage.class, "000B6800%02X%s".formatted(combined.length() / 2, combined));
            assertTrue(conflict.getPresenceService().orElseThrow().getGroupName(69).isEmpty());
        }
    }

    @Test
    void presenceScanPriorities()
    {
        String positions = "10" + "004500000046" + "0000".repeat(12) + "1234";
        String prefix = "490798010002" + "00".repeat(20) + "80000005";
        for(String mask: List.of("8007", "0000"))
        {
            String body = prefix + mask + positions;
            var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
            var profile = assertInstanceOf(ProfileDefinition.class,
                message.getPresenceService().orElseThrow().getEntries().getFirst());
            assertEquals(0x1234, profile.getPriorityGroup(ScanPriority.PRIORITY_1).orElseThrow());
            assertEquals(69, profile.getPriorityGroup(ScanPriority.PRIORITY_2).orElseThrow());
            assertEquals(mask.equals("0000") ? List.of() : List.of(69, 70, 0x1234), profile.getConfiguredScanGroups());
            assertTrue(message.toString().contains("PRIORITY 2:69"));
            assertTrue(message.toString().contains("CONFIGURED SCAN MASK:" + mask));
        }
    }

    @Test
    void profileEmergencyClearMask()
    {
        String prefix = "490798010002" + "00".repeat(16);
        String slots = "10" + "0045000000460045" + "0000".repeat(11) + "FFFF";
        for(String mask: List.of("800B", "0000"))
        {
            String body = prefix + mask + "0004000000000004" + slots;
            var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
            var profile = assertInstanceOf(ProfileDefinition.class,
                message.getPresenceService().orElseThrow().getEntries().getFirst());
            assertEquals(Integer.parseInt(mask, 16), profile.getEmergencyClearMask());
            assertEquals(mask.equals("0000") ? List.of() : List.of(69, 69, 65535), profile.getEmergencyClearGroups());
            assertEquals(4, profile.getSecond());
            assertEquals(List.of(70), profile.getConfiguredScanGroups());
            assertTrue(message.toString().contains("EMERGENCY CLEAR MASK:" + mask));
        }
    }

    @Test
    void presenceEmergencyGroups()
    {
        String prefix = "490798010002" + "00".repeat(13);
        String tail = "00".repeat(10) + "040000004500460045" + "070045464952450000000000000000";
        var modes = List.of(EmergencyMode.DISABLED, EmergencyMode.ALERT_REQUEST,
            EmergencyMode.PROFILE_GROUP, EmergencyMode.SELECTED_AND_PROFILE_GROUP);
        for(int code = 0; code < modes.size(); code++)
        {
            String body = prefix + (code == 0 ? "0000" : "0045") + "0" + code + tail;
            var message = unit(ServiceMessage.class, "000B6800%02X%s".formatted(body.length() / 2, body));
            var profile = assertInstanceOf(ProfileDefinition.class,
                message.getPresenceService().orElseThrow().getEntries().getFirst());
            assertEquals(modes.get(code), profile.getEmergencyMode());
            assertEquals(code == 0 ? -1 : 1, profile.getEmergencyPosition().orElse(-1));
            assertEquals(code != 0, message.toString().contains("CONFIGURED EMERGENCY GROUP:69 (FIRE)"));
        }
    }

    /** Received from sites 14, 15 and 21 of Centerpoint Energy */
    @Test
    void networkParameters()
    {
        String first = "2A140307020003000946010300646166006401A705050064053C000100640100640103000C1E0004080001020064" +
            "0064686C006401A709090064053C02040064010064";
        NetworkParametersBroadcast parameters = broadcast(NetworkParametersBroadcast.class, first);
        assertEquals(1, parameters.getNumber());
        assertEquals("NETWORK PARAMETERS 1 MSG:" + first, parameters.toString());

        parameters = broadcast(NetworkParametersBroadcast.class, "2A150002000A6E011404");
        assertEquals(2, parameters.getNumber());
        assertEquals("NETWORK PARAMETERS 2 MSG:2A150002000A6E011404", parameters.toString());

        broadcast(UnknownLinkMessage.class, "2A14");
        unit(UnknownLinkMessage.class, "2A150002000A6E011404");
    }

    @Test
    void frameReject()
    {
        //Received from site 21: rejects an RR with NR 3 and the final bit
        LinkMessage message = LinkMessageFactory.createFrameReject(HexFormat.of().parseHex("0107000008"));
        FrameReject reject = assertInstanceOf(FrameReject.class, message);
        assertEquals(0x0107, reject.getRejectedControl());
        assertEquals(0, reject.getSendSequence());
        assertEquals(0, reject.getReceiveSequence());
        assertTrue(reject.isInvalidReceiveSequence());
        assertEquals("FRAME REJECT CONTROL:0107 NEXT NS:0 NEXT NR:0 REASON:INVALID NR", reject.toString());

        message = LinkMessageFactory.createFrameReject(HexFormat.of().parseHex("EF000A0503"));
        assertEquals("FRAME REJECT CONTROL:EF00 NEXT NS:5 NEXT NR:2 REASON:INVALID CONTROL FIELD, INFORMATION NOT PERMITTED",
            message.toString());
        assertInstanceOf(UnknownLinkMessage.class,
            LinkMessageFactory.createFrameReject(HexFormat.of().parseHex("01070000")));
    }
}
