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

package io.github.dsheirer.module.decode.tetra.message.dmo;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * DMO DM-SETUP PRES: circuit mode call set-up with presence check
 */
public class DmSetupPresence extends DmMessage
{
    private static final IntField POWER_CLASS = IntField.range(3, 5);
    private static final int POWER_CONTROL_ALLOWED = 6;
    private static final int DUAL_WATCH_SYNCHRONIZATION = 9;
    private static final int TWO_FREQUENCY_CALL = 10;
    private static final IntField CIRCUIT_MODE_TYPE = IntField.range(11, 14);
    private static final IntField PRIORITY_LEVEL = IntField.range(19, 20);
    private static final int END_TO_END_ENCRYPTED = 21;
    private static final int GROUP_CALL_FLAG = 22;
    private static final int EXTERNAL_SOURCE = 23;

    public DmSetupPresence(CorrectedBinaryMessage message, TetraContext context, DmAddressing addressing)
    {
        super(message, context, addressing);
    }

    public int getPowerClass()
    {
        return getInt(POWER_CLASS);
    }

    public boolean isPowerControlAllowed()
    {
        return getMessage().get(POWER_CONTROL_ALLOWED);
    }

    public boolean isDualWatchSynchronization()
    {
        return getMessage().get(DUAL_WATCH_SYNCHRONIZATION);
    }

    public boolean isTwoFrequencyCall()
    {
        return getMessage().get(TWO_FREQUENCY_CALL);
    }

    public int getCircuitModeType()
    {
        return getInt(CIRCUIT_MODE_TYPE);
    }

    public int getPriorityLevel()
    {
        return getInt(PRIORITY_LEVEL);
    }

    public boolean isEndToEndEncrypted()
    {
        return getMessage().get(END_TO_END_ENCRYPTED);
    }

    public boolean isGroupCallFlag()
    {
        return getMessage().get(GROUP_CALL_FLAG);
    }

    public boolean isExternalSource()
    {
        return getMessage().get(EXTERNAL_SOURCE);
    }

    @Override
    public boolean isGroupCall()
    {
        return isGroupCallFlag();
    }

    @Override
    public String getPduName()
    {
        return "DM-SETUP PRES";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);
        sb.append(" POWER CLASS:").append(getPowerClass());

        if(isPowerControlAllowed())
        {
            sb.append(" POWER CONTROL ALLOWED");
        }

        if(isDualWatchSynchronization())
        {
            sb.append(" DUAL WATCH SYNCHRONIZATION");
        }

        if(isTwoFrequencyCall())
        {
            sb.append(" TWO FREQUENCY CALL");
        }

        sb.append(" CIRCUIT MODE TYPE:").append(getCircuitModeType());
        sb.append(" PRIORITY LEVEL:").append(getPriorityLevel());

        if(isEndToEndEncrypted())
        {
            sb.append(" END TO END ENCRYPTED");
        }

        if(isGroupCallFlag())
        {
            sb.append(" GROUP CALL FLAG");
        }

        if(isExternalSource())
        {
            sb.append(" EXTERNAL SOURCE");
        }
    }
}
