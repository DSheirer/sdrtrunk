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

package io.github.dsheirer.module.decode.p25.phase1.message.tsbk.standard.osp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.reference.Digit;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Small TIA-102.AABC-E conformance fixes: SN-DATA_CHN_ANN_EXP (0x16) AA gating, telephone interconnect grant address
 * role (0x08 / 0x09) and the DTMF null escape pair (Table 2.3.13-1).
 */
public class AABCCleanupTest
{
    private static CorrectedBinaryMessage load(String hex)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(hex.length() * 4);
        for(int x = 0; x < hex.length(); x++)
        {
            int nibble = Character.digit(hex.charAt(x), 16);
            for(int bit = 0; bit < 4; bit++)
            {
                if((nibble & (0x8 >> bit)) != 0)
                {
                    message.set(x * 4 + bit);
                }
            }
        }
        return message;
    }

    private static SNDCPDataChannelAnnouncementExplicit announcement(String hex)
    {
        return new SNDCPDataChannelAnnouncementExplicit(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, load(hex), 0x3C0, 0L);
    }

    @Test
    void announcementWithAutonomousAccessShowsChannel()
    {
        //Over-the-air capture: AA=1 RA=1, Channel (T) 0-1289, Channel (R) FFFF, DAC 1
        SNDCPDataChannelAnnouncementExplicit ann = announcement("160000C00509FFFF0001115F");
        assertEquals(1, ann.getChannels().size());
        assertTrue(ann.toString().contains("CHAN:0-1289"), ann.toString());
        assertFalse(ann.toString().contains("**:"), ann.toString());
    }

    @Test
    void announcementWithoutAutonomousAccessHasNoChannel()
    {
        //Over-the-air capture: AA=0 RA=1, both channel fields FFFF (not valid when AA=0)
        SNDCPDataChannelAnnouncementExplicit ann = announcement("96000040FFFFFFFF0001BBFF");
        assertTrue(ann.getChannels().isEmpty());
        assertFalse(ann.toString().contains("CHAN:"), ann.toString());
        assertTrue(ann.toString().contains("REQUESTED-ACCESS"), ann.toString());
    }

    @Test
    void announcementWithNeitherAccessSaysNotAvailable()
    {
        SNDCPDataChannelAnnouncementExplicit ann = announcement("16000000FFFFFFFF00010000");
        assertTrue(ann.toString().contains("DATA SERVICE NOT AVAILABLE"), ann.toString());
    }

    private static void assertRadioAnyRole(List<Identifier> identifiers, int expected)
    {
        Identifier radio = identifiers.stream().filter(i -> i.getForm() == Form.RADIO).findFirst().orElseThrow();
        assertEquals(expected, (int)(Integer)radio.getValue());
        assertEquals(Role.ANY, radio.getRole(), "Octets 7-9 are the target for PSTN-initiated calls, else the source");
    }

    @Test
    void telephoneGrantAddressRoleIsAny()
    {
        TelephoneInterconnectVoiceChannelGrant grant = new TelephoneInterconnectVoiceChannelGrant(
            P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, load("08000400D90064000064" + "0000"), 0x3C0, 0L);
        assertRadioAnyRole(grant.getIdentifiers(), 100);
    }

    @Test
    void telephoneGrantUpdateAddressIsARadio()
    {
        TelephoneInterconnectVoiceChannelGrantUpdate update = new TelephoneInterconnectVoiceChannelGrantUpdate(
            P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, load("09000400D90064000064" + "0000"), 0x3C0, 0L);
        assertRadioAnyRole(update.getIdentifiers(), 100);
    }

    @Test
    void dtmfNullEscapePair()
    {
        assertEquals("503", Digit.decode(List.of(15, 15, 5, 0, 3)), "<escape><escape> is DTMF null");
        assertEquals("A1", Digit.decode(List.of(15, 0, 1)), "<escape>0 is DTMF 'A'");
        assertEquals("5551212", Digit.decode(List.of(5, 5, 5, 1, 2, 1, 2, 15, 15)));
    }
}
