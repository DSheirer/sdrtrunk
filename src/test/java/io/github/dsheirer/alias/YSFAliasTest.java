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

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.callsign.Callsign;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.module.decode.ysf.identifier.YSFCallsignIdentifier;
import io.github.dsheirer.module.decode.ysf.identifier.YSFDigitalGroupIdentifier;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * YSF callsign and Digital Group ID (DG-ID) aliasing
 */
public class YSFAliasTest
{
    private static Alias alias(AliasID id, AliasList list)
    {
        Alias alias = new Alias();
        alias.setName(id.toString());
        alias.addAliasID(id);
        list.addAlias(alias);
        return alias;
    }

    @Test
    void callsignMatchesIgnoringCaseAndWhitespace()
    {
        AliasList list = new AliasList("test");
        Alias alias = alias(new Callsign(" kd0wy "), list);

        assertEquals(List.of(alias), list.getAliases(YSFCallsignIdentifier.createFrom("KD0WY")));
        assertEquals(List.of(alias), list.getAliases(YSFCallsignIdentifier.createTo("kd0wy")));
        assertTrue(list.getAliases(YSFCallsignIdentifier.createFrom("KD0WZ")).isEmpty());
    }

    @Test
    void blankCallsignIsInvalidAndMatchesNothing()
    {
        Callsign blank = new Callsign("  ");
        assertFalse(blank.isValid());
        AliasList list = new AliasList("test");
        alias(blank, list);
        assertTrue(list.getAliases(YSFCallsignIdentifier.createFrom("KD0WY")).isEmpty());
    }

    @Test
    void removedCallsignNoLongerMatches()
    {
        AliasList list = new AliasList("test");
        Alias alias = alias(new Callsign("KD0WY"), list);
        list.removeAlias(alias);
        assertTrue(list.getAliases(YSFCallsignIdentifier.createFrom("KD0WY")).isEmpty());
    }

    @Test
    void digitalGroupIdMatchesYsfTalkgroup()
    {
        AliasList list = new AliasList("test");
        Alias alias = alias(new Talkgroup(Protocol.YSF, 0), list);
        assertEquals(List.of(alias), list.getAliases(YSFDigitalGroupIdentifier.createTo(0)));
        assertTrue(list.getAliases(YSFDigitalGroupIdentifier.createTo(1)).isEmpty());
    }

    @Test
    void callsignCopy()
    {
        Alias original = new Alias();
        original.setName("original");
        Callsign callsign = new Callsign("KD0WY");
        original.addAliasID(callsign);
        AliasID copy = AliasFactory.copyOf(original).getAliasIdentifiers().getFirst();
        assertNotSame(callsign, copy);
        assertEquals(Callsign.class, copy.getClass());
        assertEquals("KD0WY", ((Callsign)copy).getCallsign());
    }

    @Test
    void callsignRoundTripsThroughPlaylistXml() throws Exception
    {
        XmlMapper mapper = new XmlMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        String xml = mapper.writeValueAsString(new Callsign("KD0WY"));
        AliasID restored = mapper.readValue(xml, AliasID.class);
        assertEquals(Callsign.class, restored.getClass(), xml);
        assertEquals("KD0WY", ((Callsign)restored).getCallsign(), xml);
    }
}
