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

import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;

/**
 * Automatic Multiple Site Select (AMSS).  One word, with the site in commands 0x360 to 0x39F.
 */
public class AutomaticMultipleSiteSelect extends MotorolaTypeIIMessage
{
    /**
     * Lowest and highest command values of this message
     */
    public static final int COMMAND_MINIMUM = 0x360;
    public static final int COMMAND_MAXIMUM = 0x39F;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param word with the site in the command
     */
    public AutomaticMultipleSiteSelect(long timestamp, OutboundSignallingWord word)
    {
        super(timestamp, word);
    }

    @Override
    public MotorolaTypeIIMessageType getMessageType()
    {
        return MotorolaTypeIIMessageType.AMSS;
    }

    /**
     * Site number.  The site is sent counting from 0 and is referred to counting from 1.
     */
    public int getSite()
    {
        return getWord(0).getCommand() - COMMAND_MINIMUM + 1;
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" SITE:").append(getSite()).toString();
    }
}
