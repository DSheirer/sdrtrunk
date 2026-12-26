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

package io.github.dsheirer.module.decode.aprs.message;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Third party message: a message from another network that a gateway station transmits, for example from the internet.
 * The content is the message in the monitor format: }SOURCE&gt;DESTINATION,PATH,GATEWAY*:content
 */
public class ThirdParty extends APRSMessage
{
    private static final Pattern ADDRESS = Pattern.compile("([A-Za-z0-9]{1,6})(?:-(\\d|1[0-5]))?(\\*?)");
    private static final int MAXIMUM_REPEATER_COUNT = 8;
    private static final int UNNUMBERED_INFORMATION_NO_LAYER_3 = 0x03F0;
    private static final int FCS_LENGTH = 16;
    private final int mPayloadStart;
    private final AX25Message mThirdPartyMessage;

    /**
     * Constructs an instance
     */
    public ThirdParty(BinaryMessage message, boolean valid, long timestamp)
    {
        super(message, valid, timestamp);
        mPayloadStart = getInformation().indexOf(':', CONTENT_START) + 1;
        mThirdPartyMessage = mPayloadStart > 0 ? decode() : null;
    }

    /**
     * Decodes the content by creating the equivalent AX.25 frame.
     * @return message, or null if the source or the destination can't be the address of an AX.25 frame
     */
    private AX25Message decode()
    {
        String[] stations = getThirdPartyHeader().split(">", 2);

        if(stations.length < 2)
        {
            return null;
        }

        String[] path = stations[1].split(",");
        Matcher source = ADDRESS.matcher(stations[0]);
        Matcher destination = ADDRESS.matcher(path[0]);

        if(!source.matches() || !destination.matches())
        {
            return null;
        }

        List<Matcher> addresses = new ArrayList<>(List.of(destination, source));

        //The path can have internet servers with a name that doesn't fit an address.  Those are in the header text only.
        for(int x = 1; x < path.length && addresses.size() < MAXIMUM_REPEATER_COUNT + 2; x++)
        {
            Matcher repeater = ADDRESS.matcher(path[x]);

            if(repeater.matches())
            {
                addresses.add(repeater);
            }
        }

        int controlOffset = addresses.size() * AX25Address.LENGTH;
        int payloadOffset = controlOffset + 16;
        int payloadLength = getInformation().length() - mPayloadStart;

        if(payloadLength < 1)
        {
            return null;
        }

        BinaryMessage frame = new BinaryMessage(payloadOffset + payloadLength * 8 + FCS_LENGTH);

        for(int x = 0; x < addresses.size(); x++)
        {
            Matcher address = addresses.get(x);
            AX25Address.write(frame, x * AX25Address.LENGTH, address.group(1),
                address.group(2) != null ? Integer.parseInt(address.group(2)) : 0, !address.group(3).isEmpty(),
                x == addresses.size() - 1);
        }

        frame.setInt(UNNUMBERED_INFORMATION_NO_LAYER_3, IntField.length16(controlOffset));

        for(int x = 0; x < payloadLength; x++)
        {
            frame.setInt(getInformation().getOctet(mPayloadStart + x), IntField.length8(payloadOffset + x * 8));
        }

        return APRSMessageFactory.create(frame, isValid(), getTimestamp());
    }

    @Override
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.THIRD_PARTY;
    }

    /**
     * Source, destination and path of the third party message
     */
    public String getThirdPartyHeader()
    {
        return mPayloadStart > 0 ? getInformation().getText(CONTENT_START, mPayloadStart - 1) : "";
    }

    /**
     * Third party message, or null if it can't be decoded
     */
    public AX25Message getThirdPartyMessage()
    {
        return mThirdPartyMessage;
    }

    @Override
    public String getDetails()
    {
        return mThirdPartyMessage != null ? getThirdPartyHeader() + " " + mThirdPartyMessage.getMessageType() + ": " +
            mThirdPartyMessage.getDetails() : getInformation().getText(CONTENT_START);
    }
}
