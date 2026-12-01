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

package io.github.dsheirer.module.decode.tetra.message.mac;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.mle.DMleSysinfoDa;

/**
 * SYSINFO-DA broadcast PDU for direct access (QAM) carriers.  Note: QAM channels are not demodulated by this decoder.
 */
public class MacSysinfoDa extends MacMessage
{
    private static final IntField BANDWIDTH = IntField.range(4, 6);
    private static final IntField MAIN_CARRIER = IntField.range(7, 18);
    private static final IntField FREQUENCY_BAND = IntField.range(19, 22);
    private static final IntField OFFSET = IntField.range(23, 24);
    private static final int MLE_START = 138;

    public MacSysinfoDa(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    public int getBandwidth()
    {
        return getInt(BANDWIDTH);
    }

    public int getMainCarrier()
    {
        return getInt(MAIN_CARRIER);
    }

    public int getFrequencyBand()
    {
        return getInt(FREQUENCY_BAND);
    }

    public int getOffset()
    {
        return getInt(OFFSET);
    }

    public DMleSysinfoDa getMleSysinfo()
    {
        return new DMleSysinfoDa(getRemainder(MLE_START), getContext());
    }

    @Override
    public String getPduName()
    {
        return "SYSINFO-DA";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        sb.append(" MAIN CARRIER:").append(getMainCarrier()).append(" BAND:").append(getFrequencyBand());
    }
}
