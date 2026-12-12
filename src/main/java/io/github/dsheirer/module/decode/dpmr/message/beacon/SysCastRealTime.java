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

package io.github.dsheirer.module.decode.dpmr.message.beacon;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dpmr.message.CallTimer;
import io.github.dsheirer.module.decode.dpmr.message.DPMRMessageType;

/**
 * SYScast2/SYScast3 real time (SYTYPE 2, clause 5.5.32.2.3): day of week and UTC hours (RTFMT = 0) or UTC minutes and seconds (RTFMT = 1).
 */
public class SysCastRealTime extends SysCastMessage
{
    private static final int FORMAT = 3;
    private static final IntField DAY_OF_WEEK = IntField.length3(9);
    private static final IntField HOURS = IntField.length5(12);
    private static final IntField MINUTES = IntField.length6(5);
    private static final IntField SECONDS = IntField.length6(11);

    /**
     * Constructs an instance
     * @param message 17-bit SYScast field
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    public SysCastRealTime(CorrectedBinaryMessage message, long timestamp, boolean valid, int index)
    {
        super(message, timestamp, valid, index);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SYSCAST_REAL_TIME;
    }

    /**
     * Indicates if this field carries the minutes and seconds (true) or the day of week and hours (false).
     */
    public boolean isMinutesSeconds()
    {
        return getMessage().get(FORMAT);
    }

    /**
     * Day of week (1 = Sunday - 7 = Saturday, 0 = not broadcast)
     */
    public int getDayOfWeek()
    {
        return getMessage().getInt(DAY_OF_WEEK);
    }

    /**
     * UTC hours (24 = not broadcast)
     */
    public int getHours()
    {
        return getMessage().getInt(HOURS);
    }

    /**
     * UTC minutes (60 = not broadcast)
     */
    public int getMinutes()
    {
        return getMessage().getInt(MINUTES);
    }

    /**
     * UTC seconds (60 = not broadcast)
     */
    public int getSeconds()
    {
        return getMessage().getInt(SECONDS);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(isMinutesSeconds())
        {
            sb.append(String.format(" UTC MINUTES:%02d SECONDS:%02d", getMinutes(), getSeconds()));
        }
        else
        {
            sb.append(" DAY:").append(CallTimer.getDayOfWeek(getDayOfWeek())).append(" UTC HOUR:").append(getHours());
        }

        return sb.toString();
    }
}
