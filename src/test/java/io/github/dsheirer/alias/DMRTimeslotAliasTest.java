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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.talkgroup.DMRTimeslotTalkgroup;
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
        Talkgroup id = timeslot > 0 ? new DMRTimeslotTalkgroup(talkgroup, timeslot) : new Talkgroup(Protocol.DMR, talkgroup);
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
        Alias any = alias("Any Slot", 2000, 0, list);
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

    @Test
    void timeslotTalkgroupRoundTripsThroughPlaylistXml() throws Exception
    {
        XmlMapper mapper = new XmlMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        String xml = mapper.writeValueAsString(new DMRTimeslotTalkgroup(2000, 2));
        AliasID restored = mapper.readValue(xml, AliasID.class);

        DMRTimeslotTalkgroup talkgroup = assertInstanceOf(DMRTimeslotTalkgroup.class, restored, xml);
        assertEquals(Protocol.DMR, talkgroup.getProtocol(), xml);
        assertEquals(2000, talkgroup.getValue(), xml);
        assertEquals(2, talkgroup.getTimeslot(), xml);
    }
}
