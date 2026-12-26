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


package io.github.dsheirer.module.decode.tetra.message.sds.lip;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;

/**
 * Location information protocol (LIP) message carried in SDS type 4 with protocol identifier 0x0A (ETSI TS 100
 * 392-18-1).  The LIP PDU follows the 8-bit protocol identifier without an SDS-TL header.
 */
public abstract class LipMessage extends SdsMessage
{
    protected static final int PDU_START = 8;
    private static final int LIP_PROTOCOL_IDENTIFIER = 0x0A;
    private static final IntField PDU_TYPE = IntField.range(8, 9);
    private static final IntField PDU_TYPE_EXTENSION = IntField.range(10, 13);

    /**
     * Short location report length including the protocol identifier: 8 + 76 bits
     */
    private static final int SHORT_LOCATION_REPORT_LENGTH = 84;

    /**
     * Minimum long PDU length: protocol identifier, PDU type and PDU type extension
     */
    private static final int LONG_PDU_MINIMUM_LENGTH = 14;

    protected LipMessage(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    /**
     * Creates a LIP message
     * @param data SDS type 4 user defined data starting with the protocol identifier
     * @param context of the carrying PDU
     * @return message or null if the data is too short for a LIP PDU
     */
    public static LipMessage create(CorrectedBinaryMessage data, TetraContext context)
    {
        int pduType = data.size() >= PDU_START + 2 ? data.getInt(PDU_TYPE) : -1;

        if(pduType == 0 && data.size() >= SHORT_LOCATION_REPORT_LENGTH)
        {
            return new LipShortLocationReport(data, context);
        }
        else if(pduType == 1 && data.size() >= LONG_PDU_MINIMUM_LENGTH)
        {
            if(LipPduTypeExtension.fromValue(data.getInt(PDU_TYPE_EXTENSION)) ==
                LipPduTypeExtension.LONG_LOCATION_REPORT)
            {
                return new LipLongLocationReport(data, context);
            }

            return new LipControlMessage(data, context);
        }

        return null;
    }

    /**
     * Creates a LIP location report from the payload of a packet (ie a UDP datagram), with or without the LIP protocol
     * identifier in front.  No port or protocol is assigned to LIP over packet data, so the payload is only accepted
     * when it is exactly one location report: a short location report of 10 octets (76 bits and fill), or a long
     * location report that parses to within the last octet of the payload and has a position.
     * @return report or null
     */
    public static LipLocationReport fromPacket(CorrectedBinaryMessage payload, TetraContext context)
    {
        LipLocationReport report = fromPacket(payload, context, true);
        return report != null ? report : fromPacket(payload, context, false);
    }

    private static LipLocationReport fromPacket(CorrectedBinaryMessage payload, TetraContext context,
                                                boolean withIdentifier)
    {
        int start = withIdentifier ? 8 : 0;

        if(payload.size() < start + 16 || payload.size() % 8 != 0 ||
            (withIdentifier && payload.getInt(0, 7) != LIP_PROTOCOL_IDENTIFIER))
        {
            return null;
        }

        //The message classes expect the protocol identifier in front
        CorrectedBinaryMessage data = new CorrectedBinaryMessage(PDU_START + payload.size() - start);

        for(int x = payload.nextSetBit(start); x >= 0 && x < payload.size(); x = payload.nextSetBit(x + 1))
        {
            data.set(PDU_START + x - start);
        }

        LipMessage message = create(data, context);

        if(message instanceof LipShortLocationReport report && data.size() == SHORT_LOCATION_REPORT_LENGTH + 4)
        {
            return report;
        }
        else if(message instanceof LipLongLocationReport report && !report.isTruncated() && report.hasPosition() &&
            data.size() - report.getParsedLength() < 8)
        {
            return report;
        }

        return null;
    }

    /**
     * PDU type: 0 short location report, 1 PDU with extension, 2 and 3 reserved
     */
    public int getPduType()
    {
        return getInt(PDU_TYPE);
    }

    /**
     * PDU type extension for a PDU type 1
     */
    public LipPduTypeExtension getPduTypeExtension()
    {
        return LipPduTypeExtension.fromValue(getInt(PDU_TYPE_EXTENSION));
    }
}
