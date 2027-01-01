package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.module.decode.opensky.message.CoverageDatagram;
import io.github.dsheirer.module.decode.opensky.message.GroupRemoval;
import io.github.dsheirer.module.decode.opensky.message.NeighborBroadcast;
import io.github.dsheirer.module.decode.opensky.message.Opcode;
import io.github.dsheirer.module.decode.opensky.message.PositionDatagram;
import io.github.dsheirer.module.decode.opensky.message.PresenceFragment;
import io.github.dsheirer.module.decode.opensky.message.PresenceTextList;
import io.github.dsheirer.module.decode.opensky.message.RadioCallReason;
import io.github.dsheirer.module.decode.opensky.message.ServiceControlDatagram;
import io.github.dsheirer.module.decode.opensky.message.ServiceDatagram;
import io.github.dsheirer.module.decode.opensky.message.UnknownLinkMessage;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ControlFramerTest
{
    // Two successive protected packets from a Dallas neighbor announcement.
    private static final String START = "aca7f0fa033a8de2ab9b82897b68ee249d981f812dc82a49ce1d0aa6a0ee74245b3" +
        "c7e9a67cdcaddf9dc92a78fdaf7";
    private static final String END = "a28c311a7ad2b046add630a995f1ccba3f0beb5021dd91bb2db3a935ae4cd686fb6" +
        "fe59aa677fb947173866b73bfaf";

    private static PacketCode.Result packet(String hex)
    {
        return PacketCode.correct(HexFormat.of().parseHex(hex));
    }

    @Test
    void spansPacketsAndRemovesStuffedBits()
    {
        ControlFramer framer = new ControlFramer();
        assertTrue(framer.receive(packet(START)).isEmpty());
        List<LinkFrame> frames = framer.receive(packet(END));
        assertEquals(1, frames.size());
        NeighborBroadcast frame = assertInstanceOf(NeighborBroadcast.class, frames.get(0).getMessage());
        assertEquals(Opcode.NEIGHBOR_BROADCAST, frame.getOpcode());
        assertEquals(2010, frame.getSite());
        assertEquals("BOA8", frame.getSiteName());
        assertEquals("32.7799, -96.8023", frame.getLocation());
        assertEquals(List.of(378, 360), frame.getChannels());
        assertEquals("2A1FDA07626F61380477000500A93AF1FFA42B080201427A01000000D60002426801000000D600",
            frame.getMessage().toHexString());
    }

    @Test
    void discontinuityDiscardsPartialFrame()
    {
        ControlFramer framer = new ControlFramer();
        framer.receive(packet(START));
        framer.reset();
        assertTrue(framer.receive(packet(END)).isEmpty());
        framer.receive(packet(START));
        framer.receive(new PacketCode.Result(new byte[47], -1));
        assertTrue(framer.receive(packet(END)).isEmpty());
    }

    @Test
    void controlAndProtocol()
    {
        for(int control: new int[]{0xEF, 0xFF})
        {
            LinkFrame frame = LinkFrame.parse(new byte[]{1, (byte)control});
            assertEquals(LinkFrame.Type.TRANSMIT_DISABLE, frame.getType());
            assertEquals(control == 0xFF, frame.isPollFinal());
        }

        assertNull(LinkFrame.parse(new byte[]{1, (byte)0xEF, 0}));
        assertEquals(LinkFrame.Protocol.INTERNET, LinkFrame.parse(new byte[]{1, 0, 0, (byte)0xA3}).getProtocol());
        assertEquals(LinkFrame.Protocol.UNKNOWN, LinkFrame.parse(new byte[]{1, 0, 0}).getProtocol());
        assertEquals(LinkFrame.Protocol.UNKNOWN, LinkFrame.parse(new byte[]{1, 3, 3}).getProtocol());
        assertEquals(LinkFrame.Protocol.UNKNOWN, LinkFrame.parse(new byte[]{1, 0, 0, 5}).getProtocol());
    }

    @Test
    void syntheticUdpService()
    {
        String payload = "03450000200000400040110000C0000201C000020200010002000C000049079905";
        byte[] frame = HexFormat.of().parseHex("010000" + payload);
        var datagram = assertInstanceOf(ServiceDatagram.class, LinkFrame.parse(frame).getMessage());
        assertEquals("UDP SERVICE VERSION:7 PAGE SEQUENCE:5", datagram.toString());
        assertInstanceOf(UnknownLinkMessage.class, LinkFrame.parse(HexFormat.of().parseHex("0103" + payload)).getMessage());

        //Invalid IP version, IHL, total length, fragment, protocol, UDP length, service and type.
        for(int index: new int[]{1, 4, 7, 8, 10, 26, 29, 31})
        {
            byte[] bad = frame.clone();
            bad[3 + index] = (byte)0xFF;
            assertInstanceOf(UnknownLinkMessage.class, LinkFrame.parse(bad).getMessage());
        }
    }

    @Test
    void udpPosition()
    {
        String body = "0000FE1410B2C84EE23F87F333ED4408FBBF" + "00".repeat(24);
        String prefix = "01000003450000";
        String network = "0000400040110000C0000201C00002020001000200";
        String compact = prefix + "4C" + network + "380000000000004141";
        String extended = prefix + "4D" + network + "390000000000004142";
        var shortForm = assertInstanceOf(PositionDatagram.class,
            LinkFrame.parse(HexFormat.of().parseHex(compact + body)).getMessage());
        assertEquals(PositionDatagram.Source.UNSPECIFIED, shortForm.getSource());
        assertEquals(32.7799, shortForm.getPositionRecord().getLatitudeDegrees(), 1e-6);
        assertTrue(shortForm.toString().contains("POSSIBLE SITE FALLBACK"));

        for(String source: List.of("01", "02", "03", "FF"))
        {
            var packet = assertInstanceOf(PositionDatagram.class,
                LinkFrame.parse(HexFormat.of().parseHex(extended + source + body)).getMessage());
            assertEquals(-96.8023, packet.getPositionRecord().getLongitudeDegrees(), 1e-6);
            assertEquals(switch(source)
            {
                case "01" -> PositionDatagram.Source.PRIMARY;
                case "02" -> PositionDatagram.Source.SECONDARY;
                case "03" -> PositionDatagram.Source.SITE;
                default -> PositionDatagram.Source.UNKNOWN;
            }, packet.getSource());
            assertFalse(packet.toString().contains("POSSIBLE SITE FALLBACK"));
            assertEquals(!source.equals("03"), packet.toString().contains("UTC SECONDS"));
        }

        for(String bad: List.of(compact.replace("4141", "4142"), compact.replace("4141", "4143"),
            compact.replace("004141", "014141"), compact.replace("380000", "370000"),
            compact.replace("4C00004000", "4C00002000"), extended.replace("4142", "4141") + "03"))
        {
            assertInstanceOf(UnknownLinkMessage.class, LinkFrame.parse(HexFormat.of().parseHex(bad + body)).getMessage());
        }
    }

    private static Object udpMessage(String payload)
    {
        int udpLength = 8 + payload.length() / 2;
        String frame = "010000034500%04X0000400040110000C0000201C000020200010002%04X0000%s"
            .formatted(20 + udpLength, udpLength, payload);
        return LinkFrame.parse(HexFormat.of().parseHex(frame)).getMessage();
    }

    @Test
    void udpCoverage()
    {
        String body = "000000004700341278563412" + "00000000".repeat(16) + "FFFFFFFF";
        var standard = assertInstanceOf(CoverageDatagram.class, udpMessage(body));
        assertEquals(CoverageDatagram.Format.STANDARD, standard.getFormat());
        assertEquals(0x1234, standard.getHeaderValue());
        assertEquals(18, standard.getWordCount());
        assertEquals(0x12345678L, standard.getUnsignedWord(0));
        assertEquals(0xFFFFFFFFL, standard.getUnsignedWord(17));
        assertThrows(IndexOutOfBoundsException.class, () -> standard.getUnsignedWord(18));
        assertTrue(standard.getTrailer().isEmpty());

        String extra = "000000000000000001000080FE";
        var extended = assertInstanceOf(CoverageDatagram.class, udpMessage(body + extra));
        assertEquals(CoverageDatagram.Format.EXTENDED, extended.getFormat());
        assertEquals(21, extended.getWordCount());
        assertEquals(0x80000001L, extended.getUnsignedWord(20));
        assertEquals(254, extended.getTrailer().orElseThrow());
        assertTrue(extended.toString().contains("UDP COVERAGE EXTENDED"));

        for(String bad: List.of(body.substring(2), body + "00", body + extra.substring(2), body + extra + "00",
            body.replace("4700", "4701"), "01" + body.substring(2), "00000000470001"))
        {
            assertInstanceOf(UnknownLinkMessage.class, udpMessage(bad));
        }
    }

    @Test
    void udpControlRequests()
    {
        for(String record: List.of("0102001234", "020200ABCD", "0302001234", "040900" + "00".repeat(9),
            "041700000001" + "00".repeat(20), "050000", "060000", "070000", "0802001234", "090000"))
        {
            var request = assertInstanceOf(ServiceControlDatagram.class, udpMessage("014C03FE" + record));
            assertEquals(ServiceControlDatagram.Type.REQUEST, request.getType());
            assertEquals(254, request.getReference());
            assertEquals(Integer.parseInt(record.substring(0, 2), 16), request.getRequestCode().orElseThrow());
            assertTrue(request.toString().endsWith("VALUE:" + record.substring(6)));
        }

        for(String record: List.of("", "000000", "0A0000", "0100021234", "01020012", "05000000", "040000",
            "040900000001" + "00".repeat(6), "041700" + "00".repeat(23)))
        {
            assertInstanceOf(UnknownLinkMessage.class, udpMessage("014C0300" + record));
        }
    }

    @Test
    void udpControlReplies()
    {
        var reply = assertInstanceOf(ServiceControlDatagram.class, udpMessage("014C0180"));
        assertEquals(ServiceControlDatagram.Type.REPLY, reply.getType());
        assertTrue(reply.getStatus().isEmpty());
        var status = assertInstanceOf(ServiceControlDatagram.class, udpMessage("014C028002"));
        assertEquals(128, status.getReference());
        assertEquals(2, status.getStatus().orElseThrow());
        var clear = assertInstanceOf(ServiceControlDatagram.class, udpMessage("014D048001014C"));
        assertEquals(ServiceControlDatagram.Type.PEER_CLEARED, clear.getType());
        assertEquals(0x4C, clear.getAffectedService().orElseThrow());
        var replace = assertInstanceOf(ServiceControlDatagram.class, udpMessage("014D04FF030146"));
        assertEquals(ServiceControlDatagram.Type.PEER_REPLACED, replace.getType());
        assertEquals(255, replace.getReference());

        for(String bad: List.of("004C0100", "014C010000", "014C0200", "014C0200FE", "014C0200FF",
            "014D040001024C", "014D0400010147", "014D0400020146", "014D040003014600"))
        {
            assertInstanceOf(UnknownLinkMessage.class, udpMessage(bad));
        }
    }

    private static ServiceControlDatagram controlRequest(String record)
    {
        return assertInstanceOf(ServiceControlDatagram.class, udpMessage("014C0312" + record));
    }

    @Test
    void udpControlDestinations()
    {
        var radio = controlRequest("04090001000001002C018813");
        assertEquals(ServiceControlDatagram.DestinationFormat.RADIO, radio.getDestinationFormat());
        assertEquals("001-300-5000", radio.getDestination().orElseThrow());
        assertTrue(radio.toString().contains("RADIO:001-300-5000"));
        assertTrue(controlRequest("04090001000001002C01FFFF").getDestination().isEmpty());
        assertTrue(controlRequest("04090011000001002C018813").getDestination().isEmpty());

        var indexed = controlRequest("0409000009" + "00".repeat(7));
        assertEquals(ServiceControlDatagram.DestinationFormat.INDEX, indexed.getDestinationFormat());
        assertEquals("9", indexed.getDestination().orElseThrow());
        assertTrue(controlRequest("040900000A" + "00".repeat(7)).getDestination().isEmpty());

        String prefix = "041700010001";
        var text = controlRequest(prefix + "31323300" + "41".repeat(16));
        assertEquals(ServiceControlDatagram.DestinationFormat.TEXT, text.getDestinationFormat());
        assertEquals("123", text.getDestination().orElseThrow());
        assertEquals("A".repeat(20), controlRequest(prefix + "41".repeat(20)).getDestination().orElseThrow());
        assertTrue(controlRequest(prefix + "0A".repeat(20)).getDestination().isEmpty());
    }

    @Test
    void udpControlTimer()
    {
        var start = controlRequest("0802000180");
        assertEquals(32769, start.getTimerDuration().orElseThrow());
        assertTrue(start.toString().contains("TIMER START DURATION:32769"));
        var cancel = controlRequest("090000");
        assertTrue(cancel.toString().contains("TIMER CANCEL"));
        assertTrue(cancel.getTimerDuration().isEmpty());
        assertTrue(cancel.getDestination().isEmpty());
    }

    @Test
    void udpProfileSelectors()
    {
        var direct = controlRequest("010200000F");
        var pair = direct.getProfileSelection().orElseThrow();
        assertEquals(ServiceControlDatagram.Selection.INDEX, pair.profile().selection());
        assertEquals(0, pair.profile().value());
        assertEquals(15, pair.position().value());
        assertTrue(direct.toString().contains("PROFILE:INDEX 0 TG POSITION:INDEX 15 VALUE:000F"));

        var relative = controlRequest("020200FDFE").getProfileSelection().orElseThrow();
        assertEquals(ServiceControlDatagram.Selection.PREVIOUS, relative.profile().selection());
        assertEquals(ServiceControlDatagram.Selection.NEXT, relative.position().selection());
        var mixed = controlRequest("030200FF10");
        assertEquals(ServiceControlDatagram.Selection.CURRENT, mixed.getProfileSelection().orElseThrow().profile().selection());
        assertTrue(mixed.toString().contains("PROFILE:CURRENT TG POSITION:UNKNOWN(10) VALUE:FF10"));
        assertTrue(controlRequest("010200FCFF").toString().contains("PROFILE:UNKNOWN(FC) TG POSITION:CURRENT"));
        assertTrue(controlRequest("080200FDFE").getProfileSelection().isEmpty());
        assertTrue(controlRequest("050000").getProfileSelection().isEmpty());
        assertTrue(assertInstanceOf(ServiceControlDatagram.class, udpMessage("014C0101")).getProfileSelection().isEmpty());
    }

    @Test
    void udpCallServices()
    {
        String name = "FE03414243" + "00".repeat(8);
        String alias = "025859" + "00".repeat(7);
        String radio = "0001012C1388";
        String destination = "03313233" + "00".repeat(17);
        String setup = "4907B4" + name + alias + radio + destination;
        var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(setup));
        var call = packet.getCallService().orElseThrow();
        assertEquals(254, call.getSequence());
        assertEquals("ABC", call.getName());
        assertEquals("XY", call.getAlias());
        assertEquals("001-300-5000", call.getRadio().toString());
        assertEquals("123", call.getDestination());
        assertEquals("XY", call.getCallingParty().orElseThrow().alias());
        assertTrue(call.getCalledParty().isEmpty());
        assertTrue(call.getReference().isEmpty());

        for(String payload: List.of("B5" + name + alias + radio + "FFFFFFFF",
            "B6" + name + radio + "FFFFFFFF01", "B7" + name + radio + "FFEEFFFFFFFF09",
            "B8" + name + radio + "FFFFFFFF", "B9" + name + radio + "FFFFFFFF"))
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4907" + payload));
            var fields = message.getCallService().orElseThrow();
            assertEquals(4294967295L, fields.getReference().orElseThrow());
            assertTrue(fields.getCallingParty().isEmpty());
            assertEquals(payload.startsWith("B5"), fields.getCalledParty().isPresent());
            assertEquals(payload.startsWith("B7") ? 65518 : -1, fields.getRawCallGroup().orElse(-1));
            assertEquals(payload.startsWith("B7") ? 65518 : -1, fields.getCallGroup().orElse(-1));
            assertEquals(payload.startsWith("B7") ? 9 : payload.startsWith("B6") ? 1 : -1, fields.getReason().orElse(-1));
            assertEquals(payload.startsWith("B7") ? RadioCallReason.END_CALL :
                payload.startsWith("B6") ? RadioCallReason.CALL_DECLINED : null, fields.getRadioReason().orElse(null));
            assertInstanceOf(UnknownLinkMessage.class, udpMessage("4907" + payload + "00"));
        }
        assertInstanceOf(UnknownLinkMessage.class, udpMessage("4907B400"));
        assertTrue(assertInstanceOf(ServiceDatagram.class, udpMessage(setup.replace("FE03", "FE0C")))
            .getCallService().isEmpty());
        assertTrue(controlRequest("050000").toString().contains("END CALL"));
        assertTrue(controlRequest("060000").toString().contains("ACCEPT CALL"));
        assertTrue(controlRequest("070000").toString().contains("REJECT CALL"));
    }

    @Test
    void networkCallServices()
    {
        String radio = "0001012C1388";
        String compact = "024142" + "00".repeat(9) + radio;
        String party = "024142" + "00".repeat(18) + "025859" + "00".repeat(7) + radio;
        String reference = "FEDCBA98";
        String second = party.replace("4142", "4344").replace("1388", "1389");
        for(String payload: List.of("BE01" + compact + reference + "80", "BF01" + compact + "05",
            "C001" + party + "FF".repeat(18) + reference + "80",
            "C101" + party + second + "ABCD" + reference + "80",
            "C201" + compact + "ABCD" + reference + "0D", "C301" + compact + reference))
        {
            String hex = "4907" + payload;
            var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(hex));
            var fields = packet.getCallService().orElseThrow();
            assertEquals("AB", fields.getName());
            assertEquals("001-300-5000", fields.getRadio().toString());
            assertEquals(payload.startsWith("BF") ? -1L : 0xFEDCBA98L, fields.getReference().orElse(-1));
            assertEquals(payload.startsWith("C1") || payload.startsWith("C2") ? 0xABCD : -1,
                fields.getRawCallGroup().orElse(-1));
            assertEquals(payload.startsWith("C1") || payload.startsWith("C2") ? 0xABCD : -1,
                fields.getCallGroup().orElse(-1));
            assertEquals(payload.startsWith("BE") || payload.startsWith("C0") || payload.startsWith("C1") ?
                128 : -1, fields.getTimer().orElse(-1));
            assertEquals(payload.startsWith("BE") ? 128 : payload.startsWith("C1") ? 7681 : -1,
                fields.getCountdownSeconds().orElse(-1));
            assertEquals(payload.startsWith("C0") || payload.startsWith("C1"), fields.getCallingParty().isPresent());
            assertEquals(payload.startsWith("C1"), fields.getSecondParty().isPresent());
            assertEquals(fields.getSecondParty(), fields.getCalledParty());
            if(payload.startsWith("C1"))
            {
                var other = fields.getSecondParty().orElseThrow();
                assertEquals("CD", other.name());
                assertEquals("XY", other.alias());
                assertEquals("001-300-5001", other.radio().toString());
            }
            if(payload.startsWith("BF"))
            {
                assertTrue(packet.toString().contains("REASON:5 BUSY"));
            }
            if(payload.startsWith("C2"))
            {
                assertTrue(packet.toString().contains("REASON:13 HANGUP_OR_REJECT"));
            }
            assertInstanceOf(UnknownLinkMessage.class, udpMessage(hex.substring(0, hex.length() - 2)));
            assertInstanceOf(UnknownLinkMessage.class, udpMessage(hex + "00"));
        }
    }

    @Test
    void udpAlertAddresses()
    {
        String party = "FF3030313030323030303300" + "414243444546474849" + "000100020003";
        String destination = "4030303700" + "00".repeat(6);
        String body = "03014F4B";
        var request = assertInstanceOf(ServiceDatagram.class, udpMessage("490778" + party + destination + body))
            .getAlertService().orElseThrow();
        assertEquals("0010020003", request.getName());
        assertEquals("ABCDEFGHI", request.getAlias());
        assertEquals("001-002-0003", request.getRadio().orElseThrow().toString());
        assertEquals("@007", request.getDestination());
        assertEquals("OK", request.getText());
        assertTrue(request.toString().contains("DESTINATION:@007"));

        var received = assertInstanceOf(ServiceDatagram.class,
            udpMessage("49077D" + party + destination + "00".repeat(12) + body)).getAlertService().orElseThrow();
        assertEquals(request.getName(), received.getName());
        assertEquals(request.getAlias(), received.getAlias());
        assertTrue(received.getDestination().isEmpty());
    }

    @Test
    void udpAlertDisplayTime()
    {
        for(int version: new int[]{6, 7, 9})
        {
            String prefix = "490" + version + "7D" + "00".repeat(version < 7 ? 44 : 46);
            var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(prefix + "3233353903014F4B"));
            assertEquals("23:59", packet.getAlertService().orElseThrow().getDisplayTime().orElseThrow().toString());
            assertTrue(packet.toString().contains("DISPLAY TIME:23:59"));
            for(String time: List.of("32343030", "31323630", "30303A30", "00000000"))
            {
                var invalid = assertInstanceOf(ServiceDatagram.class, udpMessage(prefix + time + "03014F4B"));
                var alert = invalid.getAlertService().orElseThrow();
                assertTrue(alert.getDisplayTime().isEmpty());
                assertEquals("OK", alert.getText());
            }
            var other = assertInstanceOf(ServiceDatagram.class, udpMessage(prefix + "30303030010E"));
            assertTrue(other.getAlertService().orElseThrow().getDisplayTime().isEmpty());
        }
    }

    @Test
    void udpAlertResponses()
    {
        String party = "FF3030313030323030303300" + "444953504154434800" + "000100020003";
        String received = "49077D" + party + "00".repeat(23) + "010E";
        String result = "49077CFF" + "00".repeat(29);
        var delivery = assertInstanceOf(ServiceDatagram.class, udpMessage(received));
        var status = assertInstanceOf(ServiceDatagram.class, udpMessage(result));
        var alert = delivery.getAlertService().orElseThrow();
        assertTrue(delivery.toString().contains("POSSIBLE_CALL_ALIAS"));
        assertEquals("DISPATCH", alert.getAlias());
        assertTrue(alert.getText().isEmpty());

        var ack = assertInstanceOf(ServiceDatagram.class, udpMessage("49077AFF" + "00".repeat(34) + "010E"));
        var receipt = assertInstanceOf(ServiceDatagram.class, udpMessage("490779FF" + "00".repeat(28)));
        assertTrue(ack.getServiceType().matchesRequest(delivery.getServiceType(), delivery.getSequence(), ack.getSequence()));
        assertTrue(receipt.getServiceType().matchesRequest(status.getServiceType(), status.getSequence(),
            receipt.getSequence()));
        assertFalse(ack.getServiceType().matchesRequest(status.getServiceType(), status.getSequence(), ack.getSequence()));
        assertFalse(ack.toString().contains("POSSIBLE_CALL_ALIAS"));
    }

    @Test
    void udpAlertSubtypeContext()
    {
        String ack = "49077A" + "00".repeat(35);
        var extended = assertInstanceOf(ServiceDatagram.class, udpMessage(ack + "03110203"));
        assertTrue(extended.toString().contains("EXTENDED_ACKNOWLEDGE"));
        for(String payload: List.of(ack + "0106", ack + "0111", "490778" + "00".repeat(38) + "0106"))
        {
            var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(payload));
            var alert = packet.getAlertService().orElseThrow();
            assertEquals("UNKNOWN", alert.getSubtype().orElseThrow().name());
            assertTrue(alert.getText().isEmpty());
        }
        var legacy = assertInstanceOf(ServiceDatagram.class, udpMessage("49067A" + "00".repeat(35)));
        assertTrue(legacy.getAlertService().orElseThrow().getSubtype().isEmpty());
    }

    @Test
    void udpAlerts()
    {
        String party = "FF" + "00".repeat(11) + "4142" + "00".repeat(7) + "0001012C1388";
        for(String prefix: List.of("490778" + party + "00".repeat(11), "49047D" + party + "00".repeat(21),
            "49077D" + party + "00".repeat(23), "49087D" + party + "00".repeat(23),
            "49097D" + party + "00".repeat(23)))
        {
            var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(prefix + "0401414243"));
            var alert = packet.getAlertService().orElseThrow();
            assertEquals("001-300-5000", alert.getRadio().orElseThrow().toString());
            assertEquals("AB", alert.getAlias());
            assertEquals("ABC", alert.getText());
            assertEquals(1, alert.getSubtypeCode().orElseThrow());
            assertTrue(packet.toString().contains("TEXT:ABC"));
            for(String bad: List.of("", "00", "0001", "04014142", "010141"))
            {
                assertInstanceOf(UnknownLinkMessage.class, udpMessage(prefix + bad));
            }
        }
        String received = "49077D" + party + "00".repeat(23);
        var other = assertInstanceOf(ServiceDatagram.class, udpMessage(received + "020E41"));
        assertEquals(14, other.getAlertService().orElseThrow().getSubtypeCode().orElseThrow());
        assertTrue(other.getAlertService().orElseThrow().getText().isEmpty());
        assertInstanceOf(UnknownLinkMessage.class, udpMessage(received.replace("077D", "07C4") + "010E"));
        String ack = "00".repeat(35);
        for(String payload: List.of("490779" + "00".repeat(29), "49047A" + ack,
            "49077A" + ack + "0101", "49077A" + ack + "03110203"))
        {
            assertTrue(assertInstanceOf(ServiceDatagram.class, udpMessage(payload)).getAlertService().isPresent());
        }
        assertInstanceOf(UnknownLinkMessage.class, udpMessage("49077A" + ack + "03110204"));
    }

    @Test
    void emergencyPositions()
    {
        String fields = "FF414243" + "00".repeat(8) + "5859" + "00".repeat(7) + "0001012C1388FFFE";
        String position = "0000FE1410B2C84EE23F87F333ED4408FBBF" + "00".repeat(24);
        for(String version: List.of("04", "06", "07"))
        {
            boolean extended = !version.equals("04");
            String header = "49" + version + "82" + fields;
            String payload = header + (extended ? "03" : "") + position;
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage(payload));
            var emergency = message.getEmergencyService().orElseThrow();
            assertEquals(255, message.getSequence());
            assertEquals(65534, emergency.getCounter());
            assertEquals("ABC", emergency.getName());
            assertEquals("XY", emergency.getAlias());
            assertEquals("001-300-5000", emergency.getRadio().toString());
            assertEquals(extended ? 3 : -1, emergency.getSourceCode().orElse(-1));
            assertEquals(-96.8023, emergency.getPosition().orElseThrow().getLongitudeDegrees(), 1e-6);
            assertTrue(message.toString().contains(extended ? "SOURCE:SITE" : "POSSIBLE SITE FALLBACK"));
            assertFalse(message.toString().contains("UTC SECONDS"));
            for(String bad: List.of(payload + "00", payload.substring(0, payload.length() - 2)))
            {
                assertTrue(assertInstanceOf(ServiceDatagram.class, udpMessage(bad)).getEmergencyService().isEmpty());
            }
        }
    }

    @Test
    void udpRegistration()
    {
        var ack = assertInstanceOf(ServiceDatagram.class, udpMessage("490796010080FFFF"));
        assertEquals(128, ack.getSecondaryProfilePositions());
        assertEquals(65535, ack.getProfilePositions());
        var nak = assertInstanceOf(ServiceDatagram.class, udpMessage("490797010D"));
        assertEquals(13, nak.getRegistrationReasonCode());
        assertTrue(nak.toString().contains("BAD_PASSWORD"));
    }

    @Test
    void udpGroupRemoval()
    {
        String header = "4907980100";
        String records = "05800607800646495245000000000000000006000100028000";
        var message = assertInstanceOf(ServiceDatagram.class, udpMessage(header + records));
        var segment = message.getPresenceService().orElseThrow();
        assertEquals(2, segment.getEntries().size());
        assertEquals(0x8006, assertInstanceOf(GroupRemoval.class, segment.getEntries().getFirst()).getId());
        assertEquals("FIRE", segment.getGroupName(0x8006).orElseThrow());
        assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());

        for(String partial: List.of("05", "0580"))
        {
            var truncated = assertInstanceOf(ServiceDatagram.class, udpMessage(header + partial));
            assertTrue(truncated.getPresenceService().orElseThrow().getEntries().isEmpty());
        }
    }

    @Test
    void udpPresenceFragments()
    {
        String header = "4907980100";
        var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(header + "0E000008000001FFFF06000100028000"));
        var segment = packet.getPresenceService().orElseThrow();
        assertEquals(2, segment.getEntries().size());
        var empty = assertInstanceOf(PresenceFragment.class, segment.getEntries().getFirst());
        assertEquals(0, empty.getPrefix());
        assertEquals(-1, empty.getTotalLength());
        assertEquals(-1, empty.getFragmentNumber());
        assertTrue(empty.getItemCount().isEmpty());
        var zero = assertInstanceOf(PresenceFragment.class, segment.getEntries().getLast());
        assertEquals(0, zero.getTotalLength());
        assertEquals(65535, zero.getDeclaredLength());
        assertTrue(zero.getItemCount().isEmpty());
        assertEquals(0, zero.getPayloadLength());
        assertTrue(segment.getPositions().isPresent());

        var prefixed = assertInstanceOf(ServiceDatagram.class, udpMessage(header + "0E00010200000001FF"));
        var entry = prefixed.getPresenceService().orElseThrow().getEntries().getFirst();
        var fragment = assertInstanceOf(PresenceFragment.class, entry);
        assertEquals(255, fragment.getItemCount().orElseThrow());
        assertEquals(766, fragment.getMinimumTotalLength().orElseThrow());
        assertTrue(fragment.hasItemCountMismatch());
        assertTrue(fragment.getItems().isEmpty());

        for(String record: List.of("0800020000020605", "0E000100020000020605"))
        {
            for(int end = 2; end < record.length(); end += 2)
            {
                var partial = assertInstanceOf(ServiceDatagram.class, udpMessage(header + record.substring(0, end)));
                assertTrue(partial.getPresenceService().orElseThrow().getEntries().isEmpty());
            }
        }
    }

    @Test
    void udpPresenceItemBoundaries()
    {
        String header = "49079801000E00010106";
        for(String body: List.of("00000101", "00000201FF", "00000301FF02", "01000401FF0201"))
        {
            var packet = assertInstanceOf(ServiceDatagram.class, udpMessage(header + body + "06000100028000"));
            var segment = packet.getPresenceService().orElseThrow();
            var fragment = assertInstanceOf(PresenceFragment.class, segment.getEntries().getFirst());
            assertTrue(fragment.getItems().isEmpty());
            assertEquals(2, segment.getPositions().orElseThrow().getSelectedPositions());
        }
    }

    @Test
    void udpPresence()
    {
        String end = "060080FFFF0102";
        for(String prefix: new String[]{"", "0E0000", "08000000FFFF", "08000102000206FF", "0E0001000102000206FF"})
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4908980100" + prefix + end));
            var segment = message.getPresenceService().orElseThrow();
            assertEquals(0, segment.getSegment());
            assertEquals(128, segment.getPositions().orElseThrow().getSecondaryPositions());
            assertEquals(65535, segment.getPositions().orElseThrow().getSelectedPositions());
        }

        for(String body: new String[]{"", "06", "060080FFFF01", end + "00", "02" + end, "080001020007" + end,
            "08000102FFFF" + end, "0E00", "05"})
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4908980100" + body));
            assertTrue(message.getPresenceService().orElseThrow().getPositions().isEmpty(), body);
        }
    }

    @Test
    void udpPresenceRadioDestinations()
    {
        String body = "0B2C" + "3030313030323030303300" + "4031323334353637383900" +
            "3132333435363738395800" + "3939393939393939393900";
        var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4907980100" + body));
        var segment = message.getPresenceService().orElseThrow();
        var list = assertInstanceOf(PresenceTextList.class, segment.getEntries().getFirst());
        var destinations = list.getDestinations();
        assertEquals("0010020003", destinations.getFirst().value());
        assertEquals("001-002-0003", destinations.getFirst().getRadio().orElseThrow().toString());
        assertTrue(destinations.get(1).getRadio().isEmpty());
        assertTrue(destinations.get(2).getRadio().isEmpty());
        assertEquals("3=999-999-9999", destinations.getLast().toString());
    }

    @Test
    void udpPresenceDestinations()
    {
        String body = "0B16" + "4100".repeat(11) + "0B0400424300" + "06000100028000";
        var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4907980100" + body));
        var segment = message.getPresenceService().orElseThrow();
        var list = assertInstanceOf(PresenceTextList.class, segment.getEntries().getFirst());
        assertEquals(10, list.getDestinations().size());
        assertEquals(9, list.getDestinations().getLast().slot());
        assertTrue(assertInstanceOf(PresenceTextList.class, segment.getEntries().get(1)).getDestinations().isEmpty());
        assertTrue(segment.getPositions().isPresent());
    }

    @Test
    void udpPresenceProfileZeroFallback()
    {
        String body = "0B03414200" + "0A000080" + "00".repeat(23) + "06000100028000";
        var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4907980100" + body));
        var segment = message.getPresenceService().orElseThrow();
        assertTrue(segment.toString().contains("profileZeroFallback=true"));
        assertTrue(segment.getPositions().isPresent());
    }

    @Test
    void udpPresenceEntries()
    {
        String end = "060080FFFF0102";
        for(String prefix: new String[]{"09000000000000", "09000000000001", "0B00", "0B07" + end,
            "0A" + "00".repeat(25) + "11" + "FF".repeat(34)})
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4908980100" + prefix + end));
            var segment = message.getPresenceService().orElseThrow();
            assertEquals(1, segment.getEntries().size());
            assertTrue(segment.getPositions().isPresent());
        }
        for(String body: new String[]{"09000000000002" + end, "09000000000003" + end, "0B08" + end,
            "0B61" + "00".repeat(97) + end, "0A" + "00".repeat(25) + "FF" + end, "0A" + end})
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4908980100" + body));
            var segment = message.getPresenceService().orElseThrow();
            assertTrue(segment.getEntries().isEmpty());
            assertTrue(segment.getPositions().isEmpty());
        }
    }

    @Test
    void udpPresenceDefinitions()
    {
        String end = "06000100028000";
        String profile = "02" + "00".repeat(26);
        String group = "07" + "00".repeat(12);
        for(String body: new String[]{profile + "11", profile + "04", "0210" + "00".repeat(26),
            group + "FFFF", group + "0008", "0D00018A", "0D0001", "07"})
        {
            var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4907980100" + body + end));
            var segment = message.getPresenceService().orElseThrow();
            assertTrue(segment.getEntries().isEmpty(), body);
            assertTrue(segment.getPositions().isEmpty(), body);
        }
        String records = profile + "10" + "FFFF".repeat(16) + group + "0000" + end;
        var message = assertInstanceOf(ServiceDatagram.class, udpMessage("4906980100" + records));
        var segment = message.getPresenceService().orElseThrow();
        assertEquals(2, segment.getEntries().size());
        assertTrue(segment.getPositions().isPresent());
    }
}
