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
import io.github.dsheirer.module.decode.opensky.message.LinkMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import java.util.Objects;

/**
 * One OpenSky slot, in transmission order.  The message shows the decoded slot header (see Header), the content
 * after the sync in hexadecimal, and the call header, voice packet or link frames of the packet that ends in the slot.
 * See Slot for the structure and bit convention.
 */
public class OpenSkyMessage extends Message
{
    private static final String HEX = "0123456789ABCDEF";
    /** First symbol of the content shown in hexadecimal: the symbol that follows the fixed sync symbols. */
    public static final int CONTENT_START = 14;
    /** Mismatched symbols, of 7 with an uplink echo or 6 in an alternate sync, for a sync at the previous slot's end */
    private static final int MAX_ECHO_SYNC_ERRORS = 1;
    /** Timeslots that calls are sent in */
    public static final int TIMESLOTS = 4;
    /** Timeslots in scene of incident mode */
    private static final int SOI_TIMESLOTS = 2;
    private final int[] mLevels;
    private final int mSyncErrors;
    private final boolean mPredicted;
    private Header mHeader;
    private final PacketCode.Result mPacket;
    private final CallHeader mCallHeader;
    private final VoicePacket mVoicePacket;
    private final List<LinkFrame> mLinkFrames;
    private final int mPacketTimeslot;
    private final int mChannel;
    private final boolean mSceneOfIncident;
    private boolean mLocalTalker;

    /**
     * Constructs an instance
     * @param timestamp of the end of the slot
     * @param levels of the 280 slot symbols, 0 to 3
     * @param syncErrors fixed sync symbols that don't match
     * @param predicted true if the slot starts where the previous slot ended, without a sync
     */
    public OpenSkyMessage(long timestamp, int[] levels, int syncErrors, boolean predicted)
    {
        this(timestamp, levels, syncErrors, predicted, null, null, 0, 0);
    }

    /**
     * Constructs an instance
     * @param previous slot, or null when it isn't contiguous
     * @param control framer for the data link
     * @param packetTimeslot of the packet that ends in the slot, 0 to 3
     * @param channel index at the site of the channel that sends the slot, or zero when it isn't known
     */
    OpenSkyMessage(long timestamp, int[] levels, int syncErrors, boolean predicted, OpenSkyMessage previous,
                   ControlFramer control, int packetTimeslot, int channel)
    {
        super(timestamp);

        if(levels.length != Slot.LENGTH)
        {
            throw new IllegalArgumentException("OpenSky slot needs " + Slot.LENGTH + " symbols");
        }

        mLevels = levels.clone();

        //The framer doesn't search for the alternate sync
        if(getHeader().hasAlternateSync())
        {
            mSyncErrors = Slot.countAlternateSyncErrors(mLevels, getHeader().isSceneOfIncident());
            mPredicted = predicted && mSyncErrors > MAX_ECHO_SYNC_ERRORS;
        }
        //An uplink echo replaces some of the sync symbols, so a sync is counted with the others
        else if((syncErrors > 0 || predicted) && getHeader().hasUplinkEcho())
        {
            mSyncErrors = Slot.countEchoSyncErrors(mLevels, getHeader().getLevel(Slot.ECHO_START));
            mPredicted = predicted && mSyncErrors > MAX_ECHO_SYNC_ERRORS;
        }
        else
        {
            mSyncErrors = syncErrors;
            mPredicted = predicted;
        }

        //A slot with a header that can't be decoded has the mode of the previous slot
        mSceneOfIncident = getHeader().isValid() ? getHeader().isSceneOfIncident() :
            previous != null && previous.mSceneOfIncident;
        //The slot type identifies the two timeslots of scene of incident mode
        mPacketTimeslot = mSceneOfIncident ? packetTimeslot % SOI_TIMESLOTS : packetTimeslot;
        mChannel = channel;
        //The previous message isn't kept, to avoid retaining a chain of messages.
        mPacket = previous == null ? null : PacketCode.decode(previous.mLevels, mLevels);
        mCallHeader = CallHeader.parse(mPacket);
        mVoicePacket = VoicePacket.parse(mPacket);
        mLinkFrames = control == null ? List.of() : control.receive(mPacket);
    }

    /** Messages in the link frames whose closing flag arrived in this slot. */
    public List<LinkMessage> getLinkMessages()
    {
        return mLinkFrames.stream().map(LinkFrame::getMessage).filter(Objects::nonNull).toList();
    }

    /** Link frames, including the site broadcasts, whose closing flag arrived in this slot. */
    public List<LinkFrame> getLinkFrames()
    {
        return mLinkFrames;
    }

    /**
     * Indicates scene of incident (SOI) mode, from the slot header or the previous slot (see Header.isSceneOfIncident).
     */
    public boolean isSceneOfIncident()
    {
        return mSceneOfIncident;
    }

    /** Call header in the packet that ends in this slot, or null. */
    public CallHeader getCallHeader()
    {
        return mCallHeader;
    }

    /** Voice in the packet that ends in this slot, or null. */
    public VoicePacket getVoicePacket()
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
    public PacketCode.Result decodePacket()
    {
        return mPacket;
    }

    /** Checks the shortened header code including symbols 77 and 78 independently of getHeader(). */
    public PacketCode.Header decodePacketHeader()
    {
        return PacketCode.decodeHeader(mLevels);
    }

    /**
     * Slot type, from the symbol that alternates from slot to slot.
     * @return A, B, or ? if the symbol has an unexpected value
     */
    public char getSlotType()
    {
        return switch(mLevels[Slot.TYPE])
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

    /** Fixed sync symbols, of 12, of 7 with an uplink echo, or of 6 in an alternate sync, that don't match. */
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
    public Header getHeader()
    {
        if(mHeader == null)
        {
            mHeader = Header.decode(mLevels);
        }

        return mHeader;
    }

    /** Sets if the header's active call has its talker at this site, from the previous slots. */
    void setLocalTalker(boolean localTalker)
    {
        mLocalTalker = localTalker;
    }

    /**
     * Indicates that the radio that talks in the header's active call is at this site, on the call's channel.  False when
     * that isn't known, such as when the start of the call wasn't received.
     */
    public boolean isLocalTalker()
    {
        return mLocalTalker;
    }

    /**
     * Number of a call that just ended on another of the site's channels, which is the channel index in the header, or zero.
     * The header has that call's number in place of the slot counter.
     */
    public int getEndedCallNumber()
    {
        Header header = getHeader();
        return header.isValid() && !mSceneOfIncident && header.getCallNumber() == 0 &&
            mChannel > 0 && header.getChannel() != mChannel ?
            header.getSuperframeSlot() : 0;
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

        for(int x = CONTENT_START; x < Slot.LENGTH; x++)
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
        Header header = getHeader();

        if(mSceneOfIncident)
        {
            sb.append(" SOI");
        }

        if(header.isCallAnnouncement())
        {
            sb.append(" CALL ANNOUNCEMENT");
        }
        else if(getEndedCallNumber() > 0)
        {
            sb.append(" ENDED CALL:").append(getEndedCallNumber()).append(" CHANNEL INDEX:").append(header.getChannel());
        }
        else if(header.isValid())
        {
            sb.append(String.format(" SF:%02d", header.getSuperframeSlot()));
        }
        else
        {
            sb.append(" SF:?? HEADER NOT DECODED");
        }

        if(header.isValid() && header.isVoice())
        {
            sb.append(" VOICE SLOT");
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

            if(!mSceneOfIncident)
            {
                sb.append(" CHANNEL INDEX:").append(header.getCallChannel());
            }

            if(header.isEmergency())
            {
                sb.append(" EMERGENCY");
            }

            if(mLocalTalker)
            {
                sb.append(" LOCAL TALKER");
            }
        }

        if(header.isRadio())
        {
            sb.append(String.format(" FROM RADIO:%03X", header.getUplinkEcho()));
        }
        else if(header.hasUplinkEcho())
        {
            sb.append(String.format(" UPLINK ECHO:%03X", header.getUplinkEcho()));
        }

        if(mCallHeader != null)
        {
            sb.append(' ').append(mCallHeader);
        }

        if(mVoicePacket != null)
        {
            sb.append(' ').append(mVoicePacket);
        }

        for(LinkFrame frame: mLinkFrames)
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
            sb.append(ControlFramer.isLinkPacket(mPacket) ? " DATA LINK" : " UNKNOWN MSG:" + getHex());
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
