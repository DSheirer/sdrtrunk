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
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * D_ADDITIONAL_PARTICIPANTS: additional participants of a call: coverage identifier followed by up to three addresses.
 */
public class AdditionalParticipants extends Tsdu
{
    private static final IntField COVERAGE_ID = IntField.length8(8);
    private static final int FIRST_ADDRESS = 16;
    private static final int MAX_ADDRESSES = 3;

    /**
     * Constructs an instance
     */
    public AdditionalParticipants(CorrectedBinaryMessage message, long timestamp, int linkAddress, TetrapolLogicalChannel channel)
    {
        super(message, timestamp, linkAddress, channel);
    }

    public int getCoverageId()
    {
        return getIntSafe(COVERAGE_ID);
    }

    /**
     * Bit offsets of the participant addresses contained in the message
     */
    private List<Integer> getAddressOffsets()
    {
        List<Integer> offsets = new ArrayList<>();
        int offset = FIRST_ADDRESS;

        while(offsets.size() < MAX_ADDRESSES && offset + 8 <= getMessage().size())
        {
            offsets.add(offset);
            offset += AddressField.getLength(getMessage(), offset);
        }

        return offsets;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getTsduBuilder();
        sb.append(" COVERAGE:").append(getCoverageId()).append(" PARTICIPANTS:");

        for(int offset : getAddressOffsets())
        {
            sb.append(" ").append(AddressField.format(getMessage(), offset));
        }

        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        for(int offset : getAddressOffsets())
        {
            TetrapolRadioIdentifier radio = AddressField.getRadio(getMessage(), offset, false);

            if(radio != null)
            {
                identifiers.add(radio);
            }
        }

        return identifiers;
    }
}
