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

package io.github.dsheirer.module.decode.tetra.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;

/**
 * Layer 3 PDU that the decoder doesn't recognize: a reserved or proprietary protocol discriminator, or a PDU type (and
 * PDU subtype) that isn't one of the decoder's PDUs.  Its content isn't parsed.  It's reported so that unknown PDUs can
 * be counted, e.g. by the survey's opcode inventory.
 */
public class TetraUnknownPdu extends TetraMessage
{
    private final int mProtocolDiscriminator;
    private final boolean mUplink;
    private final int mPduType;
    private final int mPduSubtype;

    /**
     * Constructs an instance
     * @param message of the PDU, after the protocol discriminator
     * @param context of reception
     * @param protocolDiscriminator of the PDU
     * @param uplink true for a PDU sent by a mobile
     * @param pduType of the PDU, or -1 when the protocol discriminator isn't one that the decoder knows
     * @param pduSubtype of the PDU, or -1 when the PDU type has no subtype
     */
    public TetraUnknownPdu(CorrectedBinaryMessage message, TetraContext context, int protocolDiscriminator,
                           boolean uplink, int pduType, int pduSubtype)
    {
        super(message, context);
        mProtocolDiscriminator = protocolDiscriminator;
        mUplink = uplink;
        mPduType = pduType;
        mPduSubtype = pduSubtype;
    }

    public int getProtocolDiscriminator()
    {
        return mProtocolDiscriminator;
    }

    /**
     * Name of the protocol, e.g. CMCE, or PROTOCOL n for a reserved protocol discriminator
     */
    public String getProtocolName()
    {
        return switch(mProtocolDiscriminator)
        {
            case TetraMessageFactory.PROTOCOL_MM -> "MM";
            case TetraMessageFactory.PROTOCOL_CMCE -> "CMCE";
            case TetraMessageFactory.PROTOCOL_SNDCP -> "SNDCP";
            case TetraMessageFactory.PROTOCOL_MLE -> "MLE";
            case 6 -> "TETRA MANAGEMENT";
            case 7 -> "TEST";
            default -> "PROTOCOL " + mProtocolDiscriminator;
        };
    }

    public boolean isUplink()
    {
        return mUplink;
    }

    /**
     * PDU type, or -1 when the protocol discriminator isn't one that the decoder knows
     */
    public int getPduType()
    {
        return mPduType;
    }

    /**
     * PDU subtype, or -1 when the PDU type has no subtype
     */
    public int getPduSubtype()
    {
        return mPduSubtype;
    }

    @Override
    public String getPduName()
    {
        StringBuilder sb = new StringBuilder("UNKNOWN ").append(getProtocolName());

        if(mPduType >= 0)
        {
            sb.append(mUplink ? " U" : " D").append(" PDU TYPE ").append(mPduType);
        }

        if(mPduSubtype >= 0)
        {
            sb.append(" SUBTYPE ").append(mPduSubtype);
        }

        return sb.toString();
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" DATA:").append(toHex(0, length()));
    }
}
