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

package io.github.dsheirer.module.decode.tetra.message.filter;

import io.github.dsheirer.filter.Filter;
import io.github.dsheirer.filter.FilterElement;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.tetra.message.CmceMessage;
import io.github.dsheirer.module.decode.tetra.message.MleMessage;
import io.github.dsheirer.module.decode.tetra.message.MmMessage;
import io.github.dsheirer.module.decode.tetra.message.SndcpMessage;
import io.github.dsheirer.module.decode.tetra.message.TetraMessage;
import io.github.dsheirer.module.decode.tetra.message.dmo.DmMessage;
import io.github.dsheirer.module.decode.tetra.message.llc.LlcMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssign;
import io.github.dsheirer.module.decode.tetra.message.mac.AccessAssignFrame18;
import io.github.dsheirer.module.decode.tetra.message.mac.MacAccessDefine;
import io.github.dsheirer.module.decode.tetra.message.mac.MacMessage;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSync;
import io.github.dsheirer.module.decode.tetra.message.mac.MacSysinfo;
import io.github.dsheirer.module.decode.tetra.message.mac.MacTraffic;
import io.github.dsheirer.module.decode.tetra.message.sds.SdsMessage;
import java.util.function.Function;

/**
 * Filters TETRA messages by protocol layer
 */
public class TetraMessageFilter extends Filter<IMessage,String>
{
    private static final String CMCE = "CMCE Call Control & SDS";
    private static final String MM = "Mobility Management";
    private static final String MLE = "MLE";
    private static final String SNDCP = "Packet Data (SNDCP)";
    private static final String SDS = "Short Data Content";
    private static final String DMO = "Direct Mode (DMO)";
    private static final String LLC = "LLC";
    private static final String BROADCAST = "MAC Broadcast";
    private static final String ACCESS_ASSIGN = "MAC Access Assignment";
    private static final String TRAFFIC = "MAC Traffic";
    private static final String MAC = "MAC Signalling";
    private static final String OTHER = "Other";

    public TetraMessageFilter()
    {
        super("TETRA Messages");

        for(String key: new String[]{CMCE, MM, MLE, SNDCP, SDS, DMO, LLC, BROADCAST, ACCESS_ASSIGN, TRAFFIC, MAC,
            OTHER})
        {
            add(new FilterElement<>(key));
        }
    }

    @Override
    public Function<IMessage,String> getKeyExtractor()
    {
        return message -> switch(message)
        {
            case CmceMessage ignored -> CMCE;
            case MmMessage ignored -> MM;
            case MleMessage ignored -> MLE;
            case SndcpMessage ignored -> SNDCP;
            case SdsMessage ignored -> SDS;
            case DmMessage ignored -> DMO;
            case LlcMessage ignored -> LLC;
            case MacSync ignored -> BROADCAST;
            case MacSysinfo ignored -> BROADCAST;
            case MacAccessDefine ignored -> BROADCAST;
            case AccessAssign ignored -> ACCESS_ASSIGN;
            case AccessAssignFrame18 ignored -> ACCESS_ASSIGN;
            case MacTraffic ignored -> TRAFFIC;
            case MacMessage ignored -> MAC;
            default -> OTHER;
        };
    }

    @Override
    public boolean canProcess(IMessage message)
    {
        return message instanceof TetraMessage && super.canProcess(message);
    }
}
