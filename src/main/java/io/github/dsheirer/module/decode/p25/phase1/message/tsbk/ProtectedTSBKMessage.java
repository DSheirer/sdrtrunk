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

package io.github.dsheirer.module.decode.p25.phase1.message.tsbk;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.phase1.P25P1DataUnitID;
import io.github.dsheirer.module.decode.p25.reference.Direction;
import java.util.Collections;
import java.util.List;

/**
 * TSBK sent in protected mode (TIA-102.AABC-D 2.1: octet 0, bit 6).  The protection can't be removed, so the message
 * isn't parsed.  It reports the ISP or OSP unknown opcode so that nothing acts on the opcode it carries.
 */
public class ProtectedTSBKMessage extends TSBKMessage
{
    private final Direction mDirection;

    /**
     * Constructs a protected TSBK from the binary message sequence.
     *
     * @param direction inbound (ISP) or outbound (OSP)
     * @param dataUnitID TSBK1/2/3
     * @param message binary sequence
     * @param nac decoded from the NID
     * @param timestamp for the message
     */
    public ProtectedTSBKMessage(Direction direction, P25P1DataUnitID dataUnitID, CorrectedBinaryMessage message,
                                int nac, long timestamp)
    {
        super(dataUnitID, message, nac, timestamp);
        mDirection = direction;
    }

    @Override
    public Direction getDirection()
    {
        return mDirection;
    }

    @Override
    public Opcode getOpcode()
    {
        return getDirection() == Direction.INBOUND ? Opcode.ISP_UNKNOWN : Opcode.OSP_UNKNOWN;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getMessageStub());
        sb.append(" RAW OPCODE:").append(getOpcodeNumber());
        sb.append(" RAW MFID:").append(getMessage().getInt(8, 15));
        sb.append(" MSG:").append(getMessage().toHexString());
        return sb.toString();
    }
}
