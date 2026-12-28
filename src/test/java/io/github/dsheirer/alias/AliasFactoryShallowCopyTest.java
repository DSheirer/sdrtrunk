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

package io.github.dsheirer.alias;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import io.github.dsheirer.alias.id.priority.Priority;
import org.junit.jupiter.api.Test;

/**
 * The alias editor's Clone button uses a shallow copy, which must keep the Listen priority of the original.
 */
public class AliasFactoryShallowCopyTest
{
    @Test
    public void shallowCopyKeepsPriority()
    {
        assertEquals(50, copyWithPriority(50).getPlaybackPriority());
    }

    @Test
    public void shallowCopyKeepsDoNotMonitor()
    {
        assertEquals(Priority.DO_NOT_MONITOR, copyWithPriority(Priority.DO_NOT_MONITOR).getPlaybackPriority());
    }

    @Test
    public void shallowCopyKeepsDefaultPriority()
    {
        Alias copy = AliasFactory.shallowCopyOf(new Alias("Dispatch"));

        assertEquals(Priority.DEFAULT_PRIORITY, copy.getPlaybackPriority());
        assertFalse(copy.hasCallPriority());
    }

    private static Alias copyWithPriority(int priority)
    {
        Alias original = new Alias("Dispatch");
        original.setCallPriority(priority);
        return AliasFactory.shallowCopyOf(original);
    }
}
