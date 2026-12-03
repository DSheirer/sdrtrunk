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

package io.github.dsheirer.module.decode.edacs;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.edacs.message.EDACSMessage;
import io.github.dsheirer.module.decode.edacs.type.EDACSMessageType;
import java.util.function.Function;

/**
 * Message filter for EDACS messages, by message type.
 */
public class EDACSMessageFilter extends Filter<IMessage, String>
{
    private final KeyExtractor mKeyExtractor = new KeyExtractor();

    public EDACSMessageFilter()
    {
        super("EDACS Messages");

        for(EDACSMessageType type: EDACSMessageType.values())
        {
            add(new FilterElement<>(type.toString()));
        }
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof EDACSMessage && super.canProcess(message);
    }

    @Override
    public Function<IMessage, String> getKeyExtractor()
    {
        return mKeyExtractor;
    }

    private class KeyExtractor implements Function<IMessage, String>
    {
        @Override
        public String apply(IMessage message)
        {
            if(message instanceof EDACSMessage edacs)
            {
                return edacs.getMessageType().toString();
            }

            return null;
        }
    }
}
