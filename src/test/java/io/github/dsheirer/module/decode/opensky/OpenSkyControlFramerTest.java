package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.module.decode.opensky.message.NeighborBroadcast;
import java.util.HexFormat;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OpenSkyControlFramerTest
{
    // Two successive protected packets from a Dallas neighbor announcement.
    private static final String START = "aca7f0fa033a8de2ab9b82897b68ee249d981f812dc82a49ce1d0aa6a0ee74245b3" +
        "c7e9a67cdcaddf9dc92a78fdaf7";
    private static final String END = "a28c311a7ad2b046add630a995f1ccba3f0beb5021dd91bb2db3a935ae4cd686fb6" +
        "fe59aa677fb947173866b73bfaf";

    private static OpenSkyPacketCode.Result packet(String hex)
    {
        return OpenSkyPacketCode.correct(HexFormat.of().parseHex(hex));
    }

    @Test
    void spansPacketsAndRemovesStuffedBits()
    {
        OpenSkyControlFramer framer = new OpenSkyControlFramer();
        assertTrue(framer.receive(packet(START)).isEmpty());
        List<OpenSkyLinkFrame> frames = framer.receive(packet(END));
        assertEquals(1, frames.size());
        NeighborBroadcast frame = assertInstanceOf(NeighborBroadcast.class, frames.get(0).getMessage());
        assertEquals(0x1F, frame.getOpcode());
        assertEquals(2010, frame.getSite());
        assertEquals("boa8", frame.getSiteName());
        assertEquals(11172, frame.getSystem());
        assertEquals("32.7799, -96.8023", frame.getLocation());
        assertEquals(List.of(378, 360), frame.getChannels());
        assertEquals("2A1FDA07626F61380477000500A93AF1FFA42B080201427A01000000D60002426801000000D600",
            frame.getMessage().toHexString());
    }

    @Test
    void discontinuityDiscardsPartialFrame()
    {
        OpenSkyControlFramer framer = new OpenSkyControlFramer();
        framer.receive(packet(START));
        framer.reset();
        assertTrue(framer.receive(packet(END)).isEmpty());
        framer.receive(packet(START));
        framer.receive(new OpenSkyPacketCode.Result(new byte[47], -1));
        assertTrue(framer.receive(packet(END)).isEmpty());
    }
}
