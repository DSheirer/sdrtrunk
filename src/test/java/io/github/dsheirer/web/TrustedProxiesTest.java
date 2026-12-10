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

package io.github.dsheirer.web;

import io.github.dsheirer.web.auth.TrustedProxies;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the trusted reverse proxy list and the client address and scheme it derives from the forwarding headers.
 */
public class TrustedProxiesTest
{
    @Test
    public void blankTrustsNoProxy()
    {
        assertSame(TrustedProxies.NONE, TrustedProxies.parse(null));
        assertSame(TrustedProxies.NONE, TrustedProxies.parse("  "));
        assertTrue(TrustedProxies.NONE.isEmpty());
        assertFalse(TrustedProxies.NONE.isTrusted("127.0.0.1"));
    }

    @Test
    public void addressesAndRanges()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1, 10.0.0.0/8  192.168.1.0/25,fd00::/8");
        assertEquals("127.0.0.1, 10.0.0.0/8, 192.168.1.0/25, fd00::/8", proxies.getSpecification());
        assertTrue(proxies.isTrusted("127.0.0.1"));
        assertFalse(proxies.isTrusted("127.0.0.2"));
        assertTrue(proxies.isTrusted("10.255.1.2"));
        assertFalse(proxies.isTrusted("11.0.0.1"));
        assertTrue(proxies.isTrusted("192.168.1.127"));
        assertFalse(proxies.isTrusted("192.168.1.128"));
        assertTrue(proxies.isTrusted("fd12:3456::1"));
        assertFalse(proxies.isTrusted("fe80::1"));
        assertFalse(proxies.isTrusted("not an address"));
        assertFalse(proxies.isTrusted(null));
    }

    @Test
    public void ipv4MappedAddressMatchesIpv4Range()
    {
        //Jetty can report an IPv4 client on a dual-stack socket this way
        assertTrue(TrustedProxies.parse("10.0.0.0/8").isTrusted("::ffff:10.1.2.3"));
    }

    @Test
    public void namesAndBadRangesAreRefused()
    {
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("proxy.example.org"));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("10.0.0.0/33"));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("10.0.0.0/x"));
        assertThrows(IllegalArgumentException.class, () -> TrustedProxies.parse("::1/129"));
        assertNotNull(TrustedProxies.validate("127.0.0.1, nope"));
        assertNull(TrustedProxies.validate("127.0.0.1, ::1"));
        assertSame(TrustedProxies.NONE, TrustedProxies.parseOrNone("127.0.0.1, nope"));
    }

    @Test
    public void headersIgnoredFromAnUntrustedAddress()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1");
        assertEquals("192.0.2.50", proxies.getClientAddress("192.0.2.50", List.of("203.0.113.9")));
        assertEquals("http", proxies.getScheme("192.0.2.50", "http", "https"));
        assertEquals("192.0.2.50", TrustedProxies.NONE.getClientAddress("192.0.2.50", List.of("203.0.113.9")));
    }

    @Test
    public void clientIsTheRightmostUntrustedHop()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1, 10.0.0.0/8");

        assertEquals("203.0.113.9", proxies.getClientAddress("127.0.0.1", List.of("203.0.113.9")));
        //A client that sends its own header can't choose its address: the proxy appends the real one
        assertEquals("203.0.113.9", proxies.getClientAddress("127.0.0.1", List.of("198.51.100.1, 203.0.113.9")));
        //Two trusted proxies in a chain
        assertEquals("203.0.113.9", proxies.getClientAddress("127.0.0.1", List.of("203.0.113.9, 10.1.1.1")));
        //Several header lines are one list
        assertEquals("203.0.113.9", proxies.getClientAddress("127.0.0.1", List.of("198.51.100.1",
            "203.0.113.9")));
        //No header
        assertEquals("127.0.0.1", proxies.getClientAddress("127.0.0.1", List.of()));
        //Every hop is a trusted proxy
        assertEquals("10.1.1.1", proxies.getClientAddress("127.0.0.1", List.of("10.1.1.1, 10.2.2.2")));
    }

    @Test
    public void portsAndIpv6Hops()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1");
        assertEquals("203.0.113.9", proxies.getClientAddress("127.0.0.1", List.of("203.0.113.9:4711")));
        assertEquals("2001:db8::1", proxies.getClientAddress("127.0.0.1", List.of("[2001:db8::1]:4711")));
        assertEquals("2001:db8::1", proxies.getClientAddress("127.0.0.1", List.of("2001:db8::1")));
    }

    @Test
    public void garbageHopStopsTheWalk()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1");
        assertEquals("127.0.0.1", proxies.getClientAddress("127.0.0.1", List.of("203.0.113.9, unknown")));
        assertEquals("127.0.0.1", proxies.getClientAddress("127.0.0.1", List.of("")));
    }

    @Test
    public void forwardedScheme()
    {
        TrustedProxies proxies = TrustedProxies.parse("127.0.0.1");
        assertEquals("https", proxies.getScheme("127.0.0.1", "http", "https"));
        assertEquals("https", proxies.getScheme("127.0.0.1", "http", "HTTPS, http"));
        assertEquals("http", proxies.getScheme("127.0.0.1", "http", "gopher"));
        assertEquals("http", proxies.getScheme("127.0.0.1", "http", null));
    }
}
