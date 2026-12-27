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
import io.github.dsheirer.module.decode.m17.coding.M17ChannelCoding;
import io.github.dsheirer.module.decode.m17.sync.M17SyncPattern;
import java.util.ArrayList;
import java.util.List;

/**
 * Decodes frames and creates the messages they carry.  Tracks the link setup of the current transmission, which
 * describes the content of the frames that follow it, and assembles it from the link information channel (LICH) of
 * stream frames when the link setup frame wasn't received or the metadata changes.
 */
public class M17MessageFactory
{
    private static final int LICH_CHUNK_LENGTH = 40;
    private static final int LICH_CHUNKS = 6;
    /**
     * Maximum corrected bits in the 272 stream (or 368 packet) coded bits of a valid frame.  These frames don't have a
     * CRC.  Decoding random bits corrects about an eighth of them.
     */
    private static final int MAXIMUM_STREAM_ERRORS = 22;
    private static final int MAXIMUM_PACKET_ERRORS = 28;
    private static final int MAXIMUM_UNCONFIRMED_PACKET_ERRORS = 18;
    private final CorrectedBinaryMessage[] mLichChunks = new CorrectedBinaryMessage[LICH_CHUNKS];
    private LinkSetup mLinkSetup;

    /**
     * Resets at the end of a transmission or a sync loss.
     */
    public void reset()
    {
        mLinkSetup = null;
        java.util.Arrays.fill(mLichChunks, null);
    }

    /**
     * Decodes a frame
     * @param pattern of the frame's sync
     * @param received soft bits of the frame payload, where a positive value favors a 1 bit
     * @param timestamp of the frame
     * @param confirmed true if the frame follows a valid frame.  A frame that doesn't is likely a false sync detection,
     * so it must pass stricter checks.
     * @return messages, where the final message is the frame's and is valid if the frame passed the error checks
     */
    public List<M17Message> create(M17SyncPattern pattern, float[] received, long timestamp, boolean confirmed)
    {
        float[] bits = M17ChannelCoding.deinterleave(received);

        return switch(pattern)
        {
            case LINK_SETUP -> List.of(createLinkSetup(bits, timestamp));
            case STREAM -> createStream(bits, timestamp, confirmed);
            case PACKET ->
            {
                CorrectedBinaryMessage message = M17ChannelCoding.decodePacket(bits);
                boolean valid = message.getCorrectedBitCount() <=
                    (confirmed ? MAXIMUM_PACKET_ERRORS : MAXIMUM_UNCONFIRMED_PACKET_ERRORS);
                yield List.of(new PacketFrame(message, timestamp, valid));
            }
            case BERT -> List.of(new BERTFrame(M17ChannelCoding.decodeBERT(bits), timestamp));
        };
    }

    private LinkSetup createLinkSetup(float[] bits, long timestamp)
    {
        LinkSetup linkSetup = new LinkSetup(M17ChannelCoding.decodeLinkSetup(bits), timestamp, false);

        if(linkSetup.isValid())
        {
            reset();
            mLinkSetup = linkSetup;
        }

        return linkSetup;
    }

    private List<M17Message> createStream(float[] bits, long timestamp, boolean confirmed)
    {
        List<M17Message> messages = new ArrayList<>();
        CorrectedBinaryMessage message = M17ChannelCoding.decodeStream(bits);
        CorrectedBinaryMessage lich = M17ChannelCoding.decodeLICH(bits);
        int chunk = lich != null ? lich.getInt(LICH_CHUNK_LENGTH, LICH_CHUNK_LENGTH + 2) : LICH_CHUNKS;
        boolean lichValid = chunk < LICH_CHUNKS;
        boolean valid = message.getCorrectedBitCount() <= MAXIMUM_STREAM_ERRORS && (confirmed || lichValid);

        if(valid && lichValid)
        {
            mLichChunks[chunk] = lich;
            LinkSetup linkSetup = assembleLinkSetup(timestamp);

            if(linkSetup != null)
            {
                mLinkSetup = linkSetup;
                messages.add(linkSetup);
            }
        }

        messages.add(new StreamFrame(message, mLinkSetup, timestamp, valid));
        return messages;
    }

    /**
     * Assembles the link setup once all chunks are received
     * @return link setup if it's valid and differs from the current link setup, otherwise null
     */
    private LinkSetup assembleLinkSetup(long timestamp)
    {
        CorrectedBinaryMessage message = new CorrectedBinaryMessage(M17ChannelCoding.LINK_SETUP_LENGTH);

        for(int chunk = 0; chunk < LICH_CHUNKS; chunk++)
        {
            CorrectedBinaryMessage lich = mLichChunks[chunk];

            if(lich == null)
            {
                return null;
            }

            message.load(chunk * LICH_CHUNK_LENGTH, LICH_CHUNK_LENGTH, lich.getLong(0, LICH_CHUNK_LENGTH - 1));
            message.incrementCorrectedBitCount(lich.getCorrectedBitCount());
        }

        LinkSetup linkSetup = new LinkSetup(message, timestamp, true);

        //When the CRC fails the chunks are from different versions of the link setup, or have an error.  Keep them, as
        //each new chunk replaces the oldest.
        if(!linkSetup.isValid() || (mLinkSetup != null && mLinkSetup.getMessage().equals(message)))
        {
            return null;
        }

        return linkSetup;
    }
}
