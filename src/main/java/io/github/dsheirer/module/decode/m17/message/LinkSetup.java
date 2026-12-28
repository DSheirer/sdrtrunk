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
import io.github.dsheirer.module.decode.m17.identifier.M17Address;
import io.github.dsheirer.module.decode.m17.identifier.M17CallsignIdentifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Link setup: the source, destination, content type and metadata of a transmission.  It's sent in a frame at the start
 * of a transmission, and stream transmissions repeat it in the link information channel (LICH), a sixth in each frame,
 * for receivers that join late and to update the metadata.
 */
public class LinkSetup extends M17Message
{
    private static final int LENGTH_BYTES = 30;
    private static final int DESTINATION = 0;
    private static final int SOURCE = 48;
    private static final int TYPE = 96;
    //Type field bits, where the type field's bit 15 is sent first
    private static final int SIGNED = TYPE + 4;
    private static final int CHANNEL_ACCESS_NUMBER = TYPE + 5;
    private static final int ENCRYPTION_SUBTYPE = TYPE + 9;
    private static final int ENCRYPTION_TYPE = TYPE + 11;
    private static final int DATA_TYPE = TYPE + 13;
    private static final int STREAM = TYPE + 15;
    /**
     * Offset and length in bytes of the metadata field
     */
    static final int META = 112;
    static final int META_LENGTH_BYTES = 14;
    private final boolean mLateEntry;
    private final M17CallsignIdentifier mSource;
    private final M17CallsignIdentifier mDestination;

    /**
     * Constructs an instance
     * @param message with 240 bits
     * @param timestamp of the message
     * @param lateEntry true if it was assembled from the link information channel (LICH) of stream frames
     */
    public LinkSetup(CorrectedBinaryMessage message, long timestamp, boolean lateEntry)
    {
        super(message, timestamp, M17CRC.check(message.getBytes(), LENGTH_BYTES));
        mLateEntry = lateEntry;
        mSource = M17CallsignIdentifier.createFrom(message.getLong(SOURCE, SOURCE + 47));
        mDestination = M17CallsignIdentifier.createTo(message.getLong(DESTINATION, DESTINATION + 47));
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.LINK_SETUP;
    }

    /**
     * Indicates if this was assembled from the link information channel (LICH) during the transmission.
     */
    public boolean isLateEntry()
    {
        return mLateEntry;
    }

    /**
     * Source station
     */
    public M17CallsignIdentifier getSource()
    {
        return mSource;
    }

    /**
     * Destination station, reflector or broadcast
     */
    public M17CallsignIdentifier getDestination()
    {
        return mDestination;
    }

    /**
     * Channel access number (CAN), 0 to 15
     */
    public int getChannelAccessNumber()
    {
        return getMessage().getInt(CHANNEL_ACCESS_NUMBER, CHANNEL_ACCESS_NUMBER + 3);
    }

    /**
     * Indicates if this is a stream (voice or data) transmission, or a packet transmission
     */
    public boolean isStream()
    {
        return getMessage().get(STREAM);
    }

    /**
     * Content of a stream transmission
     */
    /**
     * Data type field value, as transmitted
     */
    public int getDataTypeValue()
    {
        return getMessage().getInt(DATA_TYPE, DATA_TYPE + 1);
    }

    public DataType getDataType()
    {
        return DataType.fromValue(getMessage().getInt(DATA_TYPE, DATA_TYPE + 1));
    }

    /**
     * Indicates if this is a stream transmission with voice
     */
    public boolean isVoice()
    {
        return isStream() && (getDataType() == DataType.VOICE || getDataType() == DataType.VOICE_DATA);
    }

    public EncryptionType getEncryptionType()
    {
        return EncryptionType.fromValue(getMessage().getInt(ENCRYPTION_TYPE, ENCRYPTION_TYPE + 1));
    }

    public boolean isEncrypted()
    {
        return getEncryptionType() != EncryptionType.NONE;
    }

    /**
     * Indicates if the stream ends with a digital signature
     */
    public boolean isSigned()
    {
        return isStream() && getMessage().get(SIGNED);
    }

    private int getEncryptionSubtype()
    {
        return getMessage().getInt(ENCRYPTION_SUBTYPE, ENCRYPTION_SUBTYPE + 1);
    }

    /**
     * Metadata type, which is reserved when the transmission is encrypted
     */
    public MetaType getMetaType()
    {
        return isEncrypted() ? MetaType.RESERVED : MetaType.fromValue(getEncryptionSubtype());
    }

    /**
     * Metadata field content
     */
    public byte[] getMeta()
    {
        return getMessage().getSubMessage(META, META + META_LENGTH_BYTES * 8).getBytes();
    }

    /**
     * Position from the metadata field, or null
     */
    public GNSSPosition getPosition()
    {
        return getMetaType() == MetaType.GNSS ? new GNSSPosition(getMessage(), META) : null;
    }

    /**
     * Station that originated a transmission that a repeater or gateway is relaying, or null
     */
    public String getOriginator()
    {
        return getExtendedCallsign(0);
    }

    /**
     * Reflector that a repeater or gateway is relaying the transmission from, or null
     */
    public String getReflector()
    {
        return getExtendedCallsign(48);
    }

    private String getExtendedCallsign(int offset)
    {
        if(getMetaType() != MetaType.EXTENDED_CALLSIGN)
        {
            return null;
        }

        String callsign = M17Address.decode(getMessage().getLong(META + offset, META + offset + 47));
        return callsign.isEmpty() ? null : callsign;
    }

    /**
     * Description of the encryption algorithm and key length
     */
    public String getEncryptionDescription()
    {
        int subtype = getEncryptionSubtype();

        return switch(getEncryptionType())
        {
            case NONE -> "";
            case SCRAMBLER -> subtype < 3 ? "SCRAMBLER " + (8 * (subtype + 1)) + "-BIT" : "SCRAMBLER";
            case AES -> subtype < 3 ? "AES-" + (128 + 64 * subtype) : "AES";
            case OTHER -> "UNKNOWN ENCRYPTION";
        };
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        List<Identifier> identifiers = new ArrayList<>();

        if(mSource.isValid())
        {
            identifiers.add(mSource);
        }

        if(mDestination.isValid())
        {
            identifiers.add(mDestination);
        }

        return identifiers;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();
        sb.append(mLateEntry ? "LINK SETUP (LICH)" : "LINK SETUP");

        if(!isValid())
        {
            return sb.append(" ").append(getMessage().toHexString()).toString();
        }

        sb.append(" FM:").append(getSource());
        sb.append(" TO:").append(getDestination());
        sb.append(" CAN:").append(getChannelAccessNumber());
        sb.append(isStream() ? " STREAM " + getDataType() : " PACKET");

        if(isEncrypted())
        {
            sb.append(" ENCRYPTED:").append(getEncryptionDescription());
        }

        if(isSigned())
        {
            sb.append(" SIGNED");
        }

        switch(getMetaType())
        {
            case GNSS -> sb.append(" GNSS:").append(getPosition());
            case EXTENDED_CALLSIGN ->
            {
                if(getOriginator() != null)
                {
                    sb.append(" ORIGINATOR:").append(getOriginator());
                }

                if(getReflector() != null)
                {
                    sb.append(" REFLECTOR:").append(getReflector());
                }
            }
            default ->
            {
                //Text is a separate message, once all of its blocks are received
            }
        }

        return sb.toString();
    }
}
