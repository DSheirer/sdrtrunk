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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.dgps.message.CmrMessage;
import io.github.dsheirer.module.decode.dgps.message.DgpsFrame;
import io.github.dsheirer.module.decode.hdlc.HdlcFramer;
import io.github.dsheirer.module.decode.hdlc.NRZIDecoder;
import io.github.dsheirer.sample.Listener;
import java.util.List;

/**
 * Frames the symbols of each of the demodulator's clock phases and creates a message for each transmission.
 *
 * A single assembler is shared by the phases, since different phases may recover the successive pages of a reference
 * station's position.
 */
class DgpsMessageFramer
{
    private static final int PHASES = DgpsDemodulator.PHASES;
    /* Shortest HDLC frame to check, including the FCS */
    private static final int MINIMUM_FRAME_OCTETS = 9;
    /* The line code compares levels two symbols apart */
    private static final int LINE_CODE_DELAY = 2;

    private final Listener<IMessage> mMessageListener;
    private final NRZIDecoder[] mLineDecoders = new NRZIDecoder[PHASES];
    private final HdlcFramer[] mFramers = new HdlcFramer[PHASES];
    private final DgpsMessageAssembler mAssembler = new DgpsMessageAssembler();
    private long mTick;
    private long mLastMatch = -PHASES * 2;
    private long mTimestamp;

    /**
     * Constructs an instance
     * @param messageListener to receive the messages
     */
    DgpsMessageFramer(Listener<IMessage> messageListener)
    {
        mMessageListener = messageListener;

        for(int x = 0; x < PHASES; x++)
        {
            mLineDecoders[x] = new NRZIDecoder(LINE_CODE_DELAY);
            mFramers[x] = new HdlcFramer(MINIMUM_FRAME_OCTETS);
        }
    }

    /**
     * Sets the timestamp for messages, from the current sample buffer
     */
    void setTimestamp(long timestamp)
    {
        mTimestamp = timestamp;
    }

    /**
     * Processes the symbol for the next clock phase
     */
    void process(boolean symbol)
    {
        int phase = (int)(mTick % PHASES);
        BinaryMessage content = mFramers[phase].process(mLineDecoders[phase].decode(symbol));

        //Adjacent clock phases often recover the same frame.  Report it only once.
        if(content != null && mTick - mLastMatch > PHASES)
        {
            DgpsFrame frame = new DgpsFrame(content);
            List<CmrMessage> records = frame.getMessages();

            if(!records.isEmpty())
            {
                mLastMatch = mTick;
                mMessageListener.receive(mAssembler.assemble(frame, records, mTimestamp));
            }
        }

        mTick++;
    }
}
