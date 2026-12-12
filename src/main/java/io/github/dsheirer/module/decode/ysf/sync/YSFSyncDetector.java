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

package io.github.dsheirer.module.decode.ysf.sync;

import io.github.dsheirer.dsp.c4fm.DibitSyncDetector;

/**
 * YSF frame sync pattern: 40 bits (20 symbols) 0xD471C9634D.
 */
public abstract class YSFSyncDetector extends DibitSyncDetector
{
    public static final long SYNC_PATTERN = 0xD471C9634DL;
    public static final int SYNC_DIBIT_LENGTH = 20;

    /**
     * Constructs an instance
     */
    public YSFSyncDetector()
    {
        super(SYNC_PATTERN, SYNC_DIBIT_LENGTH);
    }
}
