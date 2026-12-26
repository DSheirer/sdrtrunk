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
package io.github.dsheirer.module.decode.p25.phase1;

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.config.AccessCodeFilter;
import io.github.dsheirer.module.decode.config.AccessCodeGate;
import io.github.dsheirer.module.decode.p25.identifier.APCO25Nac;
import io.github.dsheirer.module.decode.p25.phase1.message.P25P1Message;

/**
 * Applies a Network Access Code (NAC) filter to a P25 Phase 1 message stream.  Every P25 Phase 1 message carries the
 * NAC from its BCH error-corrected Network Identifier (NID).
 *
 * The NAC is trusted only when it was decoded from the message's own NID.  A NID that failed hard decoding can be
 * recovered with the help of the tracked (most often seen) NAC, either by a second BCH attempt with the tracked NAC
 * written into the NAC field or by soft decoding against the tracked NAC's codewords.  Either way the result carries
 * the tracked NAC even when a weak co-channel transmitter sent a different one, so those messages (and placeholder
 * messages, whose NAC carries over from the previous NID) follow the most recent trusted decision.
 *
 * NAC $F7E assigned to a receiver means the receiver opens on any NAC, and $F7F assigned to a repeater means it
 * repeats any NAC (TIA-102.BAAD-B 2.5).  No radio transmits either value, so an include filter that lists one of
 * them passes all traffic rather than none.
 */
public class P25P1NacGate extends AccessCodeGate
{
    public static final int NAC_RECEIVE_ANY = 0xF7E;
    public static final int NAC_REPEAT_ANY = 0xF7F;

    /**
     * Constructs an instance
     * @param filter to apply, or null to pass all messages
     */
    public P25P1NacGate(AccessCodeFilter filter)
    {
        super(acceptsAnyNac(filter) ? null : filter);
    }

    /**
     * Indicates if the filter is an active include filter that lists $F7E or $F7F, which accept any NAC.
     * @param filter to test, or null
     * @return true if the filter passes all traffic
     */
    public static boolean acceptsAnyNac(AccessCodeFilter filter)
    {
        return filter != null && filter.isActive() && filter.getMode() == AccessCodeFilter.Mode.INCLUDE &&
            (filter.getValueSet().contains(NAC_RECEIVE_ANY) || filter.getValueSet().contains(NAC_REPEAT_ANY));
    }

    @Override
    protected Integer getTrustedAccessCode(IMessage message)
    {
        if(message instanceof P25P1Message p25 && !p25.isNACAssisted() && p25.getNAC() instanceof APCO25Nac nac)
        {
            return nac.getValue();
        }

        return null;
    }
}
