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

package io.github.dsheirer.module.decode.p25.phase2.message.mac.structure;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.MacOpcode;
import java.util.Collections;
import java.util.List;

/**
 * Contents of a MAC PDU with the protected (P) bit set in its header (TIA-102.BBAD-A 2.1 and 4.3).  The contents are
 * encrypted, so they aren't parsed, and the structure reports the UNKNOWN opcode so that nothing acts on them.
 */
public class ProtectedMacStructure extends MacStructure
{
    /**
     * Constructs the structure
     *
     * @param message containing the MAC PDU
     * @param offset bit index to the start of the MAC PDU contents
     */
    public ProtectedMacStructure(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    public MacOpcode getOpcode()
    {
        return MacOpcode.UNKNOWN;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        return "PROTECTED MAC PDU MSG:" + getMessage().get(getOffset(), getMessage().size()).toHexString();
    }
}
