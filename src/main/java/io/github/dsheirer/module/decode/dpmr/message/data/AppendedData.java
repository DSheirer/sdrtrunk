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

package io.github.dsheirer.module.decode.dpmr.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.dpmr.identifier.DPMRAddress;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;
import io.github.dsheirer.module.decode.dpmr.message.MessageFrame;
import io.github.dsheirer.module.decode.dpmr.message.UDTFormat;
import java.util.Collections;
import java.util.List;

/**
 * Appended_Data message (MT = 15, clause 5.6): one of up to four 64-bit user or complementary data blocks that follow a
 * header (ie short data, UDT).  The format field identifies the content: MS addresses, binary, BCD digits, ISO 7 or 8
 * bit characters, NMEA location (see NMEALocation) or an IP address.
 */
public class AppendedData extends MessageFrame
{
    private static final int WITHDRAWN = 4;
    private static final IntField FORMAT = IntField.length3(5);
    private static final int DATA_START = 8;
    private static final int DATA_LENGTH = 64;
    private static final IntField ADDRESS_1 = IntField.length24(8);
    private static final IntField ADDRESS_2 = IntField.length24(32);
    private final int mIndex;

    /**
     * Constructs an instance
     * @param message 72-bit field content
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param channelCode 24-bit channel code sequence received with the frame, or -1
     * @param index of this appended data frame in the sequence that follows the header (0 - 3)
     */
    public AppendedData(CorrectedBinaryMessage message, long timestamp, boolean valid, int channelCode, int index)
    {
        super(message, timestamp, valid, channelCode);
        mIndex = index;
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.APPENDED_DATA;
    }

    /**
     * Index of this frame in the appended data sequence (0 - 3).
     */
    public int getIndex()
    {
        return mIndex;
    }

    /**
     * Indicates if the following beacon frame is withdrawn from random access (beacon downlink only).
     */
    public boolean isWithdrawn()
    {
        return getMessage().get(WITHDRAWN);
    }

    /**
     * Data format
     */
    public UDTFormat getFormat()
    {
        return UDTFormat.fromValue(getMessage().getInt(FORMAT));
    }

    /**
     * Indicates if the data block is a filler (all ones).
     */
    public boolean isFiller()
    {
        return getMessage().nextClearBit(DATA_START) >= DATA_START + DATA_LENGTH;
    }

    /**
     * 64-bit data block.
     */
    public CorrectedBinaryMessage getDataBlock()
    {
        return getMessage().getSubMessage(DATA_START, DATA_START + DATA_LENGTH);
    }

    /**
     * 64-bit data block as 8 bytes.
     */
    public byte[] getData()
    {
        byte[] data = new byte[DATA_LENGTH / 8];

        for(int x = 0; x < data.length; x++)
        {
            data[x] = (byte)getMessage().getInt(DATA_START + x * 8, DATA_START + x * 8 + 7);
        }

        return data;
    }

    /**
     * MS addresses for the MS ID format (DUMMYI entries are omitted).
     */
    public List<Integer> getAddresses()
    {
        int first = getMessage().getInt(ADDRESS_1);
        int second = getMessage().getInt(ADDRESS_2);

        if(second == DPMRAddress.DUMMYI)
        {
            return first == DPMRAddress.DUMMYI ? Collections.emptyList() : List.of(first);
        }

        return List.of(first, second);
    }

    /**
     * BCD digits (0 - 9, * and #) up to the end of string (DIAL_NULL) marker.
     */
    public String getDigits()
    {
        StringBuilder sb = new StringBuilder();

        for(int x = DATA_START; x < DATA_START + DATA_LENGTH; x += 4)
        {
            int digit = getMessage().getInt(x, x + 3);

            if(digit == 0xF)
            {
                break;
            }

            sb.append(switch(digit)
            {
                case 0xA -> '*';
                case 0xB -> '#';
                case 0xC, 0xD, 0xE -> '?';
                default -> (char)('0' + digit);
            });
        }

        return sb.toString();
    }

    /**
     * Text for the ISO 7 bit (9 characters) and ISO 8 bit (8 characters) formats.
     */
    public String getText()
    {
        int width = getFormat() == UDTFormat.ISO_7 ? 7 : 8;
        int count = DATA_LENGTH / width;
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < count; x++)
        {
            int start = DATA_START + x * width;
            int value = getMessage().getInt(start, start + width - 1);
            sb.append(value >= 0x20 && value != 0x7F ? (char)value : (value == 0 ? "" : "."));
        }

        return sb.toString();
    }

    /**
     * IPV4 address (dotted) for the IPV4 format.
     */
    public String getIPV4Address()
    {
        byte[] data = getData();
        return (data[0] & 0xFF) + "." + (data[1] & 0xFF) + "." + (data[2] & 0xFF) + "." + (data[3] & 0xFF);
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder().append(" #").append(mIndex + 1).append(" ").append(getFormat());

        if(isFiller())
        {
            return sb.append(" FILLER").toString();
        }

        switch(getFormat())
        {
            case MS_ID ->
            {
                for(Integer address : getAddresses())
                {
                    sb.append(" ").append(DPMRAddress.format(address));
                }
            }
            case BCD -> sb.append(" DIGITS:").append(getDigits());
            case ISO_7, ISO_8 -> sb.append(" TEXT:").append(getText());
            case NMEA -> sb.append(" DATA:").append(getDataBlock().toHexString())
                .append(mIndex == 0 ? " (POSITION)" : " (TIME/SPEED/COURSE)");
            case IPV4 -> sb.append(" ").append(getIPV4Address());
            default -> sb.append(" DATA:").append(getDataBlock().toHexString());
        }

        return sb.toString();
    }
}
