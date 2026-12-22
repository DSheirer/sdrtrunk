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

package io.github.dsheirer.module.decode.m17;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.message.SyncLossMessage;
import io.github.dsheirer.module.decode.m17.message.EndOfTransmission;
import io.github.dsheirer.module.decode.m17.message.LinkSetup;
import io.github.dsheirer.module.decode.m17.message.MetaText;
import io.github.dsheirer.module.decode.m17.message.MetaType;
import io.github.dsheirer.module.decode.m17.message.Packet;
import io.github.dsheirer.module.decode.m17.message.PacketFrame;
import io.github.dsheirer.sample.Listener;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Processes the messages from the message framer: forwards each message, and assembles packets from packet frames and
 * text messages from the link setup metadata.
 */
public class M17MessageProcessor implements Listener<IMessage>
{
    private static final int TEXT_BLOCKS = 4;
    private final byte[][] mTextBlocks = new byte[TEXT_BLOCKS][];
    private final ByteArrayOutputStream mPacketData = new ByteArrayOutputStream();
    private Listener<IMessage> mMessageListener;
    private LinkSetup mLinkSetup;
    private String mText;
    private int mTextControl;
    private int mPacketFrame;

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

        if(message instanceof LinkSetup linkSetup && linkSetup.isValid())
        {
            if(!linkSetup.isLateEntry())
            {
                reset();
            }

            mLinkSetup = linkSetup;

            if(linkSetup.getMetaType() == MetaType.TEXT)
            {
                processText(linkSetup);
            }
        }
        else if(message instanceof PacketFrame packetFrame)
        {
            processPacketFrame(packetFrame);
        }
        else if(message instanceof EndOfTransmission || message instanceof SyncLossMessage)
        {
            reset();
        }
    }

    /**
     * Resets for a new transmission
     */
    private void reset()
    {
        mLinkSetup = null;
        mText = null;
        clearText(0);
        mPacketData.reset();
        mPacketFrame = 0;
    }

    private void clearText(int control)
    {
        java.util.Arrays.fill(mTextBlocks, null);
        mTextControl = control;
    }

    /**
     * Assembles text from up to four blocks.  The first metadata byte has a bitmap of the blocks in the text in the high
     * nibble, and the bit of this block in the low nibble.
     */
    private void processText(LinkSetup linkSetup)
    {
        byte[] meta = linkSetup.getMeta();
        int control = (meta[0] >> 4) & 0xF;
        int block = Integer.numberOfTrailingZeros(meta[0] & 0xF);

        if(Integer.bitCount(meta[0] & 0xF) != 1 || (control & (1 << block)) == 0)
        {
            return;
        }

        if(control != mTextControl)
        {
            clearText(control);
        }

        mTextBlocks[block] = java.util.Arrays.copyOfRange(meta, 1, meta.length);
        ByteArrayOutputStream data = new ByteArrayOutputStream();

        for(int x = 0; x < TEXT_BLOCKS; x++)
        {
            if((control & (1 << x)) != 0)
            {
                if(mTextBlocks[x] == null)
                {
                    return;
                }

                data.writeBytes(mTextBlocks[x]);
            }
        }

        //Characters can span blocks, so decode once all blocks are received
        String text = data.toString(StandardCharsets.UTF_8).replace('\0', ' ').strip();
        clearText(control);

        //The transmission repeats the text
        if(!text.isEmpty() && !text.equals(mText))
        {
            mText = text;
            dispatch(new MetaText(text, linkSetup));
        }
    }

    /**
     * Assembles a packet, which requires each of its frames in sequence
     */
    private void processPacketFrame(PacketFrame frame)
    {
        if(!frame.isValid() || mPacketFrame < 0 || (!frame.isFinal() && frame.getCounter() != mPacketFrame))
        {
            mPacketFrame = -1;
            mPacketData.reset();
        }
        else
        {
            mPacketData.writeBytes(frame.getData());
            mPacketFrame++;

            if(frame.isFinal())
            {
                dispatch(new Packet(mPacketData.toByteArray(), mLinkSetup, frame.getTimestamp()));
            }
        }

        if(frame.isValid() && frame.isFinal())
        {
            mPacketData.reset();
            mPacketFrame = 0;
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
