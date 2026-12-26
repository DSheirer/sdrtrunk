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
 * SYScast1 (clause 5.5.32.1): beacon system identity code and registration requirement.
 */
public class SysCastSystemIdentity extends SysCastMessage
{
    private static final int REGISTRATION_REQUIRED = 0;
    private static final IntField SYSTEM_IDENTITY_CODE = IntField.length14(3);

    /**
     * Constructs an instance
     * @param message 17-bit SYScast field
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    public SysCastSystemIdentity(CorrectedBinaryMessage message, long timestamp, boolean valid, int index)
    {
        super(message, timestamp, valid, index);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SYSCAST_SYSTEM_IDENTITY;
    }

    /**
     * System identity code (14 bits)
     */
    public int getSystemIdentityCode()
    {
        return getMessage().getInt(SYSTEM_IDENTITY_CODE);
    }

    /**
     * Indicates if MS are required to register before access.
     */
    public boolean isRegistrationRequired()
    {
        return getMessage().get(REGISTRATION_REQUIRED);
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append(" SYSTEM:").append(getSystemIdentityCode())
            .append(isRegistrationRequired() ? " REGISTRATION REQUIRED" : "").toString();
    }
}
