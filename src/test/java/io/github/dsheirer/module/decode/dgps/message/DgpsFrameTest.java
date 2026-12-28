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

package io.github.dsheirer.module.decode.dgps.message;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.bits.BinaryMessage;
import java.util.List;
import org.junit.jupiter.api.Test;

class DgpsFrameTest
{
    private static final String HEADER = "888EA0A6404060A48A8C404040E11336";
    private static final String OBSERVATION = "020093606D66D0FC3000630D1FC1FED72AC1FCFDBFFED31AB26B133132FF016B" +
        "55FCFD18FEF4FDC523235463FFE8EAE2FCFD3700067B0A13AB6E7400127A13FCFDA5FFF55B29736E06B7FF057BFFFCFE" +
        "2AFF149C3F1B0ED3A8FF8FAB3FFCFD4CFF7C4C660903";
    private static final String PAGE = "0200940A0D070E000000004041428303";
    private static final String COMPANION = "0200980D01991C34F000000000000000007F03";

    @Test
    void decodesTypedMessages()
    {
        DgpsFrame frame = new DgpsFrame(BinaryMessage.loadHex(HEADER + OBSERVATION + PAGE + COMPANION));
        assertEquals(6, frame.getSequence());
        assertEquals(0, frame.getLink());
        List<CmrMessage> messages = frame.getMessages();
        assertEquals(3, messages.size());
        CmrObservation observation = assertInstanceOf(CmrObservation.class, messages.get(0));
        assertEquals(13, observation.getStation());
        assertEquals(6, observation.getSatelliteCount());
        CmrPlusPage page = assertInstanceOf(CmrPlusPage.class, messages.get(1));
        assertEquals(7, page.getPage());
        assertEquals(14, page.getLastPage());
        assertEquals(13, page.getStation());
        CmrType98 companion = assertInstanceOf(CmrType98.class, messages.get(2));
        assertEquals(104, companion.getPayload().size());
    }

    @Test
    void rejectsIncompleteRecordsAndInvalidAddresses()
    {
        assertTrue(new DgpsFrame(BinaryMessage.loadHex(HEADER + PAGE + "020093FF0003")).getMessages().isEmpty());
        BinaryMessage message = BinaryMessage.loadHex(HEADER + PAGE);
        message.flip(111);
        assertTrue(new DgpsFrame(message).getMessages().isEmpty());
        assertNull(new StationPosition(BinaryMessage.loadHex("0215" + "00".repeat(19))).getLocation());
    }
}
