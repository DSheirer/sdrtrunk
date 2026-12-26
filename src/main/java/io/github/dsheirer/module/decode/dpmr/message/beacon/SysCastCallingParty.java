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

package io.github.dsheirer.module.decode.dpmr.message.beacon;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * SYScast2/SYScast3 calling party address (SYTYPE 3 and 4, clause 5.5.32.2.5): the most significant 10 bits (SYScast2) or least significant 14 bits (SYScast3) of the calling party address of the preceding goto channel message.
 */
public class SysCastCallingParty extends SysCastMessage
{
    private static final IntField MOST_SIGNIFICANT = IntField.length10(7);
    private static final IntField LEAST_SIGNIFICANT = IntField.length14(3);

    /**
     * Constructs an instance
     * @param message 17-bit SYScast field
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    public SysCastCallingParty(CorrectedBinaryMessage message, long timestamp, boolean valid, int index)
    {
        super(message, timestamp, valid, index);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SYSCAST_CALLING_PARTY;
    }

    /**
     * Indicates if this field carries the most significant 10 bits (true) or least significant 14 bits (false).
     */
    public boolean isMostSignificant()
    {
        return getSysCastType(getMessage()) == TYPE_CALLING_PARTY_MSB;
    }

    /**
     * Address fragment: most significant 10 bits or least significant 14 bits.
     */
    public int getAddressFragment()
    {
        return getMessage().getInt(isMostSignificant() ? MOST_SIGNIFICANT : LEAST_SIGNIFICANT);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(isMostSignificant() ? " CALLING PARTY MSB:" : " CALLING PARTY LSB:")
            .append(String.format("%04X", getAddressFragment())).toString();
    }
}
