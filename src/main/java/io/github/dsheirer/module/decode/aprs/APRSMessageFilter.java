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

package io.github.dsheirer.module.decode.aprs;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.aprs.message.APRSMessageType;
import io.github.dsheirer.module.decode.aprs.message.AX25Message;
import java.util.function.Function;

/**
 * Filter for APRS messages by message type
 */
public class APRSMessageFilter extends Filter<IMessage,APRSMessageType>
{
    private final KeyExtractor mKeyExtractor = new KeyExtractor();

    /**
     * Constructs an instance
     */
    public APRSMessageFilter()
    {
        super("APRS Messages");

        for(APRSMessageType type: APRSMessageType.values())
        {
            add(new FilterElement<>(type));
        }
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof AX25Message && super.canProcess(message);
    }

    @Override
    public Function<IMessage,APRSMessageType> getKeyExtractor()
    {
        return mKeyExtractor;
    }

    /**
     * Key extractor for APRS messages
     */
    private static class KeyExtractor implements Function<IMessage,APRSMessageType>
    {
        @Override
        public APRSMessageType apply(IMessage message)
        {
            return message instanceof AX25Message ax25 ? ax25.getMessageType() : null;
        }
    }
}
