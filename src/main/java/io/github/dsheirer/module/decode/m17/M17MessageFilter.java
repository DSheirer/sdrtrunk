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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.m17.message.M17Message;
import io.github.dsheirer.module.decode.m17.message.M17MessageType;
import java.util.function.Function;

/**
 * Message filter for M17 messages, by message type.
 */
public class M17MessageFilter extends Filter<IMessage,M17MessageType>
{
    /**
     * Constructs an instance
     */
    public M17MessageFilter()
    {
        super("M17 Messages");

        for(M17MessageType type: M17MessageType.values())
        {
            add(new FilterElement<>(type));
        }
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof M17Message && super.canProcess(message);
    }

    @Override
    public Function<IMessage,M17MessageType> getKeyExtractor()
    {
        return message -> message instanceof M17Message m17 ? m17.getMessageType() : null;
    }
}
