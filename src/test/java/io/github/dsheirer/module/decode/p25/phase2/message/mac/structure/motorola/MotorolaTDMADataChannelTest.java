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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.motorola;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JUnit tests for the channels in the Motorola TDMA data channel announcement, where FFFF is an unused channel and
 * the last channel is repeated to fill the message.
 */
public class MotorolaTDMADataChannelTest
{
    private static MotorolaTDMADataChannel create(String hex)
    {
        return new MotorolaTDMADataChannel(new CorrectedBinaryMessage(BinaryMessage.loadHex(hex)), 0);
    }

    private static List<String> channels(String hex)
    {
        return create(hex).getActiveChannels().stream().map(Object::toString).toList();
    }

    @Test
    void repeatedChannelIsListedOnce()
    {
        //Observed on the Victoria Radio Network
        assertEquals(List.of("8-62", "3-96"), channels("8B900FFF803EFF3060FF3060FF3060"));
    }

    @Test
    void unusedChannels()
    {
        MotorolaTDMADataChannel none = create("8B900FFFFFFFFFFFFFFFFFFFFFFFFF");
        assertTrue(none.getActiveChannels().isEmpty());
        assertTrue(none.getChannels().isEmpty());
        assertTrue(none.toString().contains("NOT ACTIVE"));
        assertEquals(List.of("3-96"), channels("8B900FFF3060FFFFFFFFFFFFFFFFFF"));
    }

    @Test
    void channelNumber15IsValid()
    {
        assertEquals(List.of("3-15"), channels("8B900FFF300FFF300FFF300FFF300F"));
    }

    @Test
    void channelsInTheSameBand()
    {
        String hex = "8B900FFF3060FF3064FF3068FF306C";
        assertEquals(List.of("3-96", "3-100", "3-104", "3-108"), channels(hex));
        assertTrue(create(hex).toString().contains("CHAN4:3-108"));
    }
}
