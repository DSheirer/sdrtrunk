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
package io.github.dsheirer.module.decode.opensky;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the detection of calls with a talker at the site, and the uplink echo, with symbols 0 to 79 of received slots
 */
class LocalTalkerDetectorTest
{
    /** Consecutive slots of the second channel of site 14 of Centerpoint Energy, when call 15 starts on the third */
    private static final String[] SLOTS = {
        "22313002203123000222123203222312200221030330122101331100230331020220013103000330",
        "22313302203123000222123203222332222313123011331100223031220202231113120311333000",
        "22313002203123000222123203222322211020100321210323022002023230311021112013200320",
        "22313302203123113011222310021110211112103033323131131130311202010033332333333300",
        "22313002203123113011222310021130233020010312130131023001301331201300201121000030",
        "22313302203123000222123203222320203133012030032220333111022020233211302332033020"};

    private static int[] levels(String symbols)
    {
        int[] levels = new int[Slot.LENGTH];

        for(int x = 0; x < symbols.length(); x++)
        {
            levels[x] = symbols.charAt(x) - '0';
        }

        return levels;
    }

    private static Header header(int slot)
    {
        return Header.decode(levels(SLOTS[slot]));
    }

    private static List<OpenSkyMessage> assemble(String... slots)
    {
        List<OpenSkyMessage> messages = new ArrayList<>();
        SlotAssembler assembler = new SlotAssembler(message -> messages.add((OpenSkyMessage)message));
        assembler.start(0, 0);

        for(String slot : slots)
        {
            for(int level : levels(slot))
            {
                assembler.receive(level, 0);
            }
        }

        return messages;
    }

    @Test
    void startOfCall()
    {
        List<OpenSkyMessage> messages = assemble(SLOTS[2], SLOTS[3], SLOTS[4], SLOTS[5]);
        assertEquals(List.of(false, true, true, false), messages.stream().map(OpenSkyMessage::isLocalTalker).toList());
        String text = messages.get(1).toString();
        assertTrue(text.contains(" ACTIVE CALL:15 GROUP:61082 CHANNEL INDEX:3 LOCAL TALKER"), text);
    }

    /** The call could have been announced before the first header. */
    @Test
    void startNotReceived()
    {
        LocalTalkerDetector detector = new LocalTalkerDetector();
        assertFalse(detector.process(header(3)));
        assertFalse(detector.process(header(4)));

        detector.reset();
        detector.process(header(2));
        detector.reset();
        assertFalse(detector.process(header(3)));
    }

    /** A new call can have the number of an earlier call. */
    @Test
    void callNumberUsedAgain()
    {
        LocalTalkerDetector detector = new LocalTalkerDetector();
        assertFalse(detector.process(header(3)));

        for(int x = 0; x < 60; x++)
        {
            assertFalse(detector.process(header(0)));
        }

        assertTrue(detector.process(header(3)));
    }

    /** Voice transmission on the second channel of site 7, received at the site. */
    private static final String VOICE_ECHO =
        "22313302013123113031231020022323212000123023013201020223331012301113132133333331";
    /** Echo on the first channel of site 7, without a call */
    private static final String DATA_ECHO =
        "22313303102123000222130203222331020231003003201002031011213230313113310003233123";

    @Test
    void uplinkEcho()
    {
        assertFalse(header(0).hasUplinkEcho());
        Header voice = Header.decode(levels(VOICE_ECHO));
        assertTrue(voice.hasUplinkEcho());
        assertEquals(0x24C, voice.getUplinkEcho());
        assertEquals(8, voice.getCallNumber());
        assertEquals(3, voice.getLevel(10));
        Header data = Header.decode(levels(DATA_ECHO));
        assertTrue(data.hasUplinkEcho());
        assertNotEquals(3, data.getLevel(10));
        assertEquals(0, data.getCallNumber());
    }

    /** The echo replaces part of the sync, which isn't an error, and the framer's prediction isn't needed. */
    @Test
    void syncWithEcho()
    {
        for(String symbols : List.of(VOICE_ECHO, DATA_ECHO))
        {
            assertTrue(Slot.countSyncErrors(levels(symbols), 0, Slot.NETWORK_SYNC) > 0);
            List<OpenSkyMessage> messages = assemble(SLOTS[0], symbols, SLOTS[0]);
            assertFalse(messages.get(1).isPredicted());
            assertTrue(messages.get(1).isValid());
            assertEquals(0, messages.get(1).getSyncErrors());
            assertTrue(messages.get(1).toString().contains(" UPLINK ECHO:"));
            assertTrue(messages.get(2).isPredicted(), "Slots without an echo still need a sync");
        }
    }

    /** Symbol errors outside of the echo still count. */
    @Test
    void syncErrorsWithEcho()
    {
        int[] levels = levels(VOICE_ECHO);
        levels[0] = 0;
        assertEquals(1, new OpenSkyMessage(0, levels, 4, true).getSyncErrors());
        assertFalse(new OpenSkyMessage(0, levels, 4, true).isPredicted());
        levels[1] = 0;
        assertEquals(2, new OpenSkyMessage(0, levels, 5, true).getSyncErrors());
        assertTrue(new OpenSkyMessage(0, levels, 5, true).isPredicted());
    }
}
