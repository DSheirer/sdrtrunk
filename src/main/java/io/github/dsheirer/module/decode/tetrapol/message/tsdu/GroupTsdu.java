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

package io.github.dsheirer.module.decode.tetrapol.message.tsdu;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Base for group (open channel) TSDUs that start with the ACTIVATION_MODE (hook and type) and GROUP_ID information
 * elements in octets 1 and 2, followed by the COVERAGE_ID in octet 3.
 */
public abstract class GroupTsdu extends Tsdu
{
    private static final IntField ACTIVATION_HOOK = IntField.length2(8);
    private static final IntField ACTIVATION_TYPE = IntField.length2(10);
    private static final IntField GROUP_ID = IntField.length12(12);
    private static final IntField COVERAGE_ID = IntField.length8(24);
    private TetrapolTalkgroupIdentifier mTalkgroup;

    protected GroupTsdu(CorrectedBinaryMessage message, long timestamp, int linkAddress,
                        TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    /**
     * Activation mode hook: open, internal, broadcast or external.
     */
    public int getActivationHook()
    {
        return getIntSafe(ACTIVATION_HOOK);
    }

    /**
     * Activation mode type: without tone, with tone or ring.
     */
    public int getActivationType()
    {
        return getIntSafe(ACTIVATION_TYPE);
    }

    /**
     * Group identity (12 bits)
     */
    public int getGroupId()
    {
        return getIntSafe(GROUP_ID);
    }

    /**
     * Group talkgroup identifier
     */
    public TetrapolTalkgroupIdentifier getTalkgroup()
    {
        if(mTalkgroup == null)
        {
            mTalkgroup = TetrapolTalkgroupIdentifier.createTo(getGroupId());
        }

        return mTalkgroup;
    }

    /**
     * Coverage identifier
     */
    public int getCoverageId()
    {
        return getIntSafe(COVERAGE_ID);
    }

    /**
     * Creates a string builder with the TSDU type, group and activation mode.
     */
    protected StringBuilder getGroupBuilder()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" GROUP:").append(getGroupId());
        sb.append(" ").append(KeyReference.formatHook(getActivationHook()));
        sb.append(" ").append(KeyReference.formatActivationType(getActivationType()));

        if(hasOctets(4))
        {
            sb.append(" COVERAGE:").append(getCoverageId());
        }

        return sb;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();
        identifiers.add(getTalkgroup());
        return identifiers;
    }
}
