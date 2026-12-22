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

package io.github.dsheirer.module.decode.dstar;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dstar.message.DSTARMessage;
import io.github.dsheirer.module.decode.dstar.message.DSTARMessageType;
import java.util.function.Function;

/**
 * Message filter for D-STAR messages, by message type.
 */
public class DSTARMessageFilter extends Filter<IMessage,DSTARMessageType>
{
    /**
     * Constructs an instance
     */
    public DSTARMessageFilter()
    {
        super("D-STAR Messages");

        for(DSTARMessageType type: DSTARMessageType.values())
        {
            add(new FilterElement<>(type));
        }
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof DSTARMessage && super.canProcess(message);
    }

    @Override
    public Function<IMessage,DSTARMessageType> getKeyExtractor()
    {
        return message -> message instanceof DSTARMessage dstar ? dstar.getMessageType() : null;
    }
}
