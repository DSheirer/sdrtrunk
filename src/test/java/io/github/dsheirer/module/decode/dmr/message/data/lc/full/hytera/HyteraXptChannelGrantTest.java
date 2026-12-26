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

package io.github.dsheirer.module.decode.dmr.message.data.lc.full.hytera;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dmr.DMRCrcMaskManager;
import io.github.dsheirer.module.decode.dmr.message.data.lc.LCMessageFactory;
import io.github.dsheirer.module.decode.dmr.message.data.lc.full.FullLCMessage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the Hytera XPT channel grant full link control.
 */
public class HyteraXptChannelGrantTest
{
    /**
     * The sample in the class javadoc, a terminator link control whose RS(12,9) checks with the terminator mask.
     */
    @Test
    public void sampleReadsSixteenBitTalkgroupAndSource()
    {
        CorrectedBinaryMessage message = CorrectedBinaryMessage.loadHex("496850100034002AF91A770C");
        FullLCMessage lc = new LCMessageFactory(new DMRCrcMaskManager(false)).createFull(message, 0L, 0, true);

        HyteraXptChannelGrant grant = assertInstanceOf(HyteraXptChannelGrant.class, lc);
        assertTrue(grant.isValid(), "Sample should pass the RS(12,9) check");
        assertEquals(5, grant.getChannel(), "Channel");
        assertEquals(52, grant.getTalkgroup().getValue(), "Talkgroup at bits 32-47");
        assertEquals(11001, grant.getSourceRadio().getValue(), "Source radio at bits 56-71");
    }

    /**
     * Bits 24-31 and 48-55 aren't part of the talkgroup or the source.
     */
    @Test
    public void bitsOutsideTheAddressesAreIgnored()
    {
        HyteraXptChannelGrant a = new HyteraXptChannelGrant(CorrectedBinaryMessage.loadHex("496850000034002AF9000000"), 0L, 0);
        HyteraXptChannelGrant b = new HyteraXptChannelGrant(CorrectedBinaryMessage.loadHex("4968505F0034A12AF9000000"), 0L, 0);
        assertEquals(52, a.getTalkgroup().getValue(), "Talkgroup");
        assertEquals(11001, a.getSourceRadio().getValue(), "Source radio");
        assertEquals(a.getTalkgroup().getValue(), b.getTalkgroup().getValue(), "Talkgroup");
        assertEquals(a.getSourceRadio().getValue(), b.getSourceRadio().getValue(), "Source radio");
    }
}
