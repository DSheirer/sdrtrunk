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

package io.github.dsheirer.module.decode.ysf;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.ysf.message.DataType;
import io.github.dsheirer.module.decode.ysf.message.FrameIndicator;
import io.github.dsheirer.module.decode.ysf.message.FrameInformation;
import io.github.dsheirer.module.decode.ysf.message.YSFMessage;
import io.github.dsheirer.module.decode.ysf.message.data.DataUnit;
import io.github.dsheirer.module.decode.ysf.message.data.GPSPosition;
import io.github.dsheirer.module.decode.ysf.message.data.RadioData;
import io.github.dsheirer.sample.Listener;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.TreeMap;

/**
 * Processes the messages from the message framer: forwards each message and reassembles the data units (DT1 - DTn)
 * of each rolling frame sequence into a radio data message (ie GPS position).
 */
public class YSFMessageProcessor implements Listener<IMessage>
{
    private final Map<Integer, byte[]> mDataUnits = new TreeMap<>();
    private Listener<IMessage> mMessageListener;
    private DataType mDataType;
    private int mBlockNumber = -1;

    /**
     * Constructs an instance
     */
    public YSFMessageProcessor()
    {
    }

    /**
     * Sets the message listener to receive processed messages.
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    @Override
    public void receive(IMessage message)
    {
        dispatch(message);

        if(message instanceof YSFMessage ysf && ysf.getFrameInformation() != null &&
            ysf.getFrameInformation().isValid())
        {
            FrameInformation fich = ysf.getFrameInformation();

            //Data units don't carry over between transmissions or data types
            if(fich.getFrameIndicator() != FrameIndicator.COMMUNICATION || fich.getDataType() != mDataType ||
                fich.getBlockNumber() != mBlockNumber)
            {
                mDataUnits.clear();
                mDataType = fich.getDataType();
                mBlockNumber = fich.getBlockNumber();
            }

            if(message instanceof DataUnit dataUnit && dataUnit.isValid())
            {
                mDataUnits.put(dataUnit.getDataUnitNumber(), dataUnit.getData());
            }

            //The final data unit of the rolling frame sequence completes the data
            if(fich.getFrameIndicator() == FrameIndicator.COMMUNICATION &&
                fich.getFrameNumber() == fich.getFrameTotal() && isFinalUnit(ysf))
            {
                assemble(fich, ysf.getTimestamp());
            }
        }
    }

    /**
     * Indicates if the message is the final data unit of its frame.  Data full rate frames carry two data channel
     * units and the second (index 1) is final.
     */
    private static boolean isFinalUnit(YSFMessage message)
    {
        if(message instanceof DataUnit dataUnit)
        {
            return dataUnit.getFrameInformation().getDataType() != DataType.DATA_FULL_RATE || dataUnit.getUnitIndex() == 1;
        }

        return false;
    }

    /**
     * Number of data units in the rolling frame sequence.
     */
    private static int getDataUnitCount(FrameInformation fich)
    {
        int frameTotal = fich.getFrameTotal();

        return switch(fich.getDataType())
        {
            case VD_MODE_1 -> frameTotal - 2;
            case VD_MODE_2 -> frameTotal - 5;
            case DATA_FULL_RATE -> (frameTotal + 1) * 2 - 3;
            default -> 0;
        };
    }

    /**
     * Reassembles the data units once all of the units of the sequence are received, and dispatches the radio data.
     */
    private void assemble(FrameInformation fich, long timestamp)
    {
        int count = getDataUnitCount(fich);

        if(count > 0 && mDataUnits.size() == count && mDataUnits.containsKey(1) && mDataUnits.containsKey(count))
        {
            int length = 0;

            for(byte[] data : mDataUnits.values())
            {
                length += data.length;
            }

            byte[] combined = new byte[length];
            int pointer = 0;

            for(byte[] data : mDataUnits.values())
            {
                System.arraycopy(data, 0, combined, pointer, data.length);
                pointer += data.length;
            }

            //Data unit bytes are MSB first, which sdrtrunk loads with the little endian byte order option
            CorrectedBinaryMessage message = CorrectedBinaryMessage.from(combined, ByteOrder.LITTLE_ENDIAN);
            RadioData radioData = new RadioData(message, fich, timestamp);

            if(GPSPosition.isGPSPosition(radioData.getDataFormat()))
            {
                dispatch(new GPSPosition(message, fich, timestamp));
            }
            else
            {
                dispatch(radioData);
            }
        }

        mDataUnits.clear();
    }

    /**
     * Dispatches the message to the listener.
     */
    private void dispatch(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }
}
