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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;
import org.junit.jupiter.api.Test;

/**
 * The Phase 2 telephone interconnect voice channel grant and grant update (TIA-102.BBAD-A 3.44 and 3.45, Figures
 * 103-106) carry Reserved and Length in octet 2 and the Service Options in octet 3.  The other voice service messages
 * (eg Figure 23, Figure 28) carry the Service Options in octet 2.
 */
public class TelephoneInterconnectGrantServiceOptionsTest
{
    /**
     * Service options: emergency, encrypted, priority 5 (AABC-D 2.3.11).
     */
    private static final int SERVICE_OPTIONS = 0xC5;
    private static final int ADDRESS = 0x123456;

    private static CorrectedBinaryMessage octets(int... octets)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(octets.length * 8);

        for(int x = 0; x < octets.length; x++)
        {
            message.load(x * 8, 8, octets[x]);
        }

        return message;
    }

    /**
     * Figures 103 and 105: MCO, Reserved/Length=10, Service Options, Channel (2), Call Timer (2), Address (3).
     */
    private static CorrectedBinaryMessage implicit(int mco)
    {
        return octets(mco, 10, SERVICE_OPTIONS, 0x10, 0x64, 0x01, 0x2C, 0x12, 0x34, 0x56);
    }

    /**
     * Figures 104 and 106: MCO, Reserved/Length=12, Service Options, Channel (T) (2), Channel (R) (2), Call Timer (2),
     * Address (3).
     */
    private static CorrectedBinaryMessage explicit(int mco)
    {
        return octets(mco, 12, SERVICE_OPTIONS, 0x10, 0x64, 0x10, 0x65, 0x01, 0x2C, 0x12, 0x34, 0x56);
    }

    private static void assertServiceOptions(VoiceServiceOptions options)
    {
        assertTrue(options.isEmergency(), options.toString());
        assertTrue(options.isEncrypted(), options.toString());
        assertEquals(5, options.getPriority(), options.toString());
    }

    @Test
    void grantImplicit()
    {
        TelephoneInterconnectVoiceChannelGrantImplicit grant = new TelephoneInterconnectVoiceChannelGrantImplicit(
            implicit(0x48), 0);
        assertServiceOptions(grant.getServiceOptions());
        assertEquals(1, grant.getChannel().getValue().getDownlinkBandIdentifier());
        assertEquals(100, grant.getChannel().getValue().getDownlinkChannelNumber());
        assertEquals(ADDRESS, grant.getTargetAddress().getValue());
    }

    @Test
    void grantUpdateImplicit()
    {
        TelephoneInterconnectVoiceChannelGrantUpdateImplicit update =
            new TelephoneInterconnectVoiceChannelGrantUpdateImplicit(implicit(0x49), 0);
        assertServiceOptions(update.getServiceOptions());
        assertEquals(100, update.getChannel().getValue().getDownlinkChannelNumber());
        assertEquals(ADDRESS, update.getTargetAddress().getValue());
    }

    @Test
    void grantExplicit()
    {
        TelephoneInterconnectVoiceChannelGrantExplicit grant = new TelephoneInterconnectVoiceChannelGrantExplicit(
            explicit(0xC8), 0);
        assertServiceOptions(grant.getServiceOptions());
        assertEquals(100, grant.getChannel().getValue().getDownlinkChannelNumber());
        assertEquals(ADDRESS, grant.getTargetAddress().getValue());
    }

    @Test
    void grantUpdateExplicit()
    {
        TelephoneInterconnectVoiceChannelGrantUpdateExplicit update =
            new TelephoneInterconnectVoiceChannelGrantUpdateExplicit(explicit(0xC9), 0);
        assertServiceOptions(update.getServiceOptions());
        assertEquals(100, update.getChannel().getValue().getDownlinkChannelNumber());
        assertEquals(ADDRESS, update.getTargetAddress().getValue());
    }

    /**
     * The length octet is not the service options: a clear call isn't shown as encrypted or emergency, whatever the
     * length.
     */
    @Test
    void clearCallIsClear()
    {
        CorrectedBinaryMessage message = implicit(0x48);
        message.load(16, 8, 0x00);
        VoiceServiceOptions options = new TelephoneInterconnectVoiceChannelGrantImplicit(message, 0).getServiceOptions();
        assertFalse(options.isEncrypted());
        assertFalse(options.isEmergency());
        assertEquals(0, options.getPriority());
    }

    /**
     * A sibling with the Service Options in octet 2 is unchanged (Figure 23).
     */
    @Test
    void channelUserReadsOctet2()
    {
        TelephoneInterconnectVoiceChannelUser user = new TelephoneInterconnectVoiceChannelUser(
            octets(0x03, SERVICE_OPTIONS, 0x01, 0x2C, 0x12, 0x34, 0x56), 0);
        assertServiceOptions(user.getServiceOptions());
    }
}
