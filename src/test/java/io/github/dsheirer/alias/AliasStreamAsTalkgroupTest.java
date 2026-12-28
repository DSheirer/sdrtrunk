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

import io.github.dsheirer.alias.id.talkgroup.StreamAsTalkgroup;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Alias Stream As Talkgroup property
 */
public class AliasStreamAsTalkgroupTest
{
    /**
     * Playlists saved after an earlier Radio Reference import hold the Stream As talkgroup as an identifier.
     */
    @Test
    public void streamAsIdentifierMovesToProperty()
    {
        Alias alias = new Alias("MCSO");
        Talkgroup talkgroup = new Talkgroup(Protocol.NBFM, 11);
        alias.setAliasIdentifiers(List.of(talkgroup, new StreamAsTalkgroup(11)));

        assertEquals(11, alias.getStreamTalkgroupAlias().getValue(), "Stream As talkgroup property");
        assertEquals(List.of(talkgroup), alias.getAliasIdentifiers(), "Identifiers");
    }

    @Test
    public void explicitStreamAsIsKept()
    {
        Alias alias = new Alias("Explicit");
        alias.setStreamTalkgroupAlias(new StreamAsTalkgroup(5));
        alias.addAliasID(new StreamAsTalkgroup(11));

        assertEquals(5, alias.getStreamTalkgroupAlias().getValue(), "Stream As talkgroup property");
        assertEquals(0, alias.getAliasIdentifiers().size(), "Identifiers");
    }
}
