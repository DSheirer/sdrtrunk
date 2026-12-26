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

package io.github.dsheirer.module.decode.tetrapol;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolLogicalChannel;
import io.github.dsheirer.module.decode.tetrapol.message.TetrapolMessage;
import io.github.dsheirer.module.decode.tetrapol.message.VoiceFrame;
import io.github.dsheirer.module.decode.tetrapol.phy.Frame;
import io.github.dsheirer.module.decode.tetrapol.phy.FrameType;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Channel type identification from voice frames, and the channel labels of the messages.
 */
public class ChannelProcessorTest
{
    private ChannelProcessor mChannelProcessor;
    private List<IMessage> mMessages;

    @BeforeEach
    public void setup()
    {
        mChannelProcessor = new ChannelProcessor();
        mMessages = new ArrayList<>();
        mChannelProcessor.setMessageListener(mMessages::add);
    }

    private static Frame voice()
    {
        return new Frame(FrameType.VOICE, new boolean[Frame.VOICE_PAYLOAD_LENGTH], true, 0, 0, 1);
    }

    private static Frame invalidData()
    {
        return new Frame(FrameType.DATA, new boolean[Frame.DATA_PAYLOAD_LENGTH], false, 0, 0, 1);
    }

    private long voiceFrameCount()
    {
        return mMessages.stream().filter(VoiceFrame.class::isInstance).count();
    }

    @Test
    public void isolatedVoiceFramesDontIdentifyTrafficChannel()
    {
        //False voice passes among frames that fail the data check
        for(int x = 0; x < 50; x++)
        {
            mChannelProcessor.process(voice());
            mChannelProcessor.process(voice());
            mChannelProcessor.process(invalidData());
        }

        assertEquals(ChannelProcessor.ChannelType.UNKNOWN, mChannelProcessor.getChannelType());
        assertEquals(0, voiceFrameCount());
    }

    @Test
    public void consecutiveVoiceFramesIdentifyTrafficChannel()
    {
        mChannelProcessor.process(voice());
        mChannelProcessor.process(voice());
        assertEquals(0, voiceFrameCount(), "Voice frames are held until the channel is identified");

        mChannelProcessor.process(voice());
        assertEquals(ChannelProcessor.ChannelType.TRAFFIC, mChannelProcessor.getChannelType());
        assertEquals(3, voiceFrameCount(), "Held voice frames are released once the channel is identified");

        //Once identified, an isolated voice frame is dispatched
        mChannelProcessor.process(invalidData());
        mChannelProcessor.process(voice());
        assertEquals(4, voiceFrameCount());

        for(IMessage message : mMessages)
        {
            if(message instanceof VoiceFrame voiceFrame)
            {
                assertEquals(ChannelProcessor.ChannelType.TRAFFIC, voiceFrame.getChannelType());
                assertEquals(TetrapolLogicalChannel.VCH, voiceFrame.getLogicalChannel());
                assertTrue(voiceFrame.toString().startsWith("TRAFFIC VCH "), voiceFrame.toString());
            }
        }
    }

    @Test
    public void invalidDataFramesAreLabelledWithLogicalChannel()
    {
        //An unidentified channel routes the data frames to the traffic signalling channel
        for(int x = 0; x < 20; x++)
        {
            mChannelProcessor.process(invalidData());
        }

        for(IMessage message : mMessages)
        {
            if(message instanceof TetrapolMessage tetrapol)
            {
                assertEquals(ChannelProcessor.ChannelType.UNKNOWN, tetrapol.getChannelType());
                assertTrue(tetrapol.toString().startsWith("UNKNOWN SCH"), tetrapol.toString());
            }
        }
    }

    @Test
    public void dataChannelFramesAreLabelledAsDataChannel()
    {
        //A data channel that the control channel announced keeps its type, also after a reset
        mChannelProcessor.setDataChannel(true);
        mChannelProcessor.reset();

        for(int x = 0; x < 20; x++)
        {
            mChannelProcessor.process(invalidData());
        }

        assertEquals(ChannelProcessor.ChannelType.DATA, mChannelProcessor.getChannelType());

        for(IMessage message : mMessages)
        {
            if(message instanceof TetrapolMessage tetrapol)
            {
                assertEquals(TetrapolLogicalChannel.DCH, tetrapol.getLogicalChannel());
                assertTrue(tetrapol.toString().startsWith("DATA DCH"), tetrapol.toString());
            }
        }
    }

    @Test
    public void voiceFramesCountMissedFrames()
    {
        for(int x = 0; x < 3; x++)
        {
            mChannelProcessor.process(voice());
        }

        mChannelProcessor.process(invalidData());
        mChannelProcessor.process(invalidData());
        mChannelProcessor.process(voice());
        mChannelProcessor.process(voice());
        mChannelProcessor.syncLost();
        mChannelProcessor.process(invalidData());
        mChannelProcessor.process(voice());

        assertEquals(List.of(0, 0, 0, 2, 0, 0), mMessages.stream().filter(VoiceFrame.class::isInstance)
            .map(message -> ((VoiceFrame)message).getMissedFrames()).toList());
    }
}
