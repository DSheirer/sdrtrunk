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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraPseudoRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import java.util.List;

/**
 * Base class for DMO messages (EN 300 396-3 clauses 9.4 and 9.5).  The binary message starts at the message dependent
 * elements that follow the message type in the MAC header.
 */
public abstract class DmMessage extends TetraMessage
{
    private final DmAddressing mAddressing;

    protected DmMessage(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context);
        mAddressing = addressing;
    }

    public DmAddressing getAddressing()
    {
        return mAddressing;
    }

    /**
     * Indicates if the destination address is a group.  DMO messages without a call type are treated as group
     * addressed, which is the normal use of DMO.
     */
    public boolean isGroupCall()
    {
        return true;
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        if(mAddressing.destination() > 0)
        {
            identifiers.add(isGroupCall() ?
                new TetraTalkgroupIdentifier(mAddressing.destination(), mAddressing.mcc(), mAddressing.mnc(), Role.TO) :
                mAddressing.destinationType() == DmAddressType.PSEUDO_SSI ?
                    new TetraPseudoRadioIdentifier(mAddressing.destination(), Role.TO) :
                    new TetraRadioIdentifier(mAddressing.destination(), mAddressing.mcc(), mAddressing.mnc(), Role.TO));
        }

        if(mAddressing.source() > 0)
        {
            identifiers.add(mAddressing.isPseudoSource() ?
                new TetraPseudoRadioIdentifier(mAddressing.source(), Role.FROM) :
                new TetraRadioIdentifier(mAddressing.source(), mAddressing.mcc(), mAddressing.mnc(), Role.FROM));
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(mAddressing.source() > 0)
        {
            DmAddressing.describe(sb, "FROM", mAddressing.source(), mAddressing.sourceType());
        }

        if(mAddressing.destination() > 0)
        {
            DmAddressing.describe(sb, "TO", mAddressing.destination(), mAddressing.destinationType());
        }
    }
}
