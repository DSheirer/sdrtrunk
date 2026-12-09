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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressType;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmAddressing;
import java.util.List;

/**
 * Base class for the DMO MAC PDUs that carry addressing and a layer 3 message (DMAC-SYNC and DMAC-DATA)
 */
public abstract class DmacMessage extends MacMessage
{
    private static final IntField ADDRESS_TYPE = IntField.range(0, 1);
    private static final IntField ADDRESS = IntField.range(0, 23);
    private static final IntField MESSAGE_TYPE = IntField.range(0, 4);
    private int mFrameCountdown;
    private int mMessageStart = -1;
    private DmAddressing mAddressing = new DmAddressing(0, 0, 0, -1, 0);

    protected DmacMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    protected void setFrameCountdown(int countdown)
    {
        mFrameCountdown = countdown;
    }

    /**
     * Parses the destination and source addresses, mobile network identity and message type
     * @param pointer to the destination address type
     * @param hasNetworkIdentity true for direct and repeater communication
     * @param encryptionState of the PDU
     */
    protected void parseAddresses(int pointer, boolean hasNetworkIdentity, int encryptionState)
    {
        int destination = 0;
        int source = 0;
        int mni = 0;
        DmAddressType destinationType = DmAddressType.fromValue(getInt(ADDRESS_TYPE, pointer));
        pointer += 2;

        if(destinationType.hasAddress())
        {
            destination = getInt(ADDRESS, pointer);
            pointer += 24;
        }

        DmAddressType sourceType = DmAddressType.fromValue(getInt(ADDRESS_TYPE, pointer));
        pointer += 2;

        if(sourceType.hasAddress())
        {
            source = getInt(ADDRESS, pointer);
            pointer += 24;
        }

        if(hasNetworkIdentity)
        {
            mni = getInt(ADDRESS, pointer);
            pointer += 24;
        }

        mAddressing = new DmAddressing(destination, source, mni, getInt(MESSAGE_TYPE, pointer), encryptionState,
            destinationType, sourceType);
        mMessageStart = pointer + 5;
    }

    /**
     * Number of transmission frames to follow
     */
    public int getFrameCountdown()
    {
        return mFrameCountdown;
    }

    public DmAddressing getAddressing()
    {
        return mAddressing;
    }

    @Override
    public int getTmSduStart()
    {
        return mMessageStart;
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        //Identifiers are provided by the carried message, which knows the call type
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        if(mAddressing.source() > 0)
        {
            DmAddressing.describe(sb, "SOURCE", mAddressing.source(), mAddressing.sourceType());
        }

        if(mAddressing.destination() > 0)
        {
            DmAddressing.describe(sb, "DESTINATION", mAddressing.destination(), mAddressing.destinationType());
        }

        if(mAddressing.encryptionState() != 0)
        {
            sb.append(" ENCRYPTED");
        }

        if(mFrameCountdown > 0)
        {
            sb.append(" COUNTDOWN:").append(mFrameCountdown);
        }
    }
}
