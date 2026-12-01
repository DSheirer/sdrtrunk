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

package io.github.dsheirer.module.decode.tetra.message.mm;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.List;

/**
 * Downlink MM D-LOCATION UPDATE PROCEEDING
 */
public class DLocationUpdateProceeding extends MmMessage
{
    private static final IntField SSI = IntField.range(4, 27);
    private static final IntField ADDRESS_EXTENSION = IntField.range(28, 51);

    public DLocationUpdateProceeding(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 52;
    }

    public int getSsiValue()
    {
        return getInt(SSI);
    }

    public int getAddressExtensionValue()
    {
        return getInt(ADDRESS_EXTENSION);
    }

    @Override
    public String getPduName()
    {
        return "D-LOCATION UPDATE PROCEEDING";
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);
        identifiers.add(new TetraRadioIdentifier(getSsiValue(), 0, 0, Role.TO));
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" SSI:").append(getSsiValue());
        sb.append(" ADDRESS EXTENSION:").append(getAddressExtensionValue() >> 14).append('.')
            .append(getAddressExtensionValue() & 0x3FFF);
        describeElements(sb);
    }
}
