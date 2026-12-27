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

package io.github.dsheirer.module.decode.tetrapol.message.link;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.tetrapol.identifier.TetrapolRadioIdentifier;
import io.github.dsheirer.module.decode.tetrapol.message.AddressField;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessageType;
import java.util.ArrayList;
import java.util.List;

/**
 * Circuit data channel signalling (LSDU CD) carried in a UI_CD frame on a traffic channel (PAS 0001-3-4 6.4).  The
 * TP_ADDRESS operation identifies the talking party.
 */
public class CircuitDataSignalling extends HdlcFrame
{
    private static final IntField CODOP = IntField.length8(INFORMATION_OFFSET);
    private static final IntField MODIFIER_NUMBER = IntField.length4(INFORMATION_OFFSET + 8);
    private static final IntField SIGNATURE = IntField.length4(INFORMATION_OFFSET + 12);
    private static final int TP_ADDRESS_OFFSET = INFORMATION_OFFSET + 16;
    private static final IntField TRANSMIT_PRIORITY = IntField.length4(INFORMATION_OFFSET + 8);
    private static final IntField LISTEN_MODE = IntField.length4(INFORMATION_OFFSET + 12);
    public static final int TP_ADDRESS = 0x01;
    public static final int TP_ALIAS = 0x02;
    public static final int AMBIENCE_LISTENING = 0x03;
    public static final int TP_ADDRESS_CHIF = 0x04;
    public static final int TP_ADDRESS_INHIB = 0x05;
    public static final int TP_ADDRESS_CHIF_INHIB = 0x06;
    private TetrapolRadioIdentifier mTalkingParty;
    private boolean mParsed;

    /**
     * Constructs an instance
     */
    public CircuitDataSignalling(CorrectedBinaryMessage message, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
    }

    /**
     * LSDU CD operation code
     */
    public int getCodop()
    {
        return getMessage().getInt(CODOP);
    }

    /**
     * Operation description
     */
    public String getOperation()
    {
        return switch(getCodop())
        {
            case TP_ADDRESS -> "TALKING PARTY ADDRESS";
            case TP_ALIAS -> "TALKING PARTY ALIAS";
            case AMBIENCE_LISTENING -> "AMBIENCE LISTENING";
            case TP_ADDRESS_CHIF -> "TALKING PARTY ADDRESS CHIF";
            case TP_ADDRESS_INHIB -> "TALKING PARTY ADDRESS INHIB";
            case TP_ADDRESS_CHIF_INHIB -> "TALKING PARTY ADDRESS CHIF INHIB";
            default -> "CODOP " + String.format("%02X", getCodop());
        };
    }

    /**
     * Indicates if the operation carries a talking party address.
     */
    public boolean hasTalkingPartyAddress()
    {
        int codop = getCodop();
        return codop == TP_ADDRESS || codop == TP_ADDRESS_CHIF || codop == TP_ADDRESS_INHIB ||
            codop == TP_ADDRESS_CHIF_INHIB;
    }

    /**
     * Talking party radio identifier, or null.
     */
    public TetrapolRadioIdentifier getTalkingParty()
    {
        if(!mParsed)
        {
            mParsed = true;

            if(hasTalkingPartyAddress())
            {
                mTalkingParty = AddressField.getRadio(getMessage(), TP_ADDRESS_OFFSET, true);
            }
        }

        return mTalkingParty;
    }

    @Override
    public TetrapolMessageType getMessageType()
    {
        return TetrapolMessageType.CIRCUIT_DATA_SIGNALLING;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(getOperation());

        if(hasTalkingPartyAddress())
        {
            sb.append(" ").append(AddressField.format(getMessage(), TP_ADDRESS_OFFSET));
            sb.append(" MODIFIER:").append(getMessage().getInt(MODIFIER_NUMBER));
            sb.append(" SIGNATURE:").append(getMessage().getInt(SIGNATURE));
        }
        else if(getCodop() == AMBIENCE_LISTENING)
        {
            sb.append(" PRIORITY:").append(getMessage().getInt(TRANSMIT_PRIORITY));
            sb.append(" LISTEN MODE:").append(getMessage().getInt(LISTEN_MODE));
            sb.append(" CALLED:").append(AddressField.format(getMessage(), INFORMATION_OFFSET + 16));
        }
        else
        {
            sb.append(" DATA:").append(toHex(4, 3 + getInformationLength()));
        }

        sb.append(" ADDR:").append(getAddressDescription());
        return sb.toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(getTalkingParty() != null)
        {
            identifiers.add(getTalkingParty());
        }

        return identifiers;
    }
}
