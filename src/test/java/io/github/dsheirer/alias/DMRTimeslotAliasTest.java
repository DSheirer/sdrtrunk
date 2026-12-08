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

package io.github.dsheirer.alias;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.module.decode.dmr.identifier.DMRTalkgroup;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests matching DMR talkgroup aliases limited to a timeslot, using the timeslot that the DMR message processor sets on
 * the talkgroup identifier.
 */
public class DMRTimeslotAliasTest
{
    private static Alias alias(String name, int talkgroup, int timeslot, AliasList list)
    {
        Talkgroup id = new Talkgroup(Protocol.DMR, talkgroup);
        id.setTimeslot(timeslot);
        Alias alias = new Alias();
        alias.setName(name);
        alias.addAliasID(id);
        list.addAlias(alias);
        return alias;
    }

    private static DMRTalkgroup talkgroup(int value, int timeslot)
    {
        DMRTalkgroup talkgroup = new DMRTalkgroup(value);
        talkgroup.setTimeslot(timeslot);
        return talkgroup;
    }

    @Test
    void timeslotLimitedAliasesMatchTheirTimeslot()
    {
        AliasList list = new AliasList("test");
        Alias ops = alias("Fire Ops", 2000, 1, list);
        Alias tac = alias("Fire Tac", 2000, 2, list);

        assertEquals(List.of(ops), list.getAliases(talkgroup(2000, 1)));
        assertEquals(List.of(tac), list.getAliases(talkgroup(2000, 2)));
        assertTrue(list.getAliases(talkgroup(2000, 0)).isEmpty(), "No slot: only an Any Slot alias matches");
    }

    @Test
    void anySlotAliasIsTheFallback()
    {
        AliasList list = new AliasList("test");
        Alias any = alias("Any Slot", 2000, Talkgroup.ANY_TIMESLOT, list);
        Alias tac = alias("Fire Tac", 2000, 2, list);

        assertEquals(List.of(any), list.getAliases(talkgroup(2000, 1)));
        assertEquals(List.of(tac), list.getAliases(talkgroup(2000, 2)));
        assertEquals(List.of(any), list.getAliases(talkgroup(2000, 0)));
    }

    @Test
    void timeslotDoesNotChangeIdentifierEquality()
    {
        assertEquals(talkgroup(2000, 1), talkgroup(2000, 2));
    }
}
