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

package io.github.dsheirer.module.decode.m17.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.m17.coding.M17CRC;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

/**
 * Packet assembled from packet frames: a protocol identifier, the content and a CRC
 */
public class Packet extends M17Message
{
    private static final int CRC_LENGTH = 2;
    private final LinkSetup mLinkSetup;
    private final int mProtocolIdentifier;
    private final byte[] mContent;

    /**
     * Constructs an instance
     * @param data of the packet including the CRC
     * @param linkSetup of the transmission, or null
     * @param timestamp of the final frame
     */
    public Packet(byte[] data, LinkSetup linkSetup, long timestamp)
    {
        super(new CorrectedBinaryMessage(data.length * 8), timestamp, M17CRC.check(data, data.length));
        mLinkSetup = linkSetup;

        for(int x = 0; x < data.length; x++)
        {
            getMessage().load(x * 8, 8, data[x] & 0xFF);
        }

        //The protocol identifier uses the UTF-8 bit layout, in 1 to 4 bytes
        int length = Math.max(0, data.length - CRC_LENGTH);
        int first = length > 0 ? data[0] & 0xFF : 0xFF;
        int identifierLength = first < 0x80 ? 1 : first >> 5 == 0x6 ? 2 : first >> 4 == 0xE ? 3 :
            first >> 3 == 0x1E ? 4 : 0;

        if(identifierLength == 0 || identifierLength > length)
        {
            mProtocolIdentifier = -1;
            mContent = Arrays.copyOf(data, length);
        }
        else
        {
            int identifier = identifierLength == 1 ? first : first & (0x7F >> identifierLength);

            for(int x = 1; x < identifierLength; x++)
            {
                identifier = (identifier << 6) | (data[x] & 0x3F);
            }

            mProtocolIdentifier = identifier;
            mContent = Arrays.copyOfRange(data, identifierLength, length);
        }
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.PACKET;
    }

    /**
     * Link setup of the transmission, or null
     */
    public LinkSetup getLinkSetup()
    {
        return mLinkSetup;
    }

    /**
     * Protocol identifier value of the packet, as transmitted
     */
    public int getProtocolIdentifier()
    {
        return mProtocolIdentifier;
    }

    public PacketProtocol getPacketProtocol()
    {
        return PacketProtocol.fromValue(mProtocolIdentifier);
    }

    /**
     * Content without the protocol identifier and CRC
     */
    public byte[] getContent()
    {
        return mContent;
    }

    /**
     * Message text of an SMS packet, or null for other protocols
     */
    public String getText()
    {
        if(getPacketProtocol() != PacketProtocol.SMS)
        {
            return null;
        }

        int length = 0;

        while(length < mContent.length && mContent[length] != 0)
        {
            length++;
        }

        return new String(mContent, 0, length, StandardCharsets.UTF_8);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mLinkSetup != null ? mLinkSetup.getIdentifiers() : super.getIdentifiers();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append("PACKET");

        if(mLinkSetup != null)
        {
            sb.append(" FM:").append(mLinkSetup.getSource()).append(" TO:").append(mLinkSetup.getDestination());
        }

        sb.append(" ").append(getPacketProtocol());

        if(getPacketProtocol() == PacketProtocol.UNKNOWN)
        {
            sb.append(" ").append(mProtocolIdentifier);
        }

        String text = isValid() ? getText() : null;
        sb.append(": ").append(text != null ? text : HexFormat.of().withUpperCase().formatHex(mContent));
        return sb.toString();
    }
}
