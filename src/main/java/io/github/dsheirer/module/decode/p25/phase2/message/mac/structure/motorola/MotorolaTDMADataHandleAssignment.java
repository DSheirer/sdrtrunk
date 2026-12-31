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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.motorola;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.MacStructureVendor;
import java.util.List;

/**
 * Motorola TDMA data channel handle assignment.  Opcode 134 (0x86)
 *
 * Assigns a temporary, one octet handle to the radio.  The inbound schedule (DatchInboundSchedule) then uses the handle to
 * reserve inbound timeslots for the radio.  The handle is released after the transfer and reused for other radios, so it
 * doesn't identify a radio beyond the transfer.
 *
 * Observed on the Victoria Radio Network (VRN) TDMA data channel in both the DATCH and the SACCH timeslots.
 */
public class MotorolaTDMADataHandleAssignment extends MacStructureVendor
{
    private static final IntField HANDLE = IntField.length8(OCTET_4_BIT_24);
    private static final IntField TARGET_ADDRESS = IntField.length24(OCTET_5_BIT_32);
    private Identifier mTargetAddress;

    /**
     * Constructs the message
     *
     * @param message containing the message bits
     * @param offset into the message for this structure
     */
    public MotorolaTDMADataHandleAssignment(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /**
     * Textual representation of this message
     */
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getOpcode());
        sb.append(" TO:").append(getTargetAddress());
        sb.append(" HANDLE:").append(String.format("%02X", getHandle()));
        return sb.toString();
    }

    /**
     * Temporary handle for the radio
     */
    public int getHandle()
    {
        return getInt(HANDLE);
    }

    /**
     * Radio that the handle is assigned to
     */
    public Identifier getTargetAddress()
    {
        if(mTargetAddress == null)
        {
            mTargetAddress = APCO25RadioIdentifier.createTo(getInt(TARGET_ADDRESS));
        }

        return mTargetAddress;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return List.of(getTargetAddress());
    }
}
