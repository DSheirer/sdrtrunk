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

package io.github.dsheirer.module.decode.edacs.type;

/**
 * Voice mode for EDACS traffic channels.
 */
public enum VoiceMode
{
    /**
     * Analog FM voice
     */
    ANALOG("Analog (NBFM)"),

    /**
     * ProVoice digital voice
     */
    PROVOICE("ProVoice (Digital)"),

    /**
     * Analog or ProVoice, as the channel grant indicates
     */
    AUTO("Auto (Analog/Digital by grant)");

    private final String mLabel;

    VoiceMode(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
