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
package io.github.dsheirer.module.decode.opensky;

import io.github.dsheirer.module.decode.opensky.message.OpenSkyBroadcast;
import io.github.dsheirer.module.decode.opensky.message.OpenSkyLinkMessage;
import io.github.dsheirer.module.decode.opensky.message.OpenSkyLinkMessageFactory;
import java.util.Arrays;

/**
 * Data link frame from the HDLC stream of the control packets.  The format matches the CDPD mobile data link protocol
 * (LAPD style): an extended address with the unit's temporary equipment identifier (TEI), a control field, and
 * information.  There is no frame check sequence, since the packets are protected by the Reed-Solomon code.
 */
public final class OpenSkyLinkFrame
{
    /** Broadcast TEI */
    public static final int BROADCAST = 0;
    private static final int MAX_ADDRESS_OCTETS = 4;

    /** Frame types */
    public enum Type
    {
        I(true), RR(false), RNR(false), REJ(false), SREJ(true), SABME(false), DM(false), UI(true), DISC(false),
        UA(false), FRMR(true), XID(true), TEST(true);

        private final boolean mInformation;

        Type(boolean information)
        {
            mInformation = information;
        }
    }

    private final int mTei;
    private final boolean mCommandResponse;
    private final Type mType;
    private final boolean mPollFinal;
    private final int mSendSequence;
    private final int mReceiveSequence;
    private final byte[] mInformation;
    private final OpenSkyLinkMessage mMessage;

    private OpenSkyLinkFrame(int tei, boolean commandResponse, Type type, boolean pollFinal, int sendSequence,
                             int receiveSequence, byte[] information)
    {
        mTei = tei;
        mCommandResponse = commandResponse;
        mType = type;
        mPollFinal = pollFinal;
        mSendSequence = sendSequence;
        mReceiveSequence = receiveSequence;
        mInformation = information;
        mMessage = information.length == 0 ? null :
            OpenSkyLinkMessageFactory.create(information, type == Type.UI && tei == BROADCAST);
    }

    /**
     * Parses a frame.
     * @param data between the flags, without the stuffed bits
     * @return frame, or null if the address or control field isn't valid
     */
    static OpenSkyLinkFrame parse(byte[] data)
    {
        int offset = 0;
        int tei = 0;
        boolean last = false;

        //The low bit of the last address octet is set.  The first octet also has the command/response bit.
        while(!last)
        {
            if(offset == data.length || offset == MAX_ADDRESS_OCTETS)
            {
                return null;
            }

            int octet = data[offset] & 0xFF;
            tei = offset == 0 ? octet >>> 2 : tei << 7 | octet >>> 1;
            last = (octet & 1) == 1;
            offset++;
        }

        if(offset == data.length)
        {
            return null;
        }

        int control = data[offset++] & 0xFF;
        Type type;
        boolean pollFinal;
        int send = -1;
        int receive = -1;

        if((control & 3) == 3)
        {
            type = switch(control & 0xEF)
            {
                case 0x6F -> Type.SABME;
                case 0x0F -> Type.DM;
                case 0x03 -> Type.UI;
                case 0x43 -> Type.DISC;
                case 0x63 -> Type.UA;
                case 0x87 -> Type.FRMR;
                case 0xAF -> Type.XID;
                case 0xE3 -> Type.TEST;
                default -> null;
            };
            pollFinal = (control & 0x10) != 0;
        }
        else
        {
            if(offset == data.length)
            {
                return null;
            }

            int second = data[offset++] & 0xFF;
            pollFinal = (second & 1) == 1;
            receive = second >>> 1;

            if((control & 1) == 0)
            {
                type = Type.I;
                send = control >>> 1;
            }
            else
            {
                type = switch(control)
                {
                    case 0x01 -> Type.RR;
                    case 0x05 -> Type.RNR;
                    case 0x09 -> Type.REJ;
                    case 0x0D -> Type.SREJ;
                    default -> null;
                };
            }
        }

        if(type == null || (offset < data.length && !type.mInformation))
        {
            return null;
        }

        return new OpenSkyLinkFrame(tei, (data[0] & 2) != 0, type, pollFinal, send, receive,
            Arrays.copyOfRange(data, offset, data.length));
    }

    /** Temporary equipment identifier, or zero for a broadcast. */
    public int getTei()
    {
        return mTei;
    }

    /** Command/response bit.  Observed set for DISC, SABME and I frames, and clear for RR and UA frames. */
    public boolean isCommandResponse()
    {
        return mCommandResponse;
    }

    public Type getType()
    {
        return mType;
    }

    public boolean isPollFinal()
    {
        return mPollFinal;
    }

    /** Send sequence number of an I frame, otherwise -1. */
    public int getSendSequence()
    {
        return mSendSequence;
    }

    /** Receive sequence number of an I or supervisory frame, otherwise -1. */
    public int getReceiveSequence()
    {
        return mReceiveSequence;
    }

    public byte[] getInformation()
    {
        return mInformation.clone();
    }

    /** Message in the information field, or null if the frame has no information. */
    public OpenSkyLinkMessage getMessage()
    {
        return mMessage;
    }

    @Override
    public String toString()
    {
        if(mMessage instanceof OpenSkyBroadcast)
        {
            return mMessage.toString();
        }

        StringBuilder sb = new StringBuilder("LINK TEI:").append(mTei).append(' ').append(mType);

        if(mSendSequence >= 0)
        {
            sb.append(" NS:").append(mSendSequence);
        }

        if(mReceiveSequence >= 0)
        {
            sb.append(" NR:").append(mReceiveSequence);
        }

        if(mPollFinal)
        {
            sb.append(" P/F");
        }

        if(mMessage != null)
        {
            sb.append(' ').append(mMessage);
        }

        return sb.toString();
    }
}
