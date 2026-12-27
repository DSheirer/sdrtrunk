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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.aprs.identifier.APRSCallsignIdentifier;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * AX.25 frame.  This class represents a frame that doesn't carry APRS, for example connected mode packet radio, and is
 * the base class for the APRS messages.
 *
 * The octets of the binary message are in most significant bit first order.  The control field follows the variable
 * length list of addresses, so its fields are relative to the control field.
 */
public class AX25Message extends Message
{
    private static final int MAXIMUM_ADDRESS_COUNT = 10;
    private static final int FCS_LENGTH = 16;

    //Control field, where the information and supervisory frame control field is one octet in modulo 8 operation
    private static final int NOT_INFORMATION_FRAME_FLAG = 7;
    private static final int UNNUMBERED_FRAME_FLAG = 6;
    private static final int POLL_FINAL_FLAG = 3;
    private static final IntField RECEIVE_SEQUENCE = IntField.length3(0);
    private static final IntField SEND_SEQUENCE = IntField.length3(4);
    private static final IntField SUPERVISORY_FUNCTION = IntField.length2(4);
    private static final FragmentedIntField UNNUMBERED_MODIFIER = FragmentedIntField.of(0, 1, 2, 4, 5);
    private static final int CONTROL_LENGTH = 8;

    //Protocol identifier, relative to the control field
    private static final IntField PROTOCOL_IDENTIFIER = IntField.length8(8);
    private static final int PROTOCOL_NO_LAYER_3 = 0xF0;

    private final BinaryMessage mMessage;
    private final boolean mValid;
    private final List<AX25Address> mAddresses = new ArrayList<>();
    private final int mControlOffset;
    private final InformationField mInformation;
    private List<Identifier> mIdentifiers;

    /**
     * Constructs an instance
     * @param message with the frame content, including the frame check sequence (FCS)
     * @param valid true if the frame passed the FCS
     * @param timestamp when the frame was received
     */
    public AX25Message(BinaryMessage message, boolean valid, long timestamp)
    {
        super(timestamp);
        mMessage = message;
        mValid = valid;
        int contentLength = message.size() - FCS_LENGTH;
        int offset = 0;

        while(mAddresses.size() < MAXIMUM_ADDRESS_COUNT && offset + AX25Address.LENGTH <= contentLength)
        {
            AX25Address address = new AX25Address(message, offset);
            mAddresses.add(address);
            offset += AX25Address.LENGTH;

            if(address.isLast())
            {
                break;
            }
        }

        mControlOffset = offset;
        int informationOffset = offset + CONTROL_LENGTH + (hasProtocolIdentifier() ? PROTOCOL_IDENTIFIER.width() : 0);
        mInformation = new InformationField(message, informationOffset,
            Math.max(0, (contentLength - informationOffset) / 8));
    }

    /**
     * Binary message, including the FCS.
     */
    public BinaryMessage getMessage()
    {
        return mMessage;
    }

    /**
     * Destination address.  APRS uses it to identify the sending software or device, or to encode a Mic-E position.
     */
    public AX25Address getDestination()
    {
        return mAddresses.get(0);
    }

    /**
     * Source station address
     */
    public AX25Address getSource()
    {
        return mAddresses.get(1);
    }

    /**
     * Repeater (digipeater path) addresses
     */
    public List<AX25Address> getRepeaters()
    {
        return Collections.unmodifiableList(mAddresses.subList(2, mAddresses.size()));
    }

    /**
     * Indicates if the frame was received from a repeater, instead of directly from the source station
     */
    public boolean isRepeated()
    {
        return getRepeaters().stream().anyMatch(AX25Address::isRepeated);
    }

    /**
     * Frame type from the control field
     */
    public AX25FrameType getFrameType()
    {
        if(!mMessage.get(mControlOffset + NOT_INFORMATION_FRAME_FLAG))
        {
            return AX25FrameType.INFORMATION;
        }

        return mMessage.get(mControlOffset + UNNUMBERED_FRAME_FLAG) ?
            AX25FrameType.fromUnnumbered(mMessage.getInt(UNNUMBERED_MODIFIER, mControlOffset)) :
            AX25FrameType.fromSupervisory(mMessage.getInt(SUPERVISORY_FUNCTION, mControlOffset));
    }

    /**
     * Poll (command) or final (response) flag
     */
    public boolean isPollFinal()
    {
        return mMessage.get(mControlOffset + POLL_FINAL_FLAG);
    }

    /**
     * Send sequence number N(S) of an information frame
     */
    public int getSendSequence()
    {
        return mMessage.getInt(SEND_SEQUENCE, mControlOffset);
    }

    /**
     * Receive sequence number N(R) of an information or supervisory frame
     */
    public int getReceiveSequence()
    {
        return mMessage.getInt(RECEIVE_SEQUENCE, mControlOffset);
    }

    /**
     * Indicates if the frame has a protocol identifier: information and unnumbered information frames.
     */
    public boolean hasProtocolIdentifier()
    {
        AX25FrameType type = getFrameType();
        return type == AX25FrameType.INFORMATION || type == AX25FrameType.UNNUMBERED_INFORMATION;
    }

    /**
     * Layer 3 protocol identifier
     */
    public int getProtocolIdentifier()
    {
        return mMessage.getInt(PROTOCOL_IDENTIFIER, mControlOffset);
    }

    /**
     * Indicates if this frame can carry APRS: an unnumbered information frame without a layer 3 protocol.
     */
    public boolean isAPRSFrame()
    {
        return getFrameType() == AX25FrameType.UNNUMBERED_INFORMATION &&
            getProtocolIdentifier() == PROTOCOL_NO_LAYER_3;
    }

    /**
     * Information field
     */
    public InformationField getInformation()
    {
        return mInformation;
    }

    /**
     * Message type
     */
    public APRSMessageType getMessageType()
    {
        return APRSMessageType.AX25;
    }

    /**
     * Description of the message content
     */
    public String getDetails()
    {
        StringBuilder sb = new StringBuilder();
        AX25FrameType type = getFrameType();
        sb.append(type);

        switch(type)
        {
            case INFORMATION -> sb.append(" N(S):").append(getSendSequence()).append(" N(R):").append(getReceiveSequence());
            case RECEIVE_READY, RECEIVE_NOT_READY, REJECT, SELECTIVE_REJECT ->
                sb.append(" N(R):").append(getReceiveSequence());
            default -> {}
        }

        if(isPollFinal())
        {
            sb.append(getDestination().isCommand() ? " POLL" : " FINAL");
        }

        if(hasProtocolIdentifier())
        {
            sb.append(" PID:").append(String.format("%02X", getProtocolIdentifier()));
        }

        if(mInformation.length() > 0)
        {
            sb.append(" ").append(mInformation.getText(0));
        }

        return sb.toString();
    }

    /**
     * Source, destination and repeaters in the customary monitor format, for example N0CALL-9>APRS,WIDE1-1*,WIDE2-1
     * where the asterisk indicates that the repeater repeated the frame.
     */
    public String getHeader()
    {
        StringBuilder sb = new StringBuilder();
        sb.append(getSource()).append(">").append(getDestination());

        for(AX25Address repeater : getRepeaters())
        {
            sb.append(",").append(repeater);

            if(repeater.isRepeated())
            {
                sb.append("*");
            }
        }

        return sb.toString();
    }

    /**
     * Station or object that is addressed by this message, or null.
     */
    protected String getAddressedTo()
    {
        return getDestination().toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        if(mIdentifiers == null)
        {
            List<Identifier> identifiers = new ArrayList<>();
            identifiers.add(APRSCallsignIdentifier.createFrom(getSource().toString()));
            String to = getAddressedTo();

            if(to != null && !to.isEmpty())
            {
                identifiers.add(APRSCallsignIdentifier.createTo(to));
            }

            mIdentifiers = Collections.unmodifiableList(identifiers);
        }

        return mIdentifiers;
    }

    @Override
    public boolean isValid()
    {
        return mValid;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.APRS;
    }

    @Override
    public String toString()
    {
        return (isValid() ? "" : "[FCS ERROR] ") + getHeader() + " " + getMessageType() + ": " + getDetails();
    }
}
