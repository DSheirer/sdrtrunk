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
import java.util.List;

/**
 * Stream frame: 40 milliseconds of voice and/or data
 */
public class StreamFrame extends M17Message
{
    private static final int END_OF_STREAM = 0;
    private static final int PAYLOAD = 16;
    private static final int PAYLOAD_LENGTH = 128;
    //Frame numbers of the authentication and signature frames at the end of a signed stream
    private static final int FIRST_SIGNATURE_FRAME = 0x7FFB;
    private final LinkSetup mLinkSetup;

    /**
     * Constructs an instance
     * @param message with 144 bits
     * @param linkSetup of the transmission, or null when it isn't known yet, following a late entry
     * @param timestamp of the frame
     * @param valid true if the frame passed the error checks
     */
    public StreamFrame(CorrectedBinaryMessage message, LinkSetup linkSetup, long timestamp, boolean valid)
    {
        super(message, timestamp, valid);
        mLinkSetup = linkSetup;
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.STREAM;
    }

    /**
     * Link setup of the transmission, or null
     */
    public LinkSetup getLinkSetup()
    {
        return mLinkSetup;
    }

    /**
     * Frame number, starting from zero
     */
    public int getFrameNumber()
    {
        return getMessage().getInt(1, 15);
    }

    /**
     * Indicates if this is the final frame of the transmission
     */
    public boolean isEndOfStream()
    {
        return getMessage().get(END_OF_STREAM);
    }

    /**
     * Indicates if this frame carries part of the digital signature, instead of voice or data.
     */
    public boolean isSignature()
    {
        return mLinkSetup != null && mLinkSetup.isSigned() && getFrameNumber() >= FIRST_SIGNATURE_FRAME;
    }

    /**
     * Indicates if this frame carries unencrypted voice
     */
    public boolean hasAudio()
    {
        return isValid() && mLinkSetup != null && mLinkSetup.isVoice() && !mLinkSetup.isEncrypted() && !isSignature();
    }

    /**
     * Payload: two Codec 2 3200 frames for voice, or a Codec 2 1600 frame and 64 bits of data for voice and data
     * @return 16 bytes
     */
    public byte[] getPayload()
    {
        return getMessage().getSubMessage(PAYLOAD, PAYLOAD + PAYLOAD_LENGTH).getBytes();
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mLinkSetup != null ? mLinkSetup.getIdentifiers() : super.getIdentifiers();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(mLinkSetup == null)
        {
            sb.append("STREAM");
        }
        else if(isSignature())
        {
            sb.append("SIGNATURE");
        }
        else
        {
            sb.append(mLinkSetup.isEncrypted() ? "ENCRYPTED " : "").append(mLinkSetup.getDataType());
        }

        sb.append(" FRAME:").append(getFrameNumber());

        if(isEndOfStream())
        {
            sb.append(" END OF STREAM");
        }

        sb.append(" ").append(getMessage().getSubMessage(PAYLOAD, PAYLOAD + PAYLOAD_LENGTH).toHexString());
        return sb.toString();
    }
}
