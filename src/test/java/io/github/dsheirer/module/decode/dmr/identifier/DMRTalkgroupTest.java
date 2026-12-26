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

package io.github.dsheirer.module.decode.dmr.identifier;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Compressed (dialed) talkgroup values from ETSI TS 102 361-2 V2.5.1 Annex C: B2 for the diallable talkgroup
 * address space up to 0xDF6767 (table C.5, examples in table C.6) and B4 for the non-diallable prefixes 10 to 14
 * from 0xDF6768 to 0xE02AB7 (table C.7, examples in table C.8).
 */
public class DMRTalkgroupTest
{
    @Test
    void diallableTalkgroupsUseB2()
    {
        assertEquals(1234567, DMRTalkgroup.getCompressed(0x1B91FD));
        assertEquals(123460, DMRTalkgroup.getCompressed(0x02C00B));
    }

    @Test
    void nonDiallableTalkgroupsUseB4()
    {
        assertEquals(12005678, DMRTalkgroup.getCompressed(0xDFCBB6));
        assertEquals(13001234, DMRTalkgroup.getCompressed(0xDFE16A));

        //First and last address of the prefix 10 to 14 space (figure C.4)
        assertEquals(10000000, DMRTalkgroup.getCompressed(0xDF6768));
        assertEquals(14009999, DMRTalkgroup.getCompressed(0xE02AB7));
    }

    @Test
    void reservedAndSpecialAddressesAreNotConverted()
    {
        assertEquals(0xE02AB8, DMRTalkgroup.getCompressed(0xE02AB8));
        assertEquals(0xFFFFFF, DMRTalkgroup.getCompressed(0xFFFFFF));
    }
}
