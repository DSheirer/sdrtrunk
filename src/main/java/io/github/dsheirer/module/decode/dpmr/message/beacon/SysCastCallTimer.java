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
 * SYScast2/SYScast3 call timers (SYTYPE 0 and 1, clauses 5.5.32.2.1 and 5.5.32.2.2): MS to MS and emergency call timers (type 0), or packet data and line connected call timers (type 1).
 */
public class SysCastCallTimer extends SysCastMessage
{
    private static final IntField TIMER_1 = IntField.length6(5);
    private static final IntField TIMER_2 = IntField.length6(11);

    /**
     * Constructs an instance
     * @param message 17-bit SYScast field
     * @param timestamp of the frame
     * @param valid true if the field passed error detection
     * @param index of the field in the SYScast frame (0 - 2 for SYScast1 - SYScast3)
     */
    public SysCastCallTimer(CorrectedBinaryMessage message, long timestamp, boolean valid, int index)
    {
        super(message, timestamp, valid, index);
    }

    @Override
    public DPMRMessageType getMessageType()
    {
        return DPMRMessageType.SYSCAST_CALL_TIMER;
    }

    /**
     * Indicates the MS to MS and emergency call timers (true) or the packet data and line call timers (false).
     */
    public boolean isMSToMSTimers()
    {
        return getSysCastType(getMessage()) == TYPE_CALL_TIMER_MS_TO_MS;
    }

    /**
     * MS to MS call timer token (type 0) or packet data call timer token (type 1)
     */
    public int getTimer1()
    {
        return getMessage().getInt(TIMER_1);
    }

    /**
     * Emergency call timer token (type 0) or line connected call timer token (type 1)
     */
    public int getTimer2()
    {
        return getMessage().getInt(TIMER_2);
    }

    @Override
    public String toString()
    {
        StringBuilder sb = getMessageBuilder();

        if(isMSToMSTimers())
        {
            sb.append(" MS-MS:").append(CallTimer.format(getTimer1())).append(" EMERGENCY:")
                .append(CallTimer.format(getTimer2()));
        }
        else
        {
            sb.append(" DATA:").append(CallTimer.format(getTimer1())).append(" LINE:")
                .append(CallTimer.format(getTimer2()));
        }

        return sb.toString();
    }
}
