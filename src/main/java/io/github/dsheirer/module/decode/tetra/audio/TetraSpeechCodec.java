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

package io.github.dsheirer.module.decode.tetra.audio;

/**
 * Speech codec carried on a TETRA speech traffic channel (TCH/S).  The air interface doesn't identify the codec: the
 * TETRA codec (ACELP, EN 300 395-2) is the standard speech service and AMR is a proprietary encoded speech service, so
 * the codec is a channel configuration choice.
 */
public enum TetraSpeechCodec
{
    ACELP("ACELP", "TETRA ACELP (Standard)"),
    AMR("AMR", "AMR 4.75 kbps");

    private final String mJmbeCodecName;
    private final String mLabel;

    TetraSpeechCodec(String jmbeCodecName, String label)
    {
        mJmbeCodecName = jmbeCodecName;
        mLabel = label;
    }

    /**
     * Name of the codec in the JMBE audio library (version 3.1.0 or later)
     */
    public String getJmbeCodecName()
    {
        return mJmbeCodecName;
    }

    @Override
    public String toString()
    {
        return mLabel;
    }
}
