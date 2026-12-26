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

package io.github.dsheirer.module.decode.dpmr;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dpmr.message.UDTFormat;
import io.github.dsheirer.module.decode.dpmr.message.data.AppendedData;
import io.github.dsheirer.module.decode.dpmr.message.data.NMEALocation;
import io.github.dsheirer.module.decode.dpmr.message.data.ShortData;
import io.github.dsheirer.module.decode.dpmr.message.data.SlowData;
import io.github.dsheirer.module.decode.dpmr.message.header.HeaderMessage;
import io.github.dsheirer.module.decode.dpmr.message.header.ShortDataDeliveryHeader;
import io.github.dsheirer.module.decode.dpmr.message.header.UDTHeader;
import io.github.dsheirer.module.decode.dpmr.message.payload.ControlChannel;
import io.github.dsheirer.module.decode.dpmr.message.payload.EndFrame;
import io.github.dsheirer.sample.Listener;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * dPMR message processor.  Passes each message through to the listener and reassembles:
 * <ul>
 *     <li>Short data from the Appended_Data frames that follow a short data delivery or UDT header</li>
 *     <li>User (slow) data from the slow data bytes of the control channel during a voice + slow data call</li>
 * </ul>
 */
public class DPMRMessageProcessor implements Listener<IMessage>
{
    private static final int MAX_SLOW_DATA_LENGTH = 256;
    private final List<AppendedData> mAppendedData = new ArrayList<>();
    private final ByteArrayOutputStream mSlowData = new ByteArrayOutputStream();
    private Listener<IMessage> mMessageListener;
    private HeaderMessage mDataHeader;
    private List<Identifier> mCallIdentifiers = Collections.emptyList();

    /**
     * Constructs an instance
     */
    public DPMRMessageProcessor()
    {
    }

    /**
     * Sets the message listener
     */
    public void setMessageListener(Listener<IMessage> listener)
    {
        mMessageListener = listener;
    }

    @Override
    public void receive(IMessage message)
    {
        dispatch(message);

        if(message instanceof AppendedData appendedData)
        {
            processAppendedData(appendedData);
        }
        else if(message instanceof ShortDataDeliveryHeader || message instanceof UDTHeader)
        {
            mDataHeader = (HeaderMessage)message;
            mAppendedData.clear();
        }
        else if(message instanceof HeaderMessage header)
        {
            mDataHeader = null;
            mAppendedData.clear();

            if(header.isValid())
            {
                mCallIdentifiers = header.getIdentifiers();
                mSlowData.reset();
            }
        }
        else if(message instanceof ControlChannel controlChannel && controlChannel.hasSlowData())
        {
            processSlowData(controlChannel);
        }
        else if(message instanceof EndFrame || message instanceof SyncLossMessage)
        {
            mSlowData.reset();
            mCallIdentifiers = Collections.emptyList();
        }
    }

    /**
     * Collects the appended data frames and dispatches the short data once all of the frames are received.
     */
    private void processAppendedData(AppendedData appendedData)
    {
        if(mDataHeader == null || !appendedData.isValid() || appendedData.getIndex() != mAppendedData.size())
        {
            mAppendedData.clear();
            return;
        }

        mAppendedData.add(appendedData);

        if(mAppendedData.size() == mDataHeader.getAppendedDataCount())
        {
            int blockLength = mAppendedData.getFirst().getDataBlock().size();
            CorrectedBinaryMessage data = new CorrectedBinaryMessage(mAppendedData.size() * blockLength);

            for(int x = 0; x < mAppendedData.size(); x++)
            {
                data.load(x * blockLength, mAppendedData.get(x).getDataBlock());
            }

            UDTFormat format = mDataHeader instanceof UDTHeader udt ? udt.getUDTFormat() :
                mAppendedData.getFirst().getFormat();
            int symbols = mDataHeader instanceof UDTHeader udt ? udt.getSymbolCount() :
                ((ShortDataDeliveryHeader)mDataHeader).getSymbolCount();
            if(format == UDTFormat.NMEA)
            {
                dispatch(new NMEALocation(data, appendedData.getTimestamp(), mDataHeader.getIdentifiers()));
            }
            else
            {
                dispatch(new ShortData(data, appendedData.getTimestamp(), format, symbols,
                    mDataHeader.getIdentifiers()));
            }
            mAppendedData.clear();
            mDataHeader = null;
        }
    }

    /**
     * Collects the slow data bytes and dispatches the user data at each terminating byte.
     */
    private void processSlowData(ControlChannel controlChannel)
    {
        mSlowData.write(controlChannel.getSlowDataByte1());

        if(controlChannel.isSlowDataTerminatedByByte1())
        {
            dispatchSlowData(controlChannel.getTimestamp());
        }

        mSlowData.write(controlChannel.getSlowDataByte2());

        if(controlChannel.isSlowDataTerminatedByByte2())
        {
            dispatchSlowData(controlChannel.getTimestamp());
        }

        if(mSlowData.size() > MAX_SLOW_DATA_LENGTH)
        {
            mSlowData.reset();
        }
    }

    /**
     * Dispatches the collected slow data as a user data message.
     */
    private void dispatchSlowData(long timestamp)
    {
        byte[] bytes = mSlowData.toByteArray();
        mSlowData.reset();

        //Idle slow data is all zeros
        boolean empty = true;

        for(byte value : bytes)
        {
            if(value != 0)
            {
                empty = false;
                break;
            }
        }

        if(!empty)
        {
            CorrectedBinaryMessage message = new CorrectedBinaryMessage(bytes.length * 8);

            for(int x = 0; x < bytes.length; x++)
            {
                message.load(x * 8, 8, bytes[x] & 0xFF);
            }

            dispatch(new SlowData(message, timestamp, mCallIdentifiers));
        }
    }

    private void dispatch(IMessage message)
    {
        if(mMessageListener != null)
        {
            mMessageListener.receive(message);
        }
    }
}
