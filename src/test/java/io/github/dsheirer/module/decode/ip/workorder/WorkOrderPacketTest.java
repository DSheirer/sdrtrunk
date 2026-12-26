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

package io.github.dsheirer.module.decode.ip.workorder;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks each work order content type, using made up packets.
 */
public class WorkOrderPacketTest
{
    public static final String SESSION_START = "004CCC4A0048000400000000000000005E0BE1000236000010FF";
    public static final String ACKNOWLEDGE = "004CCC4A0046000400000000000000005E0BE1001234";
    private static final String DETAILS_TEXT = "0001000\u00A5TEST CREW\u00A5123\u00A501022020030405\u00A5";

    /** Data packet with sequence number 513 that acknowledges 258 */
    private static String data(String content)
    {
        int length = content.length() / 2;
        return String.format("004CCC4A0001020201ABCD%04X66%06X00000100", length + 10, length) + content;
    }

    /** First fragment of a message */
    private static String message(String text, int additional)
    {
        byte[] octets = text.getBytes(StandardCharsets.ISO_8859_1);
        int length = octets.length + 8 + additional;
        return data(String.format("8100%02X%02X4C048214", length & 0xFF, length >> 8) + HexFormat.of().withUpperCase().formatHex(octets));
    }

    public static String details(String text, int additional)
    {
        return message(DETAILS_TEXT + text, additional);
    }

    public static String continued()
    {
        return data("6D6F72650D0A74657874");
    }

    public static String status()
    {
        return message("0002000\u00A53\u00A501022020\u00AE1\u00A32\u00A9\0\0\0", 0);
    }

    /** Parses the packet at an offset, with padding after it like the radio data has */
    private static <T extends WorkOrderPacket> T parse(String packet, Class<T> packetClass, WorkOrderPacketType type)
    {
        WorkOrderPacket parsed = WorkOrderPacketFactory.create(CorrectedBinaryMessage.loadHex("FFFF" + packet + "000000"), 16);
        assertEquals(type, parsed.getType());
        assertTrue(parsed.toString().startsWith(type.toString()));
        return assertInstanceOf(packetClass, parsed);
    }

    @Test
    void sessionStart()
    {
        assertEquals(Instant.parse("2020-01-01T00:00:00Z"),
            parse(SESSION_START, WorkOrderSessionStart.class, WorkOrderPacketType.SESSION_START).getSession());
    }

    @Test
    void acknowledge()
    {
        WorkOrderAcknowledge packet = parse(ACKNOWLEDGE, WorkOrderAcknowledge.class, WorkOrderPacketType.ACKNOWLEDGE);
        assertEquals(0x1234, packet.getAcknowledgedSequence());
        assertEquals(Instant.parse("2020-01-01T00:00:00Z"), packet.getSession());
    }

    @Test
    void details()
    {
        WorkOrderDetails packet = parse(details("Line one\r\nline \u00A5 two", 0), WorkOrderDetails.class,
            WorkOrderPacketType.DETAILS);
        assertEquals("TEST CREW", packet.getName());
        assertEquals("123", packet.getNumber());
        assertEquals(LocalDateTime.of(2020, 1, 2, 3, 4, 5), packet.getTime());
        assertEquals("Line one line \u00A5 two", packet.getDetails());
        assertEquals(513, packet.getSequence());
        assertEquals(258, packet.getAcknowledgedSequence());
        assertFalse(packet.isFragmented());
    }

    @Test
    void longDetailsContinue()
    {
        assertTrue(parse(details("Start", 700), WorkOrderDetails.class, WorkOrderPacketType.DETAILS).isFragmented());
        assertEquals("more text", parse(continued(), WorkOrderDetailsContinued.class,
            WorkOrderPacketType.DETAILS_CONTINUED).getDetails());
    }

    @Test
    void invalidTimeIsShownAsReceived()
    {
        WorkOrderDetails packet = parse(message("1\u00A5A\u00A52\u00A599999999999999\u00A5B", 0), WorkOrderDetails.class,
            WorkOrderPacketType.DETAILS);
        assertNull(packet.getTime());
        assertTrue(packet.toString().contains("TIME:99999999999999"));
    }

    @Test
    void statusValues()
    {
        assertEquals("0002000|3|01022020[1,2]",
            parse(status(), WorkOrderStatus.class, WorkOrderPacketType.STATUS).getValues());
    }

    /** Any truncated packet must parse without an error */
    @Test
    void truncatedPackets()
    {
        parse("004CCC4A0099", UnknownWorkOrderPacket.class, WorkOrderPacketType.UNKNOWN);

        for(String packet : new String[]{SESSION_START, ACKNOWLEDGE, details("Text", 0), continued(), status()})
        {
            for(int length = 0; length <= packet.length(); length += 2)
            {
                String truncated = "FFFF" + packet.substring(0, length);
                assertNotNull(WorkOrderPacketFactory.create(CorrectedBinaryMessage.loadHex(truncated), 16).toString());
            }
        }
    }
}
