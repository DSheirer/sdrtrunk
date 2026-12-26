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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import java.util.function.Function;

/**
 * Message filter for YSF messages, by message type.
 */
public class YSFMessageFilter extends Filter<IMessage,YSFMessageType>
{
    private final KeyExtractor mKeyExtractor = new KeyExtractor();

    /**
     * Constructs an instance
     */
    public YSFMessageFilter()
    {
        super("YSF Messages");

        for(YSFMessageType type: YSFMessageType.values())
        {
            add(new FilterElement<>(type));
        }
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof YSFMessage && super.canProcess(message);
    }

    @Override
    public Function<IMessage,YSFMessageType> getKeyExtractor()
    {
        return mKeyExtractor;
    }

    /**
     * Key extractor for YSF messages
     */
    private static class KeyExtractor implements Function<IMessage,YSFMessageType>
    {
        @Override
        public YSFMessageType apply(IMessage message)
        {
            return message instanceof YSFMessage ysf ? ysf.getMessageType() : null;
        }
    }
}
