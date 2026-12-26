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

package io.github.dsheirer.web.tls;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Creates a self-signed certificate for the web server's HTTPS: an EC P-256 key and an X.509 certificate for this
 * computer's names and network addresses, written as a PKCS12 keystore (.p12) for the web server and a PEM certificate
 * (.crt) that phones and other computers can install so that they trust it.
 *
 * The certificate is encoded here (DER) and signed with the JDK's ECDSA, so the bundled runtime needs no keytool and
 * no extra library.  It lasts 825 days, the longest that Apple devices accept for a server certificate, and carries the
 * server authentication extended key usage and the subject alternative names that browsers require.
 */
public final class SelfSignedCertificate
{
    public static final Duration VALIDITY = Duration.ofDays(825);
    public static final String ALIAS = "sdrtrunk";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter UTC_TIME = DateTimeFormatter.ofPattern("yyMMddHHmmss'Z'")
        .withZone(ZoneOffset.UTC);

    /**
     * A created keystore
     * @param keystore path of the PKCS12 keystore for the web server
     * @param certificateFile path of the PEM certificate for devices to install
     * @param password of the keystore and its key
     * @param certificate that was created
     * @param names DNS names in the certificate
     * @param addresses IP addresses in the certificate
     */
    public record Created(Path keystore, Path certificateFile, String password, X509Certificate certificate,
                          List<String> names, List<String> addresses)
    {
        /**
         * SHA-256 fingerprint of the certificate, as colon separated hex, to compare with what a browser shows
         */
        public String fingerprint()
        {
            try
            {
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(certificate.getEncoded());
                return HexFormat.ofDelimiter(":").withUpperCase().formatHex(digest);
            }
            catch(GeneralSecurityException e)
            {
                return "";
            }
        }
    }

    private SelfSignedCertificate()
    {
    }

    /**
     * Creates a keystore for this computer's host name, localhost and its network addresses.  The certificate file is
     * written beside the keystore with the .crt extension.
     * @param keystore path to write; an existing file is replaced
     * @return what was created
     */
    public static Created create(Path keystore) throws IOException, GeneralSecurityException
    {
        Set<String> names = new LinkedHashSet<>();
        names.add("localhost");

        try
        {
            String host = InetAddress.getLocalHost().getHostName();

            if(host != null && !host.isBlank() && !host.equalsIgnoreCase("localhost") && !isAddress(host))
            {
                names.add(host);

                if(!host.contains("."))
                {
                    names.add(host + ".local");
                }
            }
        }
        catch(IOException e)
        {
            //No host name: localhost and the addresses
        }

        return create(keystore, new ArrayList<>(names), localAddresses());
    }

    /**
     * Creates a keystore for the names and addresses
     * @param keystore path to write; an existing file is replaced
     * @param names DNS names; the first is the subject's common name
     * @param addresses IP addresses
     * @return what was created
     */
    public static Created create(Path keystore, List<String> names, List<InetAddress> addresses)
        throws IOException, GeneralSecurityException
    {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
        KeyPair keyPair = generator.generateKeyPair();

        String commonName = names.isEmpty() ? (addresses.isEmpty() ? "sdrtrunk" :
            addresses.getFirst().getHostAddress()) : names.getFirst();
        byte[] name = sequence(set(sequence(oid("2.5.4.3"), utf8(commonName))),
            set(sequence(oid("2.5.4.10"), utf8("sdrtrunk"))));
        Instant now = Instant.now();
        byte[] serial = new byte[16];
        RANDOM.nextBytes(serial);
        serial[0] &= 0x7F;

        byte[] signatureAlgorithm = sequence(oid("1.2.840.10045.4.3.2")); //ecdsa-with-SHA256
        byte[] tbs = sequence(
            tlv(0xA0, integer(BigInteger.TWO)), //Version 3
            integer(new BigInteger(1, serial)),
            signatureAlgorithm,
            name,
            sequence(time(now.minus(Duration.ofDays(1))), time(now.plus(VALIDITY))),
            name,
            keyPair.getPublic().getEncoded(), //SubjectPublicKeyInfo
            tlv(0xA3, sequence(
                extension("2.5.29.19", true, sequence()), //Basic constraints: not a CA
                extension("2.5.29.15", true, bitString(new byte[]{(byte)0x80}, 7)), //Key usage: digital signature
                extension("2.5.29.37", false, sequence(oid("1.3.6.1.5.5.7.3.1"))), //Extended key usage: server
                extension("2.5.29.17", false, subjectAltNames(names, addresses)),
                extension("2.5.29.14", false, octetString(keyIdentifier(keyPair))))));

        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(keyPair.getPrivate(), RANDOM);
        signer.update(tbs);
        byte[] encoded = sequence(tbs, signatureAlgorithm, bitString(signer.sign(), 0));

        X509Certificate certificate = (X509Certificate)CertificateFactory.getInstance("X.509")
            .generateCertificate(new ByteArrayInputStream(encoded));
        certificate.verify(keyPair.getPublic());

        String password = password();
        KeyStore store = KeyStore.getInstance("PKCS12");
        store.load(null, null);
        store.setKeyEntry(ALIAS, keyPair.getPrivate(), password.toCharArray(),
            new java.security.cert.Certificate[]{certificate});

        Path parent = keystore.toAbsolutePath().getParent();
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".keystore", ".tmp");

        try
        {
            try(OutputStream out = Files.newOutputStream(temporary))
            {
                store.store(out, password.toCharArray());
            }

            Files.move(temporary, keystore, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
        finally
        {
            Files.deleteIfExists(temporary);
        }

        Path certificateFile = certificatePath(keystore);
        Files.writeString(certificateFile, "-----BEGIN CERTIFICATE-----\n" +
            Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(encoded) + "\n-----END CERTIFICATE-----\n",
            StandardCharsets.US_ASCII);

        return new Created(keystore, certificateFile, password, certificate, List.copyOf(names),
            addresses.stream().map(InetAddress::getHostAddress).map(SelfSignedCertificate::withoutScope).toList());
    }

    /**
     * The .crt file beside a keystore
     */
    public static Path certificatePath(Path keystore)
    {
        String file = keystore.getFileName().toString();
        int dot = file.lastIndexOf('.');
        return keystore.resolveSibling((dot > 0 ? file.substring(0, dot) : file) + ".crt");
    }

    /**
     * Loopback and the addresses of this computer's network interfaces that are up, without link-local IPv6
     */
    public static List<InetAddress> localAddresses()
    {
        List<InetAddress> addresses = new ArrayList<>();
        addresses.add(InetAddress.getLoopbackAddress());

        try
        {
            for(NetworkInterface networkInterface: Collections.list(NetworkInterface.getNetworkInterfaces()))
            {
                if(!networkInterface.isUp() || networkInterface.isLoopback())
                {
                    continue;
                }

                for(InetAddress address: Collections.list(networkInterface.getInetAddresses()))
                {
                    if(!address.isLinkLocalAddress() && !addresses.contains(address))
                    {
                        addresses.add(address);
                    }
                }
            }
        }
        catch(SocketException e)
        {
            //Loopback only
        }

        return addresses;
    }

    /**
     * Random keystore password: it's stored in the settings, so nobody types it
     */
    private static String password()
    {
        byte[] bytes = new byte[18];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static boolean isAddress(String host)
    {
        return host.matches("[0-9.]+") || host.contains(":");
    }

    private static String withoutScope(String address)
    {
        int percent = address.indexOf('%');
        return percent > 0 ? address.substring(0, percent) : address;
    }

    private static byte[] subjectAltNames(List<String> names, List<InetAddress> addresses)
    {
        List<byte[]> entries = new ArrayList<>();

        for(String name: names)
        {
            entries.add(tlv(0x82, name.getBytes(StandardCharsets.US_ASCII))); //dNSName
        }

        for(InetAddress address: addresses)
        {
            entries.add(tlv(0x87, address.getAddress())); //iPAddress: 4 or 16 bytes
        }

        return sequence(entries.toArray(new byte[0][]));
    }

    private static byte[] keyIdentifier(KeyPair keyPair) throws GeneralSecurityException
    {
        byte[] digest = MessageDigest.getInstance("SHA-1").digest(keyPair.getPublic().getEncoded());
        byte[] identifier = new byte[20];
        System.arraycopy(digest, 0, identifier, 0, identifier.length);
        return identifier;
    }

    // ---- DER encoding ----

    private static byte[] extension(String oid, boolean critical, byte[] value)
    {
        return critical ? sequence(oid(oid), tlv(0x01, new byte[]{(byte)0xFF}), octetString(value)) :
            sequence(oid(oid), octetString(value));
    }

    private static byte[] time(Instant instant)
    {
        //UTCTime covers 1950 to 2049, which covers the validity
        return tlv(0x17, UTC_TIME.format(instant).getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] integer(BigInteger value)
    {
        return tlv(0x02, value.toByteArray());
    }

    private static byte[] utf8(String text)
    {
        return tlv(0x0C, text.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] octetString(byte[] value)
    {
        return tlv(0x04, value);
    }

    private static byte[] bitString(byte[] value, int unusedBits)
    {
        byte[] content = new byte[value.length + 1];
        content[0] = (byte)unusedBits;
        System.arraycopy(value, 0, content, 1, value.length);
        return tlv(0x03, content);
    }

    private static byte[] oid(String dotted)
    {
        String[] parts = dotted.split("\\.");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        base128(out, Long.parseLong(parts[0]) * 40 + Long.parseLong(parts[1]));

        for(int i = 2; i < parts.length; i++)
        {
            base128(out, Long.parseLong(parts[i]));
        }

        return tlv(0x06, out.toByteArray());
    }

    private static void base128(ByteArrayOutputStream out, long value)
    {
        int groups = 1;

        for(long rest = value >>> 7; rest != 0; rest >>>= 7)
        {
            groups++;
        }

        for(int group = groups - 1; group >= 0; group--)
        {
            int bits = (int)((value >>> (7 * group)) & 0x7F);
            out.write(group > 0 ? bits | 0x80 : bits);
        }
    }

    private static byte[] sequence(byte[]... parts)
    {
        return tlv(0x30, concat(parts));
    }

    private static byte[] set(byte[]... parts)
    {
        return tlv(0x31, concat(parts));
    }

    private static byte[] concat(byte[]... parts)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        for(byte[] part: parts)
        {
            out.writeBytes(part);
        }

        return out.toByteArray();
    }

    private static byte[] tlv(int tag, byte[] content)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int length = content.length;

        if(length < 0x80)
        {
            out.write(length);
        }
        else
        {
            int bytes = (32 - Integer.numberOfLeadingZeros(length) + 7) / 8;
            out.write(0x80 | bytes);

            for(int i = bytes - 1; i >= 0; i--)
            {
                out.write((length >>> (8 * i)) & 0xFF);
            }
        }

        out.writeBytes(content);
        return out.toByteArray();
    }
}
