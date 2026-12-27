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
import io.github.dsheirer.edac.ReedSolomonErasureDecoder;
import io.github.dsheirer.channel.IBandChannelDescriptor;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Nac;
import io.github.dsheirer.module.decode.p25.identifier.channel.APCO25Channel;
import io.github.dsheirer.module.decode.p25.identifier.radio.APCO25RadioIdentifier;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.GroupVoiceChannelGrantUpdateImplicit;
import io.github.dsheirer.module.decode.p25.phase2.message.mac.structure.RfssStatusBroadcastImplicit;
import io.github.dsheirer.module.decode.p25.reference.VoiceServiceOptions;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Error corrected content of one HVD slot. The format was derived from recordings and isn't from a specification.
 *
 * The 276-bit slot is three groups of a 2-bit field followed by 90 bits. The 2-bit fields aren't part of the codeword,
 * have always been zero, and their purpose isn't known. The three groups of 90 bits are a codeword of 33 message and 12
 * parity symbols from the same RS(63,35,29) code as P25 Phase 2: the first 2 message symbols are shortened and the last
 * 16 parity symbols are punctured. The slot isn't scrambled or interleaved.
 *
 * The 198 message bits are a 22 octet payload, a 12-bit NAC, a 2-bit format, and an 8-bit field that has the 7-bit number
 * of a user data message. The last 4 bits of the 22 octets are the type of content.
 *
 * Control slots are sent twice, in blocks 1 and 2 or blocks 3 and 4. User data uses both blocks as a single fragment, and
 * the NAC of the first block is replaced with 12 bits of data, see HvdPacketAssembler.
 *
 * Radio addresses, voice grants and user data were verified with a recording of the site's P25 Phase 1 control channel.
 * The purposes of the access, acknowledge and release content are inferred from the order and timing of the messages.
 */
public class HvdPayload
{
    private static final ReedSolomonErasureDecoder REED_SOLOMON = ReedSolomonErasureDecoder.p25_63_35_29();
    private static final int SLOT_BITS = 276;
    private static final int GROUP_BITS = 92;
    private static final int GROUP_FIELD_BITS = 2;
    private static final int SYMBOL_BITS = 6;
    private static final int MESSAGE_SYMBOLS = 33;
    private static final int PUNCTURED = 16;
    /** Codeword index of the first transmitted message symbol. The 2 indices above this are shortened. */
    private static final int FIRST_INDEX = 60;
    /**
     * The code can correct 6 symbols, but then accepts 1 in 10,000 random slots, and there is no checksum to reject
     * them. The limit of 5 reduces that to fewer than 1 in a million.
     */
    static final int MAX_CORRECTED_SYMBOLS = 5;
    private static final int PAYLOAD_BITS = 176;
    private static final IntField OPCODE = IntField.length8(0);
    private static final IntField NAC = IntField.length12(PAYLOAD_BITS);
    private static final IntField FORMAT = IntField.length2(PAYLOAD_BITS + 12);
    private static final IntField MESSAGE_NUMBER = IntField.range(PAYLOAD_BITS + 15, PAYLOAD_BITS + 21);
    private static final IntField TYPE = IntField.length4(PAYLOAD_BITS - 4);
    private static final int TYPE_START = PAYLOAD_BITS - 4;
    private static final int FORMAT_CONTROL = 0;
    private static final int FORMAT_USER_DATA = 2;
    private static final int TYPE_ACCESS = 0;
    private static final int TYPE_ACKNOWLEDGE = 1;
    private static final int TYPE_SIGNALING = 3;
    private static final int TYPE_ACKNOWLEDGE_REQUEST = 4;

    private static final IntField OCTET = IntField.length8(0);
    private static final IntField RADIO = IntField.length24(0);
    private static final int ACCESS_ENTRY_BITS = 32;
    private static final IntField ACCESS_NUMBER = IntField.length8(24);
    private static final IntField ACKNOWLEDGE_NUMBER = IntField.range(33, 39);

    //Signaling opcodes. The Harris opcodes have a vendor octet
    private static final int OPCODE_GROUP_VOICE_GRANT_UPDATE = 0x42;
    private static final int GROUP_VOICE_GRANT_UPDATE_BITS = 72;
    private static final int OPCODE_RFSS_STATUS_BROADCAST = 0x7A;
    private static final int VENDOR_HARRIS = 0xA4;
    private static final int OPCODE_HARRIS_RELEASE = 0x82;
    private static final IntField RELEASE_RADIO = IntField.length24(16);
    private static final int OPCODE_HARRIS_GROUP_VOICE_GRANT = 0x83;
    private static final int HARRIS_GROUP_VOICE_GRANT_BITS = 56;
    private static final IntField GRANT_SERVICE_OPTIONS = IntField.length8(16);
    private static final IntField GRANT_GROUP = IntField.length16(24);
    private static final IntField GRANT_BAND = IntField.length4(40);
    private static final IntField GRANT_CHANNEL = IntField.length12(44);

    /** Type of content */
    public enum Type
    {
        /** Site status that is sent when there isn't any other traffic */
        IDLE("RFSS STATUS"),
        /** Voice channel grants, so that radios using the data channel don't miss a call */
        VOICE_GRANT("VOICE GRANT"),
        /** Announces a message to a radio, or grants access for a message from a radio */
        ACCESS("ACCESS"),
        /** Acknowledges a message from a radio */
        ACKNOWLEDGE("ACKNOWLEDGE"),
        /** Follows a message to a radio */
        ACKNOWLEDGE_REQUEST("ACKNOWLEDGE REQUEST"),
        /** Ends a radio's use of the data channel */
        RELEASE("RELEASE"),
        /** One of the two blocks in a fragment of a user data message */
        USER_DATA("USER DATA"),
        UNKNOWN("UNKNOWN MESSAGE");

        private final String mLabel;

        Type(String label)
        {
            mLabel = label;
        }

        @Override
        public String toString()
        {
            return mLabel;
        }
    }

    private final CorrectedBinaryMessage mMessage;
    private final Identifier mNAC;
    private final List<Identifier> mIdentifiers = new ArrayList<>();
    private final List<IBandChannelDescriptor> mChannels = new ArrayList<>();
    /** Text and identifiers, that are formatted when needed, since a channel gets its frequency band later */
    private final List<Object> mContent = new ArrayList<>();
    private Type mType = Type.UNKNOWN;
    private RadioIdentifier mRadio;
    private int mAccessNumber;
    private RfssStatusBroadcastImplicit mRfssStatus;

    private HvdPayload(CorrectedBinaryMessage message, int block)
    {
        mMessage = message;
        int format = message.getInt(FORMAT);
        boolean firstOfPair = block % 2 == 1;

        //The first block of a user data fragment has data in place of the NAC
        mNAC = format == FORMAT_USER_DATA && firstOfPair ? null : APCO25Nac.create(message.getInt(NAC));

        if(mNAC != null)
        {
            mIdentifiers.add(mNAC);
        }

        if(format == FORMAT_USER_DATA)
        {
            mType = Type.USER_DATA;

            if(firstOfPair)
            {
                setRadio(message.getInt(RADIO));
            }
        }
        else if(format == FORMAT_CONTROL)
        {
            switch(message.getInt(TYPE))
            {
                case TYPE_ACCESS -> parseAccess();
                case TYPE_ACKNOWLEDGE ->
                {
                    mType = Type.ACKNOWLEDGE;
                    setRadio(message.getInt(RADIO));
                }
                case TYPE_ACKNOWLEDGE_REQUEST ->
                {
                    mType = Type.ACKNOWLEDGE_REQUEST;
                    setRadio(message.getInt(RADIO));
                    Collections.addAll(mContent, " MESSAGE:", message.getInt(ACKNOWLEDGE_NUMBER));
                }
                case TYPE_SIGNALING -> parseSignaling();
                default ->
                {
                }
            }
        }
    }

    private void setRadio(int radio)
    {
        mRadio = APCO25RadioIdentifier.createTo(radio);
        mIdentifiers.add(mRadio);
        Collections.addAll(mContent, " TO:", mRadio);
    }

    /** The entry is in one of several positions. The other positions have always been empty. */
    private void parseAccess()
    {
        for(int offset = 0; offset + ACCESS_ENTRY_BITS <= TYPE_START; offset += ACCESS_ENTRY_BITS)
        {
            int radio = mMessage.getInt(RADIO, offset);

            if(radio != 0)
            {
                mType = Type.ACCESS;
                mAccessNumber = mMessage.getInt(ACCESS_NUMBER, offset);
                setRadio(radio);
                Collections.addAll(mContent, isPage() ? " PAGED" : " MESSAGE:" + (mAccessNumber & 0x7F));
                return;
            }
        }
    }

    /** Parses the sequence of signaling structures */
    private void parseSignaling()
    {
        int offset = 0;

        while(offset + GROUP_VOICE_GRANT_UPDATE_BITS <= TYPE_START)
        {
            int opcode = mMessage.getInt(OPCODE, offset);

            if(opcode == OPCODE_RFSS_STATUS_BROADCAST && offset == 0)
            {
                mType = Type.IDLE;
                mRfssStatus = new RfssStatusBroadcastImplicit(mMessage, 0);
                mIdentifiers.addAll(mRfssStatus.getIdentifiers());
                mChannels.addAll(mRfssStatus.getChannels());
                return;
            }
            else if(opcode == OPCODE_GROUP_VOICE_GRANT_UPDATE)
            {
                GroupVoiceChannelGrantUpdateImplicit update = new GroupVoiceChannelGrantUpdateImplicit(mMessage, offset);
                addGrant(update.getGroupAddress1(), update.getChannel1());

                if(update.hasGroup2())
                {
                    addGrant(update.getGroupAddress2(), update.getChannel2());
                }

                offset += GROUP_VOICE_GRANT_UPDATE_BITS;
            }
            else if(opcode == OPCODE_HARRIS_GROUP_VOICE_GRANT && mMessage.getInt(OCTET, offset + 8) == VENDOR_HARRIS)
            {
                addGrant(APCO25Talkgroup.create(mMessage.getInt(GRANT_GROUP, offset)),
                    APCO25Channel.create(mMessage.getInt(GRANT_BAND, offset), mMessage.getInt(GRANT_CHANNEL, offset)));
                Collections.addAll(mContent, " ", new VoiceServiceOptions(mMessage.getInt(GRANT_SERVICE_OPTIONS, offset)));
                offset += HARRIS_GROUP_VOICE_GRANT_BITS;
            }
            else if(opcode == OPCODE_HARRIS_RELEASE && mMessage.getInt(OCTET, offset + 8) == VENDOR_HARRIS && offset == 0)
            {
                mType = Type.RELEASE;
                setRadio(mMessage.getInt(RELEASE_RADIO));
                return;
            }
            else
            {
                return;
            }
        }
    }

    /** Adds a voice grant, that is normally repeated to fill the message */
    private void addGrant(Identifier group, APCO25Channel channel)
    {
        mType = Type.VOICE_GRANT;

        if(!mIdentifiers.contains(group))
        {
            mIdentifiers.add(group);
            mIdentifiers.add(channel);
            mChannels.add(channel);
            Collections.addAll(mContent, " TO:", group, " CHAN:", channel);
        }
    }

    /**
     * Decodes a slot
     * @param hex of the 276 slot bits
     * @param block place of the slot in the frame, 1 to 4
     * @return payload or null if the slot has too many errors
     */
    static HvdPayload decode(String hex, int block)
    {
        int[] codeword = new int[63];
        int index = 0;

        for(int bit = 0; bit < SLOT_BITS; bit++)
        {
            if(bit % GROUP_BITS >= GROUP_FIELD_BITS)
            {
                int value = Character.digit(hex.charAt(bit / 4), 16) >> (3 - bit % 4) & 1;
                int symbol = FIRST_INDEX - index++ / SYMBOL_BITS;
                codeword[symbol] = codeword[symbol] << 1 | value;
            }
        }

        int[] erasures = new int[REED_SOLOMON.getParityCount()];

        for(int x = 0; x < PUNCTURED; x++)
        {
            erasures[x] = x;
        }

        int[] corrected = new int[63];

        if(REED_SOLOMON.decode(codeword, corrected, erasures, PUNCTURED))
        {
            return null;
        }

        int symbols = 0;
        int bits = 0;

        for(int x = PUNCTURED; x < corrected.length; x++)
        {
            if(corrected[x] != codeword[x])
            {
                symbols++;
                bits += Integer.bitCount(corrected[x] ^ codeword[x]);
            }
        }

        //The shortened symbols are known to be zero, so a correction there is a decoding failure
        if(symbols > MAX_CORRECTED_SYMBOLS || corrected[61] != 0 || corrected[62] != 0)
        {
            return null;
        }

        CorrectedBinaryMessage message = new CorrectedBinaryMessage(MESSAGE_SYMBOLS * SYMBOL_BITS);

        for(int x = 0; x < MESSAGE_SYMBOLS; x++)
        {
            message.load(x * SYMBOL_BITS, SYMBOL_BITS, corrected[FIRST_INDEX - x]);
        }

        message.setCorrectedBitCount(bits);
        return new HvdPayload(message, block);
    }

    /** The 22 octet payload */
    public String getHex()
    {
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < PAYLOAD_BITS; x += 8)
        {
            sb.append(String.format("%02X", mMessage.getInt(x, x + 7)));
        }

        return sb.toString();
    }

    /** The 33 error corrected message symbols */
    CorrectedBinaryMessage getMessage()
    {
        return mMessage;
    }

    /** Type of content */
    public Type getType()
    {
        return mType;
    }

    /** NAC, or null for the first block of a user data fragment. */
    public Identifier getNAC()
    {
        return mNAC;
    }

    /** Radio that is addressed, or null */
    public RadioIdentifier getRadio()
    {
        return mRadio;
    }

    /** Indicates if this is access content that follows a data page for the radio on the control channel. */
    public boolean isPage()
    {
        return mType == Type.ACCESS && (mAccessNumber & 0x80) == 0;
    }

    /** Number of the related user data message, from a sequence that is shared by all radios, or 0 if there isn't one. */
    public int getMessageNumber()
    {
        return mMessage.getInt(MESSAGE_NUMBER);
    }

    /** Status of the site, that is sent when the channel is idle, or null if this is a different message. */
    public RfssStatusBroadcastImplicit getRfssStatus()
    {
        return mRfssStatus;
    }

    /** Count of bits that were corrected */
    public int getCorrectedBitCount()
    {
        return mMessage.getCorrectedBitCount();
    }

    /** Channels that need a frequency band to know their frequency */
    public List<IBandChannelDescriptor> getChannels()
    {
        return Collections.unmodifiableList(mChannels);
    }

    public List<Identifier> getIdentifiers()
    {
        return Collections.unmodifiableList(mIdentifiers);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(mNAC != null)
        {
            sb.append("NAC:").append(mNAC).append(" ");
        }

        sb.append(mRfssStatus != null ? mRfssStatus : mType);
        mContent.forEach(sb::append);

        return sb.append(" MSG:").append(getHex()).toString();
    }
}
