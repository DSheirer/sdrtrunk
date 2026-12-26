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

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Queue of outbound signalling words (OSW) that the message factory assembles messages from.  The oldest word is first.
 */
public class OswQueue
{
    private final Deque<OutboundSignallingWord> mWords = new ArrayDeque<>();

    /**
     * Adds the word to the end of the queue.
     * @param word received, or the missed word marker
     */
    public void add(OutboundSignallingWord word)
    {
        mWords.addLast(word);
    }

    /**
     * Returns a word to the front of the queue.
     * @param word that was removed and not used
     */
    public void addFirst(OutboundSignallingWord word)
    {
        mWords.addFirst(word);
    }

    /**
     * Removes and returns the oldest word.
     */
    public OutboundSignallingWord remove()
    {
        return mWords.removeFirst();
    }

    /**
     * Returns the oldest word without removing it.
     */
    public OutboundSignallingWord peek()
    {
        return mWords.peekFirst();
    }

    /**
     * Removes missed word markers from the front of the queue.
     */
    public void removeLeadingMissed()
    {
        while(mWords.peekFirst() == OutboundSignallingWord.MISSED)
        {
            mWords.removeFirst();
        }
    }

    /**
     * Number of words in the queue
     */
    public int size()
    {
        return mWords.size();
    }

    /**
     * Removes all words.
     */
    public void clear()
    {
        mWords.clear();
    }
}
