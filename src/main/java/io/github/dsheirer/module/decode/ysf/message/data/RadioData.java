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

package io.github.dsheirer.module.decode.ysf.message.data;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.YSFMessageType;
import io.github.dsheirer.util.ByteUtil;
import java.util.Collections;
import java.util.List;

/**
 * Radio data reassembled from the data units (DT1 - DTn) of a frame sequence.  Yaesu radios frame the data with an
 * end marker (0x03) followed by a checksum octet that is the sum of the preceding octets.  The second and third
 * octets identify the data format (see GPSPosition).
 */
public class RadioData extends YSFMessage
{
    private static final int END_MARKER = 0x03;
    private static final IntField DATA_FORMAT = IntField.length16(OCTET_1);

    /**
     * Constructs an instance
     * @param message with the reassembled data unit octets
     * @param frameInformation from the final frame of the sequence
     * @param timestamp of the final frame
     */
    public RadioData(CorrectedBinaryMessage message, FrameInformation frameInformation, long timestamp)
    {
        super(message, frameInformation, timestamp, true);
        setValid(isChecksumValid());
    }

    @Override
    public YSFMessageType getMessageType()
    {
        return YSFMessageType.RADIO_DATA;
    }

    /**
     * Length of the data in octets
     */
    public int getOctetLength()
    {
        return getMessage().size() / 8;
    }

    /**
     * Octet value at the index
     */
    protected int getOctet(int index)
    {
        return getMessage().getInt(index * 8, index * 8 + 7);
    }

    /**
     * Data format value from octets 1 and 2.
     */
    public int getDataFormat()
    {
        return getMessage().getInt(DATA_FORMAT);
    }

    /**
     * Index of the last end marker (0x03) that is followed by a matching checksum octet, or -1.
     */
    public int getEndMarkerIndex()
    {
        int sum = 0;
        int endMarker = -1;

        for(int x = 0; x < getOctetLength() - 1; x++)
        {
            sum = (sum + getOctet(x)) & 0xFF;

            if(getOctet(x) == END_MARKER && getOctet(x + 1) == sum)
            {
                endMarker = x;
            }
        }

        return endMarker;
    }

    /**
     * Indicates if the data has an end marker followed by a correct checksum.
     */
    public boolean isChecksumValid()
    {
        return getEndMarkerIndex() > 0;
    }

    /**
     * Data octets before the end marker, or all octets when there is no valid end marker.
     */
    public byte[] getData()
    {
        int end = getEndMarkerIndex();
        return getMessage().getSubMessage(0, (end > 0 ? end : getOctetLength()) * 8).toByteArray();
    }

    @Override
    public String toString()
    {
        return getMessageBuilder().append("RADIO DATA:").append(ByteUtil.toHexString(getData())).toString();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }
}
