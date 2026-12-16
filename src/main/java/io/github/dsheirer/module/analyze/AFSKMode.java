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

package io.github.dsheirer.module.analyze;

/**
 * Tone pairs in FM audio. A match identifies the waveform, not the protocol using it.
 */
public enum AFSKMode
{
    BELL_202("Bell 202 Modem", 1200, 1200, 2200),
    V23_MODE_1("V.23 Mode 1", 600, 1300, 1700),
    V23_MODE_2("V.23 Mode 2", 1200, 1300, 2100),
    V23_BACKWARD("V.23 Backward Channel", 75, 390, 450),
    FFSK_1200("1200 Baud FFSK", 1200, 1200, 1800);

    final String label;
    final int baud;
    final int mark;
    final int space;

    AFSKMode(String label, int baud, int mark, int space)
    {
        this.label = label;
        this.baud = baud;
        this.mark = mark;
        this.space = space;
    }

    /**
     * Candidate name of the mode
     */
    public String getLabel()
    {
        return label;
    }

    public static boolean isModem(String name)
    {
        for(AFSKMode mode: values())
        {
            if(mode.label.equals(name))
            {
                return true;
            }
        }

        return false;
    }
}
