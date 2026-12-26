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
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * SN-DATA_PAGE_REQ (opcode 0x15): DSO in octet 2, octets 3-4 reserved, Data Access Control in octets 5-6, target
 * WUID in octets 7-9.  Over-the-air capture 95001100000001008DF6A3E3: DSO 0x11, DAC 0x0001, target 36342 (0x008DF6).
 */
public class SNDCPDataPageRequestTest
{
    private static final String CAPTURE = "95001100000001008DF6A3E3";

    private static SNDCPDataPageRequest create(String hex)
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
        return new SNDCPDataPageRequest(P25P1DataUnitID.TRUNKING_SIGNALING_BLOCK_1, message, 0xE27, 0L);
    }

    @Test
    void targetIsTheWuidInOctets7To9()
    {
        SNDCPDataPageRequest page = create(CAPTURE);
        Identifier target = page.getTargetAddress();
        assertEquals(36342, (int)(Integer)target.getValue());
        assertEquals(Role.TO, target.getRole());
        List<Identifier> identifiers = page.getIdentifiers();
        assertEquals(1, identifiers.size(), "The message carries no source address");
    }

    @Test
    void dataAccessControlIsOctets5To6()
    {
        assertEquals(0x0001, create(CAPTURE).getDataAccessControl());
    }

    @Test
    void textNamesTheTarget()
    {
        String text = create(CAPTURE).toString();
        assertTrue(text.contains("TO:36342"), text);
        assertTrue(text.contains("DATA ACCESS CONTROL:0001"), text);
        assertFalse(text.contains("FM:"), text);
    }
}
