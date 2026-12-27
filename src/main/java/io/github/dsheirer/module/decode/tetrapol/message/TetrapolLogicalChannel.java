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
 * TETRAPOL logical channels (PAS 0001-3-3).
 */
public enum TetrapolLogicalChannel
{
    BCH("BCH", "Broadcast Channel"),
    PCH("PCH", "Paging Channel"),
    RCH("RCH", "Random Access Answer Channel"),
    SDCH("SDCH", "Signalling and Data Channel"),
    SCH("SCH", "Traffic Signalling Channel"),
    SCH_TI("SCH_TI", "Traffic Signalling Channel (Talking Indication)"),
    VCH("VCH", "Voice Channel"),
    DCH("DCH", "Data Channel"),
    UNKNOWN("UNKNOWN", "Unknown");

    private final String mLabel;
    private final String mDescription;

    TetrapolLogicalChannel(String label, String description)
    {
        mLabel = label;
        mDescription = description;
    }

    public String getDescription()
    {
        return mDescription;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
