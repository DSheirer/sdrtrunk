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
package io.github.dsheirer.module.decode.moto.message;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class UnknownCommandTest
{
    /**
     * Test: a command above the channel numbers that the decoder doesn't know is unknown; idle, known commands,
     * AMSS commands and channel numbers aren't
     */
    @Test
    void unknownCommands()
    {
        assertTrue(MotorolaTypeIIMessageFactory.isUnknownCommand(0x2F9));
        assertTrue(MotorolaTypeIIMessageFactory.isUnknownCommand(0x3A5));
        assertFalse(MotorolaTypeIIMessageFactory.isUnknownCommand(0x2F8));
        assertFalse(MotorolaTypeIIMessageFactory.isUnknownCommand(0x308));
        assertFalse(MotorolaTypeIIMessageFactory.isUnknownCommand(0x317));
        assertFalse(MotorolaTypeIIMessageFactory.isUnknownCommand(0x365));
        assertFalse(MotorolaTypeIIMessageFactory.isUnknownCommand(0x100));
    }
}
