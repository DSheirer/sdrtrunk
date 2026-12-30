package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.module.decode.opensky.message.CoverageDatagram;
import io.github.dsheirer.module.decode.opensky.message.NeighborBroadcast;
import io.github.dsheirer.module.decode.opensky.message.Opcode;
import io.github.dsheirer.module.decode.opensky.message.PositionDatagram;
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
}
