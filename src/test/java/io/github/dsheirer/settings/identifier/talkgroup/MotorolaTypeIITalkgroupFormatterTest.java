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

package io.github.dsheirer.settings.identifier.talkgroup;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIIRadioIdentifier;
import io.github.dsheirer.module.decode.moto.identifier.MotorolaTypeIITalkgroup;
import io.github.dsheirer.settings.identifier.IntegerFormat;
import org.junit.jupiter.api.Test;

class MotorolaTypeIITalkgroupFormatterTest
{
    @Test
    void talkgroupsAndRadiosAreFiveDecimalOrFourHexadecimalDigits()
    {
        MotorolaTypeIITalkgroup talkgroup = new MotorolaTypeIITalkgroup(800);
        MotorolaTypeIIRadioIdentifier radio = new MotorolaTypeIIRadioIdentifier(55631, Role.FROM);

        assertEquals("00800", MotorolaTypeIITalkgroupFormatter.format(talkgroup, IntegerFormat.DECIMAL, true));
        assertEquals("800", MotorolaTypeIITalkgroupFormatter.format(talkgroup, IntegerFormat.DECIMAL, false));
        assertEquals("0320", MotorolaTypeIITalkgroupFormatter.format(talkgroup, IntegerFormat.HEXADECIMAL, true));
        assertEquals("55631", MotorolaTypeIITalkgroupFormatter.format(radio, IntegerFormat.DECIMAL, true));
        assertEquals("D94F", MotorolaTypeIITalkgroupFormatter.format(radio, IntegerFormat.HEXADECIMAL, true));
    }
}
