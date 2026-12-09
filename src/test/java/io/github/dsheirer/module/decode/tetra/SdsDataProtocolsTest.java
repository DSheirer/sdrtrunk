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
import io.github.dsheirer.module.decode.tetra.identifier.TetraIpAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraAddress;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.cmce.DSdsData;
import io.github.dsheirer.module.decode.tetra.message.sds.ConcatenatedSdsPart;
import io.github.dsheirer.module.decode.tetra.message.sds.LocationSystemTransfer;
import io.github.dsheirer.module.decode.tetra.message.sds.NmeaPosition;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsConcatenatedMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessageFactory;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsReassembler;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsTransfer;
import io.github.dsheirer.module.decode.tetra.message.sds.UdhTransfer;
import io.github.dsheirer.module.decode.tetra.message.sds.lip.LipShortLocationReport;
import io.github.dsheirer.module.decode.tetra.message.sndcp.SnUnitData;
import io.github.dsheirer.module.decode.tetra.phy.TetraLogicalChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Location system (NMEA), concatenated SDS reassembly and LIP over packet data
 */
public class SdsDataProtocolsTest
{
    //Commonly published NMEA example sentences with valid checksums
    private static final String RMC = "$GPRMC,123519,A,4807.038,N,01131.000,E,022.4,084.4,230394,003.1,W*6A";
    private static final String GGA = "$GPGGA,123519,4807.038,N,01131.000,E,1,08,0.9,545.4,M,46.9,M,,*47";
    private static final double LATITUDE = 48 + 7.038 / 60;
    private static final double LONGITUDE = 11 + 31.0 / 60;
    private static final int SENDER = 615;
    private static final int RECIPIENT = 100;

    private static TetraContext context(long timestamp)
    {
        return new TetraContext(timestamp, 1, 1, 1, TetraLogicalChannel.SCH_F,
            new TetraAddress(TetraAddress.AddressType.SSI, RECIPIENT, -1, -1), 0);
    }

    private static TetraBits text(TetraBits bits, String text)
    {
        for(byte value : text.getBytes(StandardCharsets.ISO_8859_1))
        {
            bits.add(value & 0xFF, 8);
        }

        return bits;
    }

    /**
     * SDS-TRANSFER header after the protocol identifier: message type 0, no delivery report, no short form report,
     * no storage/forwarding, message reference
     */
    private static TetraBits transfer(int protocol, int reference)
    {
        return new TetraBits().add(protocol, 8).add(0, 4).add(0, 2).add(0, 1).add(0, 1).add(reference, 8);
    }

    /**
     * Concatenation control: transfer, short reference, part count and part number
     */
    private static TetraBits control(TetraBits bits, int reference, int parts, int number)
    {
        return bits.add(0, 3).add(0, 1).add(reference, 4).add(parts, 8).add(number, 8);
    }

    private static SdsMessage sds(TetraBits bits)
    {
        return SdsMessageFactory.create(bits.message(), 3, context(1000));
    }

    private static List<IDecodeEvent> receive(TetraMessage... messages)
    {
        TetraDecoderState state = new TetraDecoderState(1, new TetraNetworkState());
        List<IDecodeEvent> events = new ArrayList<>();
        state.addDecodeEventListener(events::add);

        for(TetraMessage message : messages)
        {
            state.receive(message);
        }

        return events;
    }

    /**
     * D-SDS-DATA from the sender with SDS type 4 user data
     */
    private static DSdsData sdsData(TetraBits data)
    {
        String bits = data.toString();
        TetraBits pdu = new TetraBits().add(15, 5).add(1, 2).add(SENDER, 24).add(3, 2).add(bits.length(), 11)
            .add(bits).add(0, 1);
        return assertInstanceOf(DSdsData.class, TetraMessageFactory.createDownlinkCmce(pdu.message(), context(1000)));
    }

    private static Identifier from(IDecodeEvent event)
    {
        return event.getIdentifierCollection().getIdentifiers().stream()
            .filter(identifier -> identifier.getRole() == Role.FROM).findFirst().orElseThrow();
    }

    @Test
    public void nmeaSentences()
    {
        NmeaPosition rmc = NmeaPosition.parse(RMC);
        assertNotNull(rmc);
        assertEquals(LATITUDE, rmc.latitude(), 1e-9);
        assertEquals(LONGITUDE, rmc.longitude(), 1e-9);
        assertEquals(22.4 * 1.852, rmc.speed(), 1e-9);
        assertEquals(84.4, rmc.heading());

        NmeaPosition gga = NmeaPosition.parse("junk\r\n" + GGA + "\r\n");
        assertNotNull(gga);
        assertEquals(LATITUDE, gga.latitude(), 1e-9);
        assertNull(gga.speed());

        assertNull(NmeaPosition.parse(RMC.replace("*6A", "*6B")), "checksum mismatch");
        assertNull(NmeaPosition.parse("$GPRMC,123519,V,4807.038,N,01131.000,E,022.4,084.4,230394,003.1,W"), "no fix");
        assertEquals(-LATITUDE, NmeaPosition.parse("$GPGLL,4807.038,S,01131.000,W,123519,A").latitude(), 1e-9);
    }

    @Test
    public void locationSystemIsPlotted()
    {
        TetraBits data = text(transfer(0x83, 7).add(LocationSystemTransfer.CODING_SCHEME_NMEA, 8), RMC);
        LocationSystemTransfer transfer = assertInstanceOf(LocationSystemTransfer.class, sds(data));
        assertTrue(transfer.hasPosition());
        assertTrue(transfer.getDescription().contains("NMEA " + RMC), transfer.getDescription());

        List<IDecodeEvent> events = receive(sdsData(data));
        assertEquals(1, events.size());
        PlottableDecodeEvent event = assertInstanceOf(PlottableDecodeEvent.class, events.getFirst());
        assertEquals(DecodeEventType.GPS, event.getEventType());
        assertEquals(LATITUDE, event.getLocation().getLatitude(), 1e-9);
        assertEquals(84.4, event.getHeading());
        assertEquals(SENDER, from(event).getValue());
    }

    @Test
    public void simpleLocationNmeaIsPlotted()
    {
        TetraBits data = text(new TetraBits().add(0x03, 8).add(0, 8), GGA);
        List<IDecodeEvent> events = receive(sdsData(data));
        assertEquals(1, events.size());
        PlottableDecodeEvent event = assertInstanceOf(PlottableDecodeEvent.class, events.getFirst());
        assertEquals(LONGITUDE, event.getLocation().getLongitude(), 1e-9);
    }

    @Test
    public void concatenatedTlTextOutOfOrderWithRepeats()
    {
        //Part 1: payload protocol 0x82 (SDS-TL text), then the text SDU: no time stamp, ISO 8859-1, "Hello "
        TetraBits first = text(control(transfer(0x8C, 1), 5, 2, 1).add(0x82, 8).add(0, 1).add(1, 7), "Hello ");
        TetraBits second = text(control(transfer(0x8C, 2), 5, 2, 2), "world");
        ConcatenatedSdsPart part1 = assertInstanceOf(ConcatenatedSdsPart.class, sds(first));
        ConcatenatedSdsPart part2 = assertInstanceOf(ConcatenatedSdsPart.class, sds(second));
        assertTrue(part1.isConcatenationPart());

        SdsReassembler reassembler = new SdsReassembler();
        assertNull(reassembler.add(part2, context(1000), SENDER, RECIPIENT));
        assertNull(reassembler.add(part2, context(1100), SENDER, RECIPIENT), "repeated part");
        SdsConcatenatedMessage message = reassembler.add(part1, context(1200), SENDER, RECIPIENT);
        assertNotNull(message);
        assertEquals(2, message.getPartCount());
        assertEquals("Hello world", message.getSdsMessage().getText());
        assertInstanceOf(SdsTransfer.class, message.getSdsMessage());

        //The parts don't make events of their own, the reassembled message does
        List<IDecodeEvent> events = receive(sdsData(first), sdsData(second), message);
        assertEquals(1, events.size());
        assertEquals(DecodeEventType.TEXT_MESSAGE, events.getFirst().getEventType());
        assertEquals("Hello world", events.getFirst().getDetails());
        assertEquals(SENDER, from(events.getFirst()).getValue());
    }

    @Test
    public void concatenatedLipWithoutSdsTl()
    {
        //A LIP short location report (76 bits) split over two parts of protocol 0x0C
        String lip = new TetraBits().add(0, 2).add(0, 2).add(0x0ABCDEF, 25).add(0x123456, 24).add(1, 3).add(10, 7)
            .add(2, 4).add(0, 1).add(0, 8).toString();
        TetraBits first = control(new TetraBits().add(0x0C, 8), 9, 2, 1).add(0x0A, 8).add(lip.substring(0, 40));
        TetraBits second = control(new TetraBits().add(0x0C, 8), 9, 2, 2).add(lip.substring(40));

        SdsReassembler reassembler = new SdsReassembler();
        assertNull(reassembler.add((ConcatenatedSdsPart)sds(first), context(1000), SENDER, RECIPIENT));
        SdsConcatenatedMessage message = reassembler.add((ConcatenatedSdsPart)sds(second), context(1100), SENDER,
            RECIPIENT);
        assertNotNull(message);
        LipShortLocationReport report = assertInstanceOf(LipShortLocationReport.class, message.getSdsMessage());
        assertEquals(10.0, report.getSpeed());
    }

    @Test
    public void concatenatedPartsExpire()
    {
        TetraBits first = text(control(transfer(0x8C, 1), 3, 2, 1).add(0x82, 8).add(0, 1).add(1, 7), "a");
        TetraBits second = text(control(transfer(0x8C, 2), 3, 2, 2), "b");
        SdsReassembler reassembler = new SdsReassembler();
        assertNull(reassembler.add((ConcatenatedSdsPart)sds(first), context(1000), SENDER, RECIPIENT));
        assertNull(reassembler.add((ConcatenatedSdsPart)sds(second), context(1000 + SdsReassembler.LIFETIME_MILLIS +
            1), SENDER, RECIPIENT));
    }

    /**
     * UDH text part: no time stamp, ISO 8859-1, header length 5: concatenated text element (8-bit reference)
     */
    private static TetraBits udh(int reference, int parts, int number, String segment)
    {
        return text(transfer(0x8A, number).add(0, 1).add(1, 7).add(5, 8).add(0, 8).add(3, 8).add(reference, 8)
            .add(parts, 8).add(number, 8), segment);
    }

    @Test
    public void concatenatedUdhText()
    {
        UdhTransfer part1 = assertInstanceOf(UdhTransfer.class, sds(udh(42, 2, 1, "Long ")));
        UdhTransfer part2 = assertInstanceOf(UdhTransfer.class, sds(udh(42, 2, 2, "message")));
        assertEquals("Long ", part1.getText());
        assertTrue(part1.getDescription().contains("TEXT PART 1/2"), part1.getDescription());

        SdsReassembler reassembler = new SdsReassembler();
        assertNull(reassembler.add(part1, context(1000), SENDER, RECIPIENT));
        SdsConcatenatedMessage message = reassembler.add(part2, context(1100), SENDER, RECIPIENT);
        assertNotNull(message);
        assertEquals("Long message", message.getSdsMessage().getText());
    }

    /**
     * SN-UNITDATA (PDU type, NSAPI, no compression) with an IPv4/UDP datagram from 10.1.2.3 port 5000
     */
    private static SnUnitData packet(TetraBits payload)
    {
        String data = payload.toString();
        int total = 20 + 8 + data.length() / 8;
        TetraBits bits = new TetraBits().add(4, 4).add(5, 4).add(0, 4).add(0, 4)
            .add(4, 4).add(5, 4).add(0, 8).add(total, 16).add(0, 32).add(64, 8).add(17, 8).add(0, 16)
            .add(0x0A010203L, 32).add(0x0A000001L, 32)
            .add(5000, 16).add(5001, 16).add(8 + data.length() / 8, 16).add(0, 16).add(data);
        return new SnUnitData(bits.message(), context(1000));
    }

    @Test
    public void lipOverPacketData()
    {
        //Short location report without the protocol identifier, padded to 10 octets
        TetraBits lip = new TetraBits().add(0, 2).add(0, 2).add(0x0ABCDEF, 25).add(0x123456, 24).add(1, 3).add(10, 7)
            .add(2, 4).add(0, 1).add(0, 8).add(0, 4);
        SnUnitData data = packet(lip);
        assertNotNull(data.getLipReport());
        assertTrue(data.getIpv4Summary().contains("UDP PORTS:5000 > 5001"), data.getIpv4Summary());

        List<IDecodeEvent> events = receive(data);
        assertEquals(1, events.size());
        PlottableDecodeEvent event = assertInstanceOf(PlottableDecodeEvent.class, events.getFirst());
        assertEquals(DecodeEventType.GPS, event.getEventType());
        TetraIpAddress from = assertInstanceOf(TetraIpAddress.class, from(event));
        assertEquals("10.1.2.3", from.getValue().toString());
    }

    @Test
    public void otherUdpPayloadIsNotLip()
    {
        SnUnitData data = packet(text(new TetraBits(), "hello, world"));
        assertNull(data.getLipReport());
        List<IDecodeEvent> events = receive(data);
        assertEquals(DecodeEventType.DATA_PACKET, events.getFirst().getEventType());
        assertFalse(events.getFirst() instanceof PlottableDecodeEvent);
    }

    @Test
    public void binaryDataWithTextProtocolIsNotText()
    {
        //Periodic data seen on a real system: simple text protocol, coding scheme 16, binary content
        TetraBits data = new TetraBits().add(0x021000300A73C401L, 64);
        SdsMessage message = sds(data);
        assertNull(message.getText());
        assertEquals("SDS SIMPLE TEXT NOT TEXT CODING SCHEME:16 DATA:00300A73C401", message.getDescription());

        List<IDecodeEvent> events = receive(sdsData(data));
        assertEquals(DecodeEventType.SDM, events.getFirst().getEventType());

        //Real text with NUL padding is still text
        TetraBits padded = text(new TetraBits().add(0x02, 8).add(1, 8), "OK").add(0, 16);
        assertEquals("OK", sds(padded).getText());
    }
}
