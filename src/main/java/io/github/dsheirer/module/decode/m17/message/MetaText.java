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
 * Text message assembled from the metadata fields of one or more link setup messages.
 */
public class MetaText extends M17Message
{
    private final String mText;
    private final LinkSetup mLinkSetup;

    /**
     * Constructs an instance
     * @param text of the message
     * @param linkSetup that carried the final block of the text
     */
    public MetaText(String text, LinkSetup linkSetup)
    {
        super(new CorrectedBinaryMessage(linkSetup.getMessage()), linkSetup.getTimestamp(), true);
        mText = text;
        mLinkSetup = linkSetup;
    }

    @Override
    public M17MessageType getMessageType()
    {
        return M17MessageType.TEXT;
    }

    public String getText()
    {
        return mText;
    }

    public LinkSetup getLinkSetup()
    {
        return mLinkSetup;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return mLinkSetup != null ? mLinkSetup.getIdentifiers() : super.getIdentifiers();
    }

    @Override
    public String toString()
    {
        return "TEXT FM:" + mLinkSetup.getSource() + ": " + mText;
    }
}
