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

package io.github.dsheirer.module.decode.tetrapol.message;

/**
 * TETRAPOL message categories, used for message filtering.
 */
public enum TetrapolMessageType
{
    VOICE("Voice Frame"),
    LINK_CONTROL("Link Control"),
    STUFFING("Stuffing"),
    VOICE_CHANNEL_SIGNALLING("Voice Channel Signalling"),
    CIRCUIT_DATA_SIGNALLING("Circuit Data Signalling"),
    TRANSPORT("Transport"),
    PAGING("Paging"),
    RANDOM_ACCESS("Random Access Answer"),
    SYSTEM("System Information"),
    GROUP_CALL("Group Call"),
    INDIVIDUAL_CALL("Individual Call"),
    EMERGENCY("Emergency"),
    REGISTRATION("Registration"),
    DATA("Data"),
    CHANNEL_CONTROL("Channel Control"),
    SECURITY("Security"),
    OTHER("Other Signalling"),
    UNKNOWN("Unknown");

    private final String mLabel;

    TetrapolMessageType(String label)
    {
        mLabel = label;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
