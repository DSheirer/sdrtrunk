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

import io.github.dsheirer.module.decode.edacs.identifier.EDACSStandardTalkgroup;
import io.github.dsheirer.module.decode.edacs.identifier.EDACSTalkgroup;
import io.github.dsheirer.settings.identifier.IntegerFormat;
import org.junit.jupiter.api.Test;

/**
 * Tests that only a Standard talkgroup has an agency-fleet-subfleet format.
 */
class EDACSTalkgroupFormatterTest
{
    @Test
    void formattedTalkgroup()
    {
        EDACSStandardTalkgroup standard = new EDACSStandardTalkgroup(457);
        assertEquals("03-091", EDACSTalkgroupFormatter.format(standard, IntegerFormat.FORMATTED, false));
        assertEquals("457", EDACSTalkgroupFormatter.format(standard, IntegerFormat.DECIMAL, false));
        assertEquals("457", EDACSTalkgroupFormatter.format(new EDACSTalkgroup(457), IntegerFormat.FORMATTED, false));
        assertEquals("15-157", EDACSTalkgroupFormatter.format(new EDACSStandardTalkgroup(2047), IntegerFormat.FORMATTED,
            false));
    }
}
