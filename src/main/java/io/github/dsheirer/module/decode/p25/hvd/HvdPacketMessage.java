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

package io.github.dsheirer.module.decode.p25.hvd;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.ip.IPacket;
import io.github.dsheirer.module.decode.ip.PacketMessageFactory;
import io.github.dsheirer.module.decode.ip.ipv4.IPV4Packet;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.sndcp.ActivateTdsContextAccept;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.sndcp.SNDCPMessage;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.sndcp.SNDCPMessageFactory;
import io.github.dsheirer.module.decode.p25.phase1.message.pdu.packet.sndcp.SNDCPPacketHeader;
import io.github.dsheirer.module.decode.p25.reference.IPHeaderCompression;
import io.github.dsheirer.module.decode.p25.reference.PDUType;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * User data message to a radio, assembled from one or more fragments. The content is a P25 SNDCP message, that is either
 * an IP packet or the control of the radio's data context, such as the assignment of an IP address.
 */
public class HvdPacketMessage extends Message
{
    private static final int CRC_BITS = 16;
    private static final IntField CRC = IntField.length16(0);
    private static final int SNDCP_HEADER_BITS = 16;
    private static final int IP_MINIMUM_BITS = 160;
    private static final int IP_CHECKSUM_WORD_BITS = 16;

    private final Identifier mNAC;
    private final RadioIdentifier mRadio;
    private final int mMessageNumber;
    private final CorrectedBinaryMessage mContent;
    private final boolean mValid;
    private SNDCPPacketHeader mPacketHeader;
    private IPacket mPacket;
    private SNDCPMessage mSNDCPMessage;

    /**
     * Constructs an instance
     * @param timestamp of the last fragment
     * @param nac of the site
     * @param radio address
     * @param messageNumber from the fragments
     * @param data from the fragments, without the padding
     * @param hasCRC true if the data starts with a checksum of the remaining data
     */
    HvdPacketMessage(long timestamp, Identifier nac, int radio, int messageNumber, CorrectedBinaryMessage data,
                     boolean hasCRC)
    {
        super(timestamp);
        mNAC = nac;
        mRadio = APCO25RadioIdentifier.createTo(radio);
        mMessageNumber = messageNumber;
        mContent = hasCRC ? new CorrectedBinaryMessage(data.getSubMessage(CRC_BITS, data.size())) : data;

        boolean valid = !hasCRC || data.getInt(CRC) == getCRC(mContent);

        if(valid)
        {
            PDUType type = SNDCPMessage.getPDUType(mContent, true);

            if(type == PDUType.OUTBOUND_SNDCP_RF_CONFIRMED_DATA || type == PDUType.OUTBOUND_SNDCP_RF_UNCONFIRMED_DATA)
            {
                mPacketHeader = new SNDCPPacketHeader(mContent.getSubMessage(0, SNDCP_HEADER_BITS), true);
                CorrectedBinaryMessage packet =
                    new CorrectedBinaryMessage(mContent.getSubMessage(SNDCP_HEADER_BITS, mContent.size()));
                boolean compressed = mPacketHeader.getIPHeaderCompression() != IPHeaderCompression.NONE;
                valid = compressed || packet.size() >= IP_MINIMUM_BITS;

                if(valid)
                {
                    mPacket = PacketMessageFactory.create(mPacketHeader, packet, 0);

                    if(mPacket instanceof IPV4Packet ipv4)
                    {
                        valid = ipv4.getHeader().isValid() && ipv4.getHeader().getTotalLength() <= packet.size() &&
                            isHeaderChecksumValid(packet, ipv4.getHeader().getLength());
                    }
                }
            }
            else
            {
                mSNDCPMessage = SNDCPMessageFactory.create(mContent, true);
            }
        }

        mValid = valid;
    }

    /** Checksum with polynomial 0x1021, an initial value of 0, and an inverted result */
    static int getCRC(CorrectedBinaryMessage message)
    {
        int crc = 0;

        for(int x = 0; x < message.size(); x++)
        {
            boolean invert = (crc & 0x8000) != 0 ^ message.get(x);
            crc = crc << 1 & 0xFFFF ^ (invert ? 0x1021 : 0);
        }

        return crc ^ 0xFFFF;
    }

    private static boolean isHeaderChecksumValid(CorrectedBinaryMessage packet, int headerLength)
    {
        int sum = 0;

        for(int x = 0; x < headerLength; x += IP_CHECKSUM_WORD_BITS)
        {
            sum += packet.getInt(x, x + IP_CHECKSUM_WORD_BITS - 1);
        }

        while(sum > 0xFFFF)
        {
            sum = (sum & 0xFFFF) + (sum >> 16);
        }

        return sum == 0xFFFF;
    }

    /** Radio that the message is addressed to */
    public RadioIdentifier getRadio()
    {
        return mRadio;
    }

    /** Message number, from a sequence that is shared by all radios */
    public int getMessageNumber()
    {
        return mMessageNumber;
    }

    /** IP packet, or null if this isn't a valid packet message. */
    public IPacket getPacket()
    {
        return mValid ? mPacket : null;
    }

    /** Data context message, or null if this is a packet message. */
    public SNDCPMessage getSNDCPMessage()
    {
        return mSNDCPMessage;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("P25 HVD NAC:").append(mNAC);
        sb.append(" PACKET TO:").append(mRadio).append(" MESSAGE:").append(mMessageNumber);

        if(!mValid)
        {
            sb.append(" **CRC-FAILED** MSG:").append(mContent.toHexString());
        }
        else if(mSNDCPMessage != null)
        {
            sb.append(" SNDCP ").append(mSNDCPMessage).append(" MSG:").append(mContent.toHexString());
        }
        else
        {
            sb.append(" NSAPI:").append(mPacketHeader.getNSAPI()).append(" ").append(mPacket);
        }

        return sb.toString();
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.P25_HVD;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();
        identifiers.add(mNAC);
        identifiers.add(mRadio);

        if(getPacket() != null)
        {
            identifiers.addAll(getPacket().getIdentifiers());
        }
        else if(mSNDCPMessage instanceof ActivateTdsContextAccept accept)
        {
            identifiers.addAll(accept.getIdentifiers());
        }

        return Collections.unmodifiableList(identifiers);
    }
}
