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

import io.github.dsheirer.module.decode.opensky.RoamingDetector.Roaming;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests the detection of radios that roam to the channel, with frames for TEI 7293
 */
class RoamingDetectorTest
{
    private static final String COMMAND = "E2FB";
    private static final String RESPONSE = "E0FB";
    private final RoamingDetector mDetector = new RoamingDetector();

    private static LinkFrame frame(String hex)
    {
        return LinkFrame.parse(HexFormat.of().parseHex(hex));
    }

    private Roaming process(String hex)
    {
        return mDetector.process(frame(hex));
    }

    /** RR response with the final bit */
    private static String poll(int receive)
    {
        return RESPONSE + String.format("01%02X", receive << 1 | 1);
    }

    private static String information(int send, int receive)
    {
        return COMMAND + String.format("%02X%02X4100000000", send << 1, receive << 1);
    }

    @Test
    void firstFrameToRadio()
    {
        assertEquals(Roaming.POSSIBLE, process(poll(59)));
        assertEquals(Roaming.NONE, process(poll(59)), "The radio is already here");
    }

    @Test
    void sequenceAdvancedOnOtherChannel()
    {
        assertEquals(Roaming.NONE, process(information(90, 91)));
        assertEquals(Roaming.NONE, process(poll(92)), "The radio's next frame");
        assertEquals(Roaming.ROAMED, process(poll(94)), "A registration on another channel");
        assertEquals(Roaming.NONE, process(poll(93)), "An earlier number");
    }

    @Test
    void sequenceWraps()
    {
        process(information(5, 126));
        assertEquals(Roaming.ROAMED, process(poll(1)));
        process(information(5, 127));
        assertEquals(Roaming.NONE, process(poll(0)));
    }

    @Test
    void otherFramesDontShowRoaming()
    {
        process(information(5, 10));
        assertEquals(Roaming.NONE, process(RESPONSE + String.format("01%02X", 20 << 1)), "No final bit");
        assertEquals(Roaming.NONE, process(COMMAND + String.format("01%02X", 30 << 1 | 1)), "Poll by the network");
        assertEquals(Roaming.NONE, process(information(6, 40)));
    }

    @Test
    void sequenceRestarts()
    {
        process(information(5, 50));
        assertEquals(Roaming.NONE, process(RESPONSE + "73"), "UA");
        assertEquals(Roaming.NONE, process(poll(1)));
        assertEquals(Roaming.NONE, process(COMMAND + "53"), "DISC");
        assertEquals(Roaming.POSSIBLE, process(poll(1)));
    }

    @Test
    void assignmentAndRemoval()
    {
        assertEquals(Roaming.NONE, process("01030F02A4011E051622E0FB040F0F0032030000050F00000000"));
        assertEquals(Roaming.NONE, process(poll(1)), "Assigned on this channel");
        assertEquals(Roaming.NONE, process("01030F06E0FB"));
        assertEquals(Roaming.POSSIBLE, process(poll(1)));
    }

    @Test
    void messageText()
    {
        LinkFrame frame = frame(poll(59));
        assertEquals("LINK TEI:7293 RR NR:59 P/F", frame.toString());
        frame.setRoaming(Roaming.POSSIBLE);
        assertEquals("LINK TEI:7293 RR NR:59 P/F RADIO POSSIBLY ROAMED TO THIS CHANNEL", frame.toString());
        frame.setRoaming(Roaming.ROAMED);
        assertEquals("LINK TEI:7293 RR NR:59 P/F RADIO ROAMED TO THIS CHANNEL", frame.toString());
    }
}
