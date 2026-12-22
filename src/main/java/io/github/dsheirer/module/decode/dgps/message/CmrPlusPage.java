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

package io.github.dsheirer.module.decode.dgps.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;

/** Type 0x94 CMR+ station information fragment. Page numbers are zero based. */
public class CmrPlusPage extends CmrMessage
{
    private static final IntField STATION = IntField.length8(32);
    private static final IntField PAGE = IntField.length8(40);
    private static final IntField LAST_PAGE = IntField.length8(48);
    private static final int DATA = 56;

    CmrPlusPage(BinaryMessage message)
    {
        super(message);
    }

    public int getStation()
    {
        return mMessage.getInt(STATION);
    }

    public int getPage()
    {
        return mMessage.getInt(PAGE);
    }

    public int getLastPage()
    {
        return mMessage.getInt(LAST_PAGE);
    }

    public BinaryMessage getData()
    {
        return mMessage.getSubMessage(DATA, mMessage.size() - 16);
    }
}
