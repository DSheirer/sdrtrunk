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

package io.github.dsheirer.module.decode.dstar;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.dstar.coding.DSTARChannelCoding;
import io.github.dsheirer.module.decode.dstar.message.EndOfTransmission;
import io.github.dsheirer.module.decode.dstar.message.HeaderMessage;
import io.github.dsheirer.module.decode.dstar.message.PositionData;
import io.github.dsheirer.module.decode.dstar.message.TextMessage;
import io.github.dsheirer.module.decode.dstar.message.VoiceFrame;
import io.github.dsheirer.sample.Listener;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;

/**
 * Forwards each message from the message framer and assembles the slow data of the voice frames into text, position and
 * header messages.
 *
 * Each pair of voice frames after a data sync carries a slow data block: a type byte and five data bytes.  The high
 * nibble of the type byte is the block type.  The low nibble is the length of the data, or the part number of a text
 * message.  The text and header repeat during a transmission, so they're only sent when they change.
 */
public class DSTARMessageProcessor implements Listener<IMessage>
{
    private static final int TYPE_MASK = 0xF0;
    private static final int TYPE_POSITION = 0x30;
    private static final int TYPE_TEXT = 0x40;
    private static final int TYPE_HEADER = 0x50;
    private static final int BLOCK_DATA_LENGTH = 5;
    private static final int TEXT_PARTS = 4;
    private static final int TEXT_ALL_PARTS = (1 << TEXT_PARTS) - 1;
    private static final int MAXIMUM_LINE_LENGTH = 256;

    private final ByteArrayOutputStream mHeader = new ByteArrayOutputStream();
    private final ByteArrayOutputStream mLine = new ByteArrayOutputStream();
    private final byte[] mText = new byte[TEXT_PARTS * BLOCK_DATA_LENGTH];
    private int mTextParts;
    private String mPreviousText;
    private byte[] mPreviousHeader;
    private byte[] mFirstHalf;
    private int mFirstHalfFrameNumber;
    private Listener<IMessage> mMessageListener;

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

        if(message instanceof VoiceFrame voice)
        {
            process(voice);
        }
        else if(message instanceof HeaderMessage header)
        {
            reset();

            if(header.isValid())
            {
                mPreviousHeader = header.getMessage().toByteArray();
            }
        }
        else if(message instanceof EndOfTransmission || message instanceof SyncLossMessage)
        {
            reset();
        }
    }

    /**
     * Discards partial messages at the start and end of a transmission.
     */
    private void reset()
    {
        mHeader.reset();
        mLine.reset();
        mTextParts = 0;
        mPreviousText = null;
        mPreviousHeader = null;
        mFirstHalf = null;
    }

    /**
     * Combines the slow data from each pair of voice frames: 1 and 2, 3 and 4 ... 19 and 20.
     */
    private void process(VoiceFrame voice)
    {
        if(!voice.hasSlowData())
        {
            mFirstHalf = null;
        }
        else if(voice.getFrameNumber() % 2 == 1)
        {
            mFirstHalf = voice.getSlowData();
            mFirstHalfFrameNumber = voice.getFrameNumber();
        }
        else if(mFirstHalf != null && mFirstHalfFrameNumber == voice.getFrameNumber() - 1)
        {
            byte[] block = Arrays.copyOf(mFirstHalf, 1 + BLOCK_DATA_LENGTH);
            System.arraycopy(voice.getSlowData(), 0, block, mFirstHalf.length, mFirstHalf.length);
            mFirstHalf = null;
            processBlock(block, voice.getTimestamp());
        }
    }

    /**
     * Processes a slow data block
     */
    private void processBlock(byte[] block, long timestamp)
    {
        int type = block[0] & TYPE_MASK;
        int length = block[0] & 0x0F;

        if(type != TYPE_HEADER)
        {
            mHeader.reset();
        }

        switch(type)
        {
            case TYPE_POSITION:
                processPosition(block, Math.min(length, BLOCK_DATA_LENGTH), timestamp);
                break;
            case TYPE_TEXT:
                processText(block, length, timestamp);
                break;
            case TYPE_HEADER:
                processHeader(block, Math.min(length, BLOCK_DATA_LENGTH), timestamp);
                break;
            default:
                //Filler, code squelch and fast data
                break;
        }
    }

    /**
     * Appends position characters and dispatches each complete line.
     */
    private void processPosition(byte[] block, int length, long timestamp)
    {
        for(int x = 1; x <= length; x++)
        {
            if(block[x] == '\r' || block[x] == '\n')
            {
                if(mLine.size() > 0)
                {
                    dispatch(new PositionData(mLine.toByteArray(), timestamp));
                    mLine.reset();
                }
            }
            else
            {
                if(mLine.size() >= MAXIMUM_LINE_LENGTH)
                {
                    mLine.reset();
                }

                mLine.write(block[x]);
            }
        }
    }

    /**
     * Collects the text parts, in order, and dispatches the text when it's complete and has changed.
     */
    private void processText(byte[] block, int part, long timestamp)
    {
        if(part >= TEXT_PARTS)
        {
            return;
        }

        if(part == 0)
        {
            mTextParts = 0;
        }

        for(int x = 0; x < BLOCK_DATA_LENGTH; x++)
        {
            mText[part * BLOCK_DATA_LENGTH + x] = (byte)(block[x + 1] & 0x7F);
        }

        mTextParts |= 1 << part;

        if(mTextParts == TEXT_ALL_PARTS)
        {
            mTextParts = 0;
            TextMessage text = new TextMessage(mText.clone(), timestamp);

            if(!text.getText().isEmpty() && !text.getText().equals(mPreviousText))
            {
                mPreviousText = text.getText();
                dispatch(text);
            }
        }
    }

    /**
     * Appends header bytes and dispatches the header when it's complete, valid and has changed.
     */
    private void processHeader(byte[] block, int length, long timestamp)
    {
        mHeader.write(block, 1, length);

        if(mHeader.size() >= DSTARChannelCoding.HEADER_BYTES)
        {
            byte[] header = Arrays.copyOf(mHeader.toByteArray(), DSTARChannelCoding.HEADER_BYTES);
            mHeader.reset();

            if(DSTARChannelCoding.isHeaderValid(header) && !Arrays.equals(header, mPreviousHeader))
            {
                mPreviousHeader = header;
                dispatch(new HeaderMessage(header, 0, timestamp, true, true));
            }
        }

        //The final block of a header is shorter, and the next one starts a new header
        if(length < BLOCK_DATA_LENGTH)
        {
            mHeader.reset();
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
