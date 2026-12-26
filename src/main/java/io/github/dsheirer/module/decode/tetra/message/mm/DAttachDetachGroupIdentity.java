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

package io.github.dsheirer.module.decode.tetra.message.mm;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraContext;

/**
 * Downlink MM D-ATTACH/DETACH GROUP IDENTITY: group affiliation changes from the infrastructure
 */
public class DAttachDetachGroupIdentity extends MmMessage
{
    private static final int GROUP_IDENTITY_REPORT = 4;
    private static final int ACKNOWLEDGEMENT_REQUEST = 5;
    private static final int DETACH_ALL_THEN_ATTACH = 6;

    public DAttachDetachGroupIdentity(CorrectedBinaryMessage message, TetraContext context)
    {
        super(message, context);
    }

    @Override
    protected int getOptionalStart()
    {
        return 7;
    }

    public boolean isGroupIdentityReport()
    {
        return getMessage().get(GROUP_IDENTITY_REPORT);
    }

    public boolean isAcknowledgementRequest()
    {
        return getMessage().get(ACKNOWLEDGEMENT_REQUEST);
    }

    public boolean isDetachAllThenAttach()
    {
        return getMessage().get(DETACH_ALL_THEN_ATTACH);
    }

    @Override
    public String getPduName()
    {
        return "D-ATTACH/DETACH GROUP IDENTITY";
    }

    @Override
    protected void describe(StringBuilder sb)
    {
        super.describe(sb);

        if(isGroupIdentityReport())
        {
            sb.append(" GROUP IDENTITY REPORT");
        }

        if(isAcknowledgementRequest())
        {
            sb.append(" ACKNOWLEDGEMENT REQUEST");
        }

        if(isDetachAllThenAttach())
        {
            sb.append(" DETACH ALL THEN ATTACH");
        }

        describeElements(sb);
    }
}
