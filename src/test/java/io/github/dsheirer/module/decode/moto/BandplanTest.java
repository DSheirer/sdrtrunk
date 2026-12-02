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

package io.github.dsheirer.module.decode.moto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.module.decode.moto.type.BandplanType;
import org.junit.jupiter.api.Test;

class BandplanTest
{
    /**
     * Commands that a control channel sends as the command of a word.  None may be a channel number.
     */
    private static final int[] COMMANDS = {0x2F8, 0x300, 0x302, 0x303, 0x308, 0x30A, 0x30B, 0x30D, 0x310, 0x311,
        0x315, 0x317, 0x318, 0x319, 0x31A, 0x31B, 0x320, 0x321, 0x322, 0x324, 0x32A, 0x32B, 0x32C, 0x32E, 0x340,
        0x360, 0x39F, 0x3A0, 0x3BF, 0x3C0};

    private static Bandplan bandplan(BandplanType type)
    {
        return new Bandplan(type, 0, 0, 0);
    }

    @Test
    void commandsAreNotChannels()
    {
        for(BandplanType type : BandplanType.values())
        {
            Bandplan bandplan = type == BandplanType.OBT ? new Bandplan(type, 406.0, 12.5, 380) : bandplan(type);

            for(int command : COMMANDS)
            {
                assertFalse(bandplan.isChannel(command), type + String.format(" command %03X", command));
            }
        }
    }

    @Test
    void rebanded()
    {
        Bandplan bandplan = bandplan(BandplanType.EIGHT_HUNDRED_REBANDED);

        //The control channel and a voice channel of a system that words were received from
        assertEquals(854_562_500, bandplan.getDownlinkFrequency(142));
        assertEquals(856_712_500, bandplan.getDownlinkFrequency(228));
        assertEquals(809_562_500, bandplan.getUplinkFrequency(142));
        assertEquals(851_012_500, bandplan.getDownlinkFrequency(0));
        assertEquals(861_987_500, bandplan.getDownlinkFrequency(0x1B7));
        assertEquals(851_025_000, bandplan.getDownlinkFrequency(0x1B8));
        assertEquals(854_000_000, bandplan.getDownlinkFrequency(0x22F));

        //Channels 0x230 to 0x2CF are channels of the other domestic plans.  The rebanded plan has no frequency
        //for them, and a system that uses one is not a rebanded system.
        assertTrue(bandplan.isChannel(0x230));
        assertEquals(0, bandplan.getDownlinkFrequency(0x230));
        assertTrue(bandplan.isChannel(0x2CF));
        assertEquals(0, bandplan.getUplinkFrequency(0x2CF));
        assertEquals(866_000_000, bandplan.getDownlinkFrequency(0x2D0));
        assertEquals(868_975_000, bandplan.getDownlinkFrequency(0x3BE));
        assertFalse(bandplan.isChannel(-1));
    }

    @Test
    void domesticAndSplinter()
    {
        assertEquals(869_012_500 - 25_000, bandplan(BandplanType.EIGHT_HUNDRED_DOMESTIC).getDownlinkFrequency(0x2CF));
        assertEquals(851_000_000, bandplan(BandplanType.EIGHT_HUNDRED_DOMESTIC_SPLINTER).getDownlinkFrequency(0));
        assertEquals(866_012_500, bandplan(BandplanType.EIGHT_HUNDRED_DOMESTIC_SPLINTER).getDownlinkFrequency(0x258));
    }

    @Test
    void international()
    {
        Bandplan bandplan = bandplan(BandplanType.EIGHT_HUNDRED_INTERNATIONAL);
        assertEquals(851_012_500 + 25_000L * 0x2F7, bandplan.getDownlinkFrequency(0x2F7));
        assertFalse(bandplan.isChannel(0x32F));
        assertEquals(851_000_000, bandplan(BandplanType.EIGHT_HUNDRED_INTERNATIONAL_SPLINTER).getDownlinkFrequency(0));
    }

    @Test
    void nineHundred()
    {
        Bandplan bandplan = bandplan(BandplanType.NINE_HUNDRED);
        assertEquals(935_012_500, bandplan.getDownlinkFrequency(0));
        assertEquals(896_012_500, bandplan.getUplinkFrequency(0));
        assertTrue(bandplan.isChannel(0x1DE));
        assertFalse(bandplan.isChannel(0x1DF));
    }

    @Test
    void otherBandTrunking()
    {
        //Base frequency in MHz, spacing in kHz
        Bandplan bandplan = new Bandplan(BandplanType.OBT, 406.0, 12.5, 380);
        assertFalse(bandplan.isChannel(379));
        assertEquals(406_000_000, bandplan.getDownlinkFrequency(380));
        assertEquals(406_125_000, bandplan.getDownlinkFrequency(390));
        assertEquals(415_125_000, bandplan.getUplinkFrequency(390));
        assertFalse(bandplan.isChannel(760));

        //No spacing configured: a channel without a frequency
        assertTrue(new Bandplan(BandplanType.OBT, 406.0, 0, 380).isChannel(380));
        assertEquals(0, new Bandplan(BandplanType.OBT, 406.0, 0, 380).getDownlinkFrequency(380));
    }
}
