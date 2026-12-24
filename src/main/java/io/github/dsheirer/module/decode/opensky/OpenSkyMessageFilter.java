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

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import java.util.function.Function;

/** OpenSky slot messages in the channel message history, with an element for each slot type. */
public class OpenSkyMessageFilter extends Filter<IMessage,String>
{
    private static final String SLOT_TYPE = "Slot type ";

    /**
     * Constructs an instance
     */
    public OpenSkyMessageFilter()
    {
        super("OpenSky Messages");
        add(new FilterElement<>(SLOT_TYPE + 'A'));
        add(new FilterElement<>(SLOT_TYPE + 'B'));
        add(new FilterElement<>(SLOT_TYPE + '?'));
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof OpenSkyMessage;
    }

    @Override
    public Function<IMessage,String> getKeyExtractor()
    {
        return message -> message instanceof OpenSkyMessage slot ? SLOT_TYPE + slot.getSlotType() : null;
    }
}
