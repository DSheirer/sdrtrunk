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

package io.github.dsheirer.module.decode.tetra.message.cmce;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import io.github.dsheirer.module.decode.tetra.message.type.BasicServiceInformation;

/**
 * Uplink CMCE U-CONNECT
 */
public class UConnect extends CmceMessage
{
    private static final int HOOK_SIGNALLING = 19;
    private static final int DUPLEX = 20;
    private static final IntField BASIC_SERVICE_INFORMATION = IntField.range(0, 7);
    private static final IntField[] TYPE_2_FIELDS = {BASIC_SERVICE_INFORMATION};

    public UConnect(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 21;
    }

    @Override
    protected IntField[] getType2Fields()
    {
        return TYPE_2_FIELDS;
    }

    public boolean isHookSignalling()
    {
        return getMessage().get(HOOK_SIGNALLING);
    }

    public boolean isDuplex()
    {
        return getMessage().get(DUPLEX);
    }

    public boolean hasBasicServiceInformation()
    {
        return has(BASIC_SERVICE_INFORMATION);
    }

    public int getBasicServiceInformationValue()
    {
        return optional(BASIC_SERVICE_INFORMATION);
    }

    public BasicServiceInformation getBasicServiceInformation()
    {
        return new BasicServiceInformation(getBasicServiceInformationValue());
    }

    @Override
    public String getPduName()
    {
        return "U-CONNECT";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isHookSignalling())
        {
            sb.append(" HOOK SIGNALLING");
        }

        if(isDuplex())
        {
            sb.append(" DUPLEX");
        }

        if(hasBasicServiceInformation())
        {
            sb.append(" ").append(getBasicServiceInformation());
        }

        describeElements(sb);
    }
}
