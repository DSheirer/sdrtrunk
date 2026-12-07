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

package io.github.dsheirer.module.decode.dmr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.dmr.identifier.DMRTalkgroup;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests that a channel grant's talkgroup is tagged with the granted channel's timeslot while the grant collection stays
 * at timeslot 0, so that the traffic channel doesn't apply the grant identifiers to one of its timeslots.
 */
public class DMRTrafficChannelManagerTimeslotTest
{
    @Test
    void grantTalkgroupTaggedWithGrantedTimeslot()
    {
        IdentifierCollection grant = new IdentifierCollection(List.<Identifier>of(new DMRTalkgroup(200)));
        IdentifierCollection tagged = DMRTrafficChannelManager.tagTimeslot(grant, 2);

        assertEquals(0, tagged.getTimeslot());
        Identifier talkgroup = tagged.getIdentifier(IdentifierClass.USER, Form.TALKGROUP, Role.TO);
        assertEquals(2, ((DMRTalkgroup)talkgroup).getTimeslot());
        assertEquals(200, ((DMRTalkgroup)talkgroup).getValue());
    }

    @Test
    void controlChannelTimeslotReplacedByGrantedTimeslot()
    {
        IdentifierCollection grant = new IdentifierCollection(List.<Identifier>of(new DMRTalkgroup(200).withTimeslot(1)));
        IdentifierCollection tagged = DMRTrafficChannelManager.tagTimeslot(grant, 2);

        Identifier talkgroup = tagged.getIdentifier(IdentifierClass.USER, Form.TALKGROUP, Role.TO);
        assertEquals(2, ((DMRTalkgroup)talkgroup).getTimeslot());
    }
}
