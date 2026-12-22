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

package io.github.dsheirer.module.decode.fsk4;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.function.Function;

/** 4FSK 9600 transmissions in the channel message history. */
public class Fsk4BurstMessageFilter extends Filter<IMessage,Protocol>
{
    public Fsk4BurstMessageFilter()
    {
        super("4FSK 9600 Messages");
        add(new FilterElement<>(Protocol.FSK4_9600));
    }

    @Override
    public Function<IMessage,Protocol> getKeyExtractor()
    {
        return IMessage::getProtocol;
    }
}
