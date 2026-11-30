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

package io.github.dsheirer.module.decode.moto.message;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.message.Message;
import io.github.dsheirer.module.decode.moto.type.CallType;
import io.github.dsheirer.module.decode.moto.type.MotorolaTypeIIMessageType;
import io.github.dsheirer.protocol.Protocol;
import java.util.Collections;
import java.util.List;

/**
 * Base Motorola Type II control channel message.
 *
 * A message is one, two or three outbound signalling words (OSW).  The words are held as received and each message
 * class parses its fields from them.  The meaning of the address, group flag and command of a word differs by message.
 *
 * The message layouts are from OP25 tk_smartnet.py (boatbod/op25).
 */
public abstract class MotorolaTypeIIMessage extends Message
{
    private final OutboundSignallingWord[] mWords;

    /**
     * Constructs an instance
     * @param timestamp for the message
     * @param words of the message, in the order received
     */
    protected MotorolaTypeIIMessage(long timestamp, OutboundSignallingWord... words)
    {
        super(timestamp);
        mWords = words;
    }

    /**
     * Message type
     */
    public abstract MotorolaTypeIIMessageType getMessageType();

    /**
     * Number of words in this message
     */
    public int getWordCount()
    {
        return mWords.length;
    }

    /**
     * Word of this message
     * @param index of the word, where 0 is the first word received
     */
    public OutboundSignallingWord getWord(int index)
    {
        return mWords[index];
    }

    @Override
    public boolean isValid()
    {
        for(OutboundSignallingWord word : mWords)
        {
            if(!word.isValid())
            {
                return false;
            }
        }

        return true;
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.MOTOROLA_TYPE_II;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return Collections.emptyList();
    }

    /**
     * Creates a string builder that starts with the message type.
     */
    protected StringBuilder getMessageBuilder()
    {
        return new StringBuilder(getMessageType().toString().toUpperCase());
    }

    /**
     * Appends the call options of a group call, when there are any.
     * @param sb to append to
     * @param callOptions description, which is empty for a normal clear call
     */
    protected static void appendCallOptions(StringBuilder sb, String callOptions)
    {
        if(!callOptions.isEmpty())
        {
            sb.append(" ").append(callOptions);
        }
    }

    /**
     * Talkgroup value of a talkgroup address, without the status bits.
     */
    protected static int toTalkgroup(int address)
    {
        return CallType.getTalkgroup(address);
    }

    /**
     * Formats a system ID
     */
    protected static String formatSystem(int system)
    {
        return String.format("%04X", system);
    }
}
