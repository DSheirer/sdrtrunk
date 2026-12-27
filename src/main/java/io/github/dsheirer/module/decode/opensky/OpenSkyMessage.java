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

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.opensky.message.OpenSkyLinkMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import java.util.Objects;

/**
 * One OpenSky slot, in transmission order.  The message shows the decoded slot header (see OpenSkyHeader), the content
 * after the sync in hexadecimal, and the call header, voice packet or link frames of the packet that ends in the slot.
 * See OpenSkySlot for the structure and bit convention.
 */
public class OpenSkyMessage extends Message
{
    private static final String HEX = "0123456789ABCDEF";
    /** First symbol of the content shown in hexadecimal: the symbol that follows the fixed sync symbols. */
    public static final int CONTENT_START = 14;
    /** Timeslots that calls are sent in */
    public static final int TIMESLOTS = 4;
    private final int[] mLevels;
    private final int mSyncErrors;
    private final boolean mPredicted;
    private OpenSkyHeader mHeader;
    private final OpenSkyPacketCode.Result mPacket;
    private final OpenSkyCallHeader mCallHeader;
    private final OpenSkyVoicePacket mVoicePacket;
    private final List<OpenSkyLinkFrame> mLinkFrames;
    private final int mPacketTimeslot;

    /**
     * Constructs an instance
     * @param timestamp of the end of the slot
     * @param levels of the 280 slot symbols, 0 to 3
     * @param syncErrors fixed sync symbols that don't match
     * @param predicted true if the slot starts where the previous slot ended, without a sync
     */
    public OpenSkyMessage(long timestamp, int[] levels, int syncErrors, boolean predicted)
    {
        this(timestamp, levels, syncErrors, predicted, null, null, 0);
    }

    OpenSkyMessage(long timestamp, int[] levels, int syncErrors, boolean predicted, OpenSkyMessage previous,
                   OpenSkyControlFramer control, int packetTimeslot)
    {
        super(timestamp);

        if(levels.length != OpenSkySlot.LENGTH)
        {
            throw new IllegalArgumentException("OpenSky slot needs " + OpenSkySlot.LENGTH + " symbols");
        }

        mLevels = levels.clone();
        mSyncErrors = syncErrors;
        mPredicted = predicted;
        mPacketTimeslot = packetTimeslot;
        //The previous message isn't kept, to avoid retaining a chain of messages.
        mPacket = previous == null ? null : OpenSkyPacketCode.decode(previous.mLevels, mLevels);
        mCallHeader = OpenSkyCallHeader.parse(mPacket);
        mVoicePacket = OpenSkyVoicePacket.parse(mPacket);
        mLinkFrames = control == null ? List.of() : control.receive(mPacket);
    }

    /** Messages in the link frames whose closing flag arrived in this slot. */
    public List<OpenSkyLinkMessage> getLinkMessages()
    {
        return mLinkFrames.stream().map(OpenSkyLinkFrame::getMessage).filter(Objects::nonNull).toList();
    }

    /** Link frames, including the site broadcasts, whose closing flag arrived in this slot. */
    public List<OpenSkyLinkFrame> getLinkFrames()
    {
        return mLinkFrames;
    }

    /** Call header in the packet that ends in this slot, or null. */
    public OpenSkyCallHeader getCallHeader()
    {
        return mCallHeader;
    }

    /** Voice in the packet that ends in this slot, or null. */
    public OpenSkyVoicePacket getVoicePacket()
    {
        return mVoicePacket;
    }

    /**
     * Timeslot of the packet that ends in this slot, 0 to 3.  The numbers are consistent while isContiguous(), but the
     * system's own numbering isn't known, so they can change after a loss of sync.
     */
    public int getPacketTimeslot()
    {
        return mPacketTimeslot;
    }

    /** Timeslot of the packet that ends in this slot, 1 to 4.  See getPacketTimeslot(). */
    @Override
    public int getTimeslot()
    {
        return mPacketTimeslot + 1;
    }

    /** Indicates that this slot directly follows the previous message's slot, so that it completes a packet. */
    public boolean isContiguous()
    {
        return mPacket != null;
    }

    /**
     * Packet ending in this slot. Returns null without a contiguous previous slot.
     * Check valid() and informationBits() before reading the payload. Predicted slots can participate in a packet.
     */
    public OpenSkyPacketCode.Result decodePacket()
    {
        return mPacket;
    }

    /** Checks the shortened header code including symbols 77 and 78 independently of getHeader(). */
    public OpenSkyPacketCode.Header decodePacketHeader()
    {
        return OpenSkyPacketCode.decodeHeader(mLevels);
    }

    /**
     * Slot type, from the symbol that alternates from slot to slot.
     * @return A, B, or ? if the symbol has an unexpected value
     */
    public char getSlotType()
    {
        return switch(mLevels[OpenSkySlot.TYPE])
        {
            case 0 -> 'A';
            case 3 -> 'B';
            default -> '?';
        };
    }

    /**
     * Level of a slot symbol.
     * @param position in the slot, 0 to 279
     * @return level 0 to 3, from lowest to highest frequency
     */
    public int getLevel(int position)
    {
        return mLevels[position];
    }

    /** Fixed sync symbols, of 16, that don't match. */
    public int getSyncErrors()
    {
        return mSyncErrors;
    }

    /** Indicates the slot wasn't preceded by a sync, and starts where the previous slot ended. */
    public boolean isPredicted()
    {
        return mPredicted;
    }

    /**
     * Slot header, decoded with error correction on first use.
     */
    public OpenSkyHeader getHeader()
    {
        if(mHeader == null)
        {
            mHeader = OpenSkyHeader.decode(mLevels);
        }

        return mHeader;
    }

    /**
     * Slot content that follows the fixed sync symbols, two bits per symbol in level order (-3 = 00, +3 = 11).
     * @return 133 hexadecimal digits
     */
    public String getHex()
    {
        StringBuilder sb = new StringBuilder();
        int nibble = 0;
        int count = 0;

        for(int x = CONTENT_START; x < OpenSkySlot.LENGTH; x++)
        {
            nibble = (nibble << 2) | mLevels[x];

            if(++count == 2)
            {
                sb.append(HEX.charAt(nibble));
                nibble = 0;
                count = 0;
            }
        }

        return sb.toString();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("OPENSKY SLOT ").append(getSlotType());
        OpenSkyHeader header = getHeader();

        if(header.isValid())
        {
            sb.append(String.format(" SF:%02d%s", header.getSuperframeSlot(), header.isAlternateFormat() ? " ALT" : ""));
        }
        else
        {
            sb.append(" SF:??");
        }

        if(!header.isValid())
        {
            sb.append(" HEADER NOT DECODED");
        }
        else if(header.getDistance() > 0)
        {
            sb.append(" HEADER CORRECTED:").append(header.getDistance());
        }

        if(mPredicted)
        {
            sb.append(" NO SYNC");
        }
        else if(mSyncErrors > 0)
        {
            sb.append(" SYNC ERRORS:").append(mSyncErrors);
        }

        if(header.isValid() && header.getCallNumber() > 0)
        {
            sb.append(" ACTIVE CALL:").append(header.getCallNumber()).append(" GROUP:").append(header.getGroup());
        }

        if(mCallHeader != null)
        {
            sb.append(' ').append(mCallHeader);
        }

        if(mVoicePacket != null)
        {
            sb.append(' ').append(mVoicePacket);
        }

        for(OpenSkyLinkFrame frame: mLinkFrames)
        {
            sb.append(' ').append(frame);
        }

        //Only show the raw content when it isn't recognized
        if(mPacket == null || !mPacket.valid())
        {
            sb.append(" PACKET NOT DECODED MSG:").append(getHex());
        }
        else if(mCallHeader == null && mVoicePacket == null && mLinkFrames.isEmpty())
        {
            //Data link packets are often idle, or part of a frame that ends in a later packet
            sb.append(OpenSkyControlFramer.isLinkPacket(mPacket) ? " DATA LINK" : " UNKNOWN MSG:" + getHex());
        }

        return sb.toString();
    }

    @Override
    public boolean isValid()
    {
        return !mPredicted;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.OPENSKY;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mCallHeader == null ? List.of() : mCallHeader.identifiers();
    }
}
