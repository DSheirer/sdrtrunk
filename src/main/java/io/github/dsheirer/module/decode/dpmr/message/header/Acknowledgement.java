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

package io.github.dsheirer.module.decode.dpmr.message.header;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * T_ACK (traffic channel) and B_ACK (beacon channel) acknowledgement (MT = 3, clause 5.2.4).  The acknowledgement type
 * is the MI_TYPE and the reason is the MI_DET (clause 5.5.25).  The called party is the originator of the message that
 * is acknowledged and the calling party is the sender of the acknowledgement.
 */
public class Acknowledgement extends HeaderMessage
{
    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     */
    public Acknowledgement(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode)
    {
        super(message, timestamp, valid, channelCode);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.ACKNOWLEDGEMENT;
    }

    /**
     * Acknowledgement type (MI_TYPE)
     */
    public String getAcknowledgementType()
    {
        return switch(getMessageInformationType())
        {
            case 0 -> getBeaconAcknowledgementType();
            case 1 -> "ACK";
            case 2 -> "NACK RESEND";
            case 3 -> "NACK DENIED";
            case 4 -> "B_ACK POWERSAVE";
            default -> "RESERVED";
        };
    }

    /**
     * Indicates if this is a positive acknowledgement.
     */
    public boolean isPositive()
    {
        int type = getMessageInformationType();
        int reason = getMessageDetail();
        return type == 1 || type == 4 || (type == 0 && ((reason >= 0x70 && reason <= 0x75) || reason >= 0x80));
    }

    /**
     * Beacon acknowledgement type (B_ACK, B_NACK, B_QACK or B_WACK) from the reason value range.
     */
    private String getBeaconAcknowledgementType()
    {
        int reason = getMessageDetail();

        if(reason >= 0x50 && reason < 0x70)
        {
            return "B_NACK";
        }
        else if(reason >= 0x80 && reason < 0xC0)
        {
            return "B_QACK";
        }
        else if(reason >= 0xC0)
        {
            return "B_WACK";
        }

        return "B_ACK";
    }

    /**
     * Reason (clause 5.5.25), or null when not specified.
     */
    public String getReason()
    {
        int reason = getMessageDetail();

        if(getMessageInformationType() == 4)
        {
            return "RESPONSE INFO:" + (reason & 0x7F);
        }

        return switch(reason)
        {
            case 0x00 -> null;
            case 0x21 -> "SERVICE NOT SUPPORTED";
            case 0x22 -> "USER REFUSED PERMANENTLY";
            case 0x23 -> "USER REFUSED TEMPORARILY";
            case 0x24 -> "SYSTEM REFUSED TRANSIENT";
            case 0x25 -> "CALLED PARTY NOT IN CONTACT";
            case 0x31, 0x32, 0x33 -> "CUSTOM REFUSED";
            case 0x3C -> "MS DOES NOT SUPPORT SERVICE";
            case 0x44, 0x45, 0x46, 0x47 -> "MESSAGE ACCEPTED";
            case 0x51 -> "NETWORK DOES NOT SUPPORT SERVICE";
            case 0x52 -> "USER REFUSED PERMANENTLY";
            case 0x53 -> "USER REFUSED TEMPORARILY";
            case 0x54 -> "SYSTEM REFUSED TRANSIENT";
            case 0x55 -> "CALLED PARTY NOT IN CONTACT/NOT REGISTERED";
            case 0x56 -> "CALLED PARTY NOT IN CONTACT/REGISTERED";
            case 0x57 -> "CALLED PARTY DIVERTED";
            case 0x58 -> "SYSTEM BUSY";
            case 0x59 -> "SYSTEM NOT READY";
            case 0x5A -> "CALL CANCEL REFUSED";
            case 0x5B -> "REGISTRATION REFUSED";
            case 0x5C -> "REGISTRATION DENIED";
            case 0x5D -> "IP CONNECTION FAILED";
            case 0x5E -> "CALLED PARTY BUSY/NOT QUEUED";
            case 0x60 -> "RECIPIENT REFUSED";
            case 0x61 -> "CUSTOM REFUSED";
            case 0x6C -> "MS DOES NOT SUPPORT SERVICE";
            case 0x6D -> "LINE NOT SUPPORTED";
            case 0x6E -> "CALL STACK FULL";
            case 0x6F -> "EQUIPMENT BUSY";
            case 0x70 -> "MESSAGE ACCEPTED";
            case 0x71 -> "STORE AND FORWARD";
            case 0x72 -> "REGISTRATION ACCEPTED";
            case 0x73 -> "CALL BACK";
            case 0x74 -> "MS ACCEPTED";
            case 0x75 -> "MS WILL CALL BACK";
            case 0x80 -> "QUEUED FOR CHANNEL";
            case 0x81 -> "QUEUED FOR BUSY PARTY";
            case 0xC0 -> "WAIT";
            default -> "REASON " + reason;
        };
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getHeaderBuilder();
        sb.append(" ").append(getAcknowledgementType());
        String reason = getReason();

        if(reason != null)
        {
            sb.append(" REASON:").append(reason);
        }

        return sb.toString();
    }
}
