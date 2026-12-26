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

package io.github.dsheirer.module.decode.dpmr.message;

/**
 * Communications mode (M) field (clause 5.5.7): the content of the traffic channel payload, or the requested service.
 */
public enum CommunicationMode
{
    VOICE("VOICE", true),
    VOICE_SLOW_DATA("VOICE+SLOW DATA", true),
    DATA_TYPE_1("DATA TYPE 1", false),
    DATA_TYPE_2("DATA TYPE 2", false),
    DATA_TYPE_3("PACKET DATA (TYPE 3)", false),
    VOICE_ATTACHED_DATA("VOICE+ATTACHED DATA", true),
    MESSAGE_INFORMATION_SERVICE("SERVICE DEFINED BY MI", false),
    RESERVED("RESERVED", false);

    private final String mLabel;
    private final boolean mVoice;

    CommunicationMode(String label, boolean voice)
    {
        mLabel = label;
        mVoice = voice;
    }

    /**
     * Indicates if the payload carries voice.
     */
    public boolean isVoice()
    {
        return mVoice;
    }

    /**
     * Lookup the mode from the 3-bit field value.
     */
    public static CommunicationMode fromValue(int value)
    {
        return values()[value & 0x7];
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
