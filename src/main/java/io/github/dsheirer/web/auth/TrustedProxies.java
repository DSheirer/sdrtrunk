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

package io.github.dsheirer.web.auth;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Reverse proxies whose X-Forwarded-For and X-Forwarded-Proto headers are believed.
 *
 * Behind a reverse proxy, every request arrives from the proxy's address.  The proxy adds the client's address to
 * the X-Forwarded-For header, so the rate limits, sessions and audit log use that instead.  Anyone can send the
 * header, so it is only read when the request comes from a trusted proxy, and the client address is the rightmost
 * address in the header that isn't itself a trusted proxy.  The addresses to its left were written by the client or
 * by proxies that aren't trusted.
 *
 * The proxies are IP addresses or CIDR ranges, for example: 127.0.0.1, 10.0.0.0/8, ::1, fd00::/8.  Names aren't
 * accepted, so checking an address never needs a DNS lookup.
 */
public final class TrustedProxies
{
    public static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
    public static final String FORWARDED_PROTO_HEADER = "X-Forwarded-Proto";
    public static final TrustedProxies NONE = new TrustedProxies("", List.of());

    private final String mSpecification;
    private final List<Range> mRanges;

    private TrustedProxies(String specification, List<Range> ranges)
    {
        mSpecification = specification;
        mRanges = ranges;
    }

    /**
     * Parses the proxies: IP addresses or CIDR ranges separated by commas or spaces.  Blank means none.
     * @throws IllegalArgumentException naming the entry that isn't an IP address or a CIDR range
     */
    public static TrustedProxies parse(String specification)
    {
        if(specification == null || specification.isBlank())
        {
            return NONE;
        }

        List<Range> ranges = new ArrayList<>();

        for(String entry: specification.trim().split("[,\\s]+"))
        {
            if(!entry.isEmpty())
            {
                ranges.add(Range.parse(entry));
            }
        }

        return new TrustedProxies(normalize(specification), Collections.unmodifiableList(ranges));
    }

    /**
     * Parses the proxies, or returns {@link #NONE} when the specification isn't valid.
     */
    public static TrustedProxies parseOrNone(String specification)
    {
        try
        {
            return parse(specification);
        }
        catch(IllegalArgumentException e)
        {
            return NONE;
        }
    }

    /**
     * Validates the specification for a settings editor.
     * @return null when valid, otherwise a message naming the entry that isn't valid
     */
    public static String validate(String specification)
    {
        try
        {
            parse(specification);
            return null;
        }
        catch(IllegalArgumentException e)
        {
            return e.getMessage();
        }
    }

    /**
     * Specification with single spaces after commas, for display and comparison.
     */
    public static String normalize(String specification)
    {
        if(specification == null || specification.isBlank())
        {
            return "";
        }

        return String.join(", ", specification.trim().split("[,\\s]+"));
    }

    /**
     * Normalized specification
     */
    public String getSpecification()
    {
        return mSpecification;
    }

    /**
     * Indicates if no proxy is trusted, so the forwarding headers are ignored.
     */
    public boolean isEmpty()
    {
        return mRanges.isEmpty();
    }

    /**
     * Indicates if the address is a trusted proxy.
     * @param address IP address literal, as the server reports the remote address
     */
    public boolean isTrusted(String address)
    {
        if(mRanges.isEmpty() || address == null)
        {
            return false;
        }

        InetAddress inetAddress = toAddress(address);

        if(inetAddress == null)
        {
            return false;
        }

        for(Range range: mRanges)
        {
            if(range.contains(inetAddress))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Client address of a request.
     * @param remoteAddress of the connection
     * @param forwardedFor values of the X-Forwarded-For headers, in the order received (may be empty)
     * @return the remote address, or the client address from X-Forwarded-For when the request came through trusted
     * proxies
     */
    public String getClientAddress(String remoteAddress, List<String> forwardedFor)
    {
        if(!isTrusted(remoteAddress) || forwardedFor == null || forwardedFor.isEmpty())
        {
            return remoteAddress;
        }

        //Each proxy appends the address it received the request from, so walk from the right, past trusted proxies
        List<String> hops = new ArrayList<>();

        for(String header: forwardedFor)
        {
            if(header != null)
            {
                for(String hop: header.split(","))
                {
                    hops.add(hop.trim());
                }
            }
        }

        for(int x = hops.size() - 1; x >= 0; x--)
        {
            String hop = stripPort(hops.get(x));

            if(toAddress(hop) == null)
            {
                //Not an address (empty, 'unknown' or garbage): nothing to its left can be believed
                return remoteAddress;
            }

            if(!isTrusted(hop))
            {
                return hop;
            }
        }

        //Every hop is a trusted proxy: the leftmost is the closest thing to a client
        String first = stripPort(hops.getFirst());
        return toAddress(first) != null ? first : remoteAddress;
    }

    /**
     * Scheme of a request.
     * @param remoteAddress of the connection
     * @param scheme of the connection to this server
     * @param forwardedProto value of the X-Forwarded-Proto header, or null
     * @return 'https' or 'http' from X-Forwarded-Proto when the request came from a trusted proxy, otherwise the
     * connection's scheme
     */
    public String getScheme(String remoteAddress, String scheme, String forwardedProto)
    {
        if(forwardedProto == null || !isTrusted(remoteAddress))
        {
            return scheme;
        }

        //A chain of proxies can send a list: the first is the scheme the client used
        String first = forwardedProto.split(",")[0].trim().toLowerCase(Locale.ROOT);
        return first.equals("https") || first.equals("http") ? first : scheme;
    }

    /**
     * Removes a port from an X-Forwarded-For entry: 192.0.2.1:4711 or [2001:db8::1]:4711.  A bare IPv6 address has
     * several colons and no brackets, and is left as is.
     */
    static String stripPort(String hop)
    {
        if(hop.startsWith("["))
        {
            int end = hop.indexOf(']');
            return end > 0 ? hop.substring(1, end) : hop;
        }

        int colon = hop.indexOf(':');

        if(colon > 0 && colon == hop.lastIndexOf(':'))
        {
            return hop.substring(0, colon);
        }

        return hop;
    }

    /**
     * Address for an IP literal, or null when it isn't one.  Never does a DNS lookup.
     */
    static InetAddress toAddress(String literal)
    {
        if(literal == null || literal.isEmpty())
        {
            return null;
        }

        try
        {
            return InetAddress.ofLiteral(literal);
        }
        catch(IllegalArgumentException e)
        {
            return null;
        }
    }

    @Override
    public String toString()
    {
        return mSpecification.isEmpty() ? "none" : mSpecification;
    }

    /**
     * Address range: a network address and prefix length.  A single address has the full prefix length.
     */
    private record Range(byte[] network, int prefixLength)
    {
        static Range parse(String entry)
        {
            String address = entry;
            Integer prefix = null;
            int slash = entry.indexOf('/');

            if(slash >= 0)
            {
                address = entry.substring(0, slash);

                try
                {
                    prefix = Integer.parseInt(entry.substring(slash + 1));
                }
                catch(NumberFormatException e)
                {
                    throw new IllegalArgumentException("'" + entry + "' has a prefix length that isn't a number");
                }
            }

            InetAddress inetAddress = toAddress(address);

            if(inetAddress == null)
            {
                throw new IllegalArgumentException("'" + entry + "' isn't an IP address or a CIDR range, for " +
                    "example 10.0.0.0/8");
            }

            byte[] bytes = inetAddress.getAddress();
            int bits = bytes.length * 8;

            if(prefix == null)
            {
                prefix = bits;
            }
            else if(prefix < 0 || prefix > bits)
            {
                throw new IllegalArgumentException("'" + entry + "' has a prefix length outside 0 to " + bits);
            }

            return new Range(mask(bytes, prefix), prefix);
        }

        boolean contains(InetAddress address)
        {
            byte[] bytes = address.getAddress();

            //An IPv4-mapped IPv6 address (::ffff:a.b.c.d) matches IPv4 ranges
            if(bytes.length == 16 && network.length == 4 && isIpv4Mapped(bytes))
            {
                bytes = Arrays.copyOfRange(bytes, 12, 16);
            }

            return bytes.length == network.length && Arrays.equals(mask(bytes, prefixLength), network);
        }

        private static boolean isIpv4Mapped(byte[] bytes)
        {
            for(int x = 0; x < 10; x++)
            {
                if(bytes[x] != 0)
                {
                    return false;
                }
            }

            return bytes[10] == (byte)0xFF && bytes[11] == (byte)0xFF;
        }

        private static byte[] mask(byte[] bytes, int prefixLength)
        {
            byte[] masked = bytes.clone();

            for(int x = 0; x < masked.length; x++)
            {
                int remaining = prefixLength - x * 8;

                if(remaining <= 0)
                {
                    masked[x] = 0;
                }
                else if(remaining < 8)
                {
                    masked[x] &= (byte)(0xFF << (8 - remaining));
                }
            }

            return masked;
        }
    }
}
