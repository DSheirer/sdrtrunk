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

package io.github.dsheirer.module.decode.tetra.message.cmce;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.TransmissionGrant;
import java.util.List;

/**
 * Fields common to the D-TX GRANTED and D-TX INTERRUPT PDUs
 */
public abstract class TransmissionControlMessage extends CmceMessage
{
    private static final IntField TRANSMISSION_GRANT = IntField.range(19, 20);
    private static final int TRANSMISSION_REQUEST_NOT_PERMITTED = 21;
    private static final int END_TO_END_ENCRYPTED = 22;
    private static final int OPTIONAL_START = 24;

    //Type 2 elements, relative to their start
    private static final IntField NOTIFICATION_INDICATOR = IntField.range(0, 5);
    private static final IntField TRANSMITTING_PARTY_TYPE_IDENTIFIER = IntField.range(0, 1);
    private static final IntField[] TYPE_2_FIELDS = {NOTIFICATION_INDICATOR, TRANSMITTING_PARTY_TYPE_IDENTIFIER};
    //Conditional elements following the transmitting party type identifier, relative to its start
    private static final IntField TRANSMITTING_PARTY_SSI = IntField.range(2, 25);
    private static final IntField TRANSMITTING_PARTY_MCC = IntField.range(26, 35);
    private static final IntField TRANSMITTING_PARTY_MNC = IntField.range(36, 49);

    protected TransmissionControlMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return OPTIONAL_START;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    @Override
    protected int getType2Width(int index, int offset)
    {
        if(TYPE_2_FIELDS[index] == TRANSMITTING_PARTY_TYPE_IDENTIFIER)
        {
            int type = getInt(TRANSMITTING_PARTY_TYPE_IDENTIFIER, offset);
            return 2 + (type == 1 || type == 2 ? 24 : 0) + (type == 2 ? 24 : 0);
        }

        return super.getType2Width(index, offset);
    }

    public TransmissionGrant getTransmissionGrant()
    {
        return TransmissionGrant.fromValue(getInt(TRANSMISSION_GRANT));
    }

    public boolean isTransmissionRequestNotPermitted()
    {
        return getMessage().get(TRANSMISSION_REQUEST_NOT_PERMITTED);
    }

    public boolean isEndToEndEncrypted()
    {
        return getMessage().get(END_TO_END_ENCRYPTED);
    }

    /**
     * Transmitting radio, or null
     */
    public TetraRadioIdentifier getTransmittingRadio()
    {
        int type = optional(TRANSMITTING_PARTY_TYPE_IDENTIFIER);

        if(type != 1 && type != 2)
        {
            return null;
        }

        int offset = offset(TRANSMITTING_PARTY_TYPE_IDENTIFIER);
        int mcc = type == 2 ? getInt(TRANSMITTING_PARTY_MCC, offset) : 0;
        int mnc = type == 2 ? getInt(TRANSMITTING_PARTY_MNC, offset) : 0;
        return new TetraRadioIdentifier(getInt(TRANSMITTING_PARTY_SSI, offset), mcc, mnc, Role.FROM);
    }

    @Override
    protected void addIdentifiers(List<Identifier> identifiers)
    {
        super.addIdentifiers(identifiers);
        TetraRadioIdentifier transmitting = getTransmittingRadio();

        if(transmitting != null)
        {
            identifiers.add(transmitting);
        }
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" TRANSMISSION:").append(getTransmissionGrant());

        if(isEndToEndEncrypted())
        {
            sb.append(" E2E ENCRYPTED");
        }

        TetraRadioIdentifier transmitting = getTransmittingRadio();

        if(transmitting != null)
        {
            sb.append(" FROM:").append(transmitting);
        }

        describeElements(sb);
    }
}
