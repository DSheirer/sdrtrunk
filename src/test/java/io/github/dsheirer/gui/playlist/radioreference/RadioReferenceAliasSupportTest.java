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

package io.github.dsheirer.gui.playlist.radioreference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.id.talkgroup.StreamAsTalkgroup;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupRange;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

public class RadioReferenceAliasSupportTest
{
    private static Alias alias(String name, io.github.dsheirer.alias.id.AliasID... ids)
    {
        Alias alias = new Alias(name);
        alias.setAliasListName("Test");
        for(io.github.dsheirer.alias.id.AliasID id : ids)
        {
            alias.addAliasID(id);
        }
        return alias;
    }

    @Test
    public void aliasProtocolByMode()
    {
        assertEquals(Protocol.NBFM, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.FM));
        assertEquals(Protocol.NBFM, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.FMN));
        assertEquals(Protocol.AM, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.AM));
        assertEquals(Protocol.APCO25, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.APCO25));
        assertNull(RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.DMR));
        assertEquals(Protocol.NXDN, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.NXDN48));
        assertEquals(Protocol.NXDN, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.NXDN96));
        assertEquals(Protocol.YSF, RadioReferenceAliasSupport.getAliasProtocol(ModeDecoderType.YAESU_SYSTEM_FUSION));
        assertNull(RadioReferenceAliasSupport.getAliasProtocol(null));
    }

    @Test
    public void suggestedTalkgroup()
    {
        List<Alias> aliases = List.of(
            alias("A", new Talkgroup(Protocol.NBFM, 3)),
            alias("B", new TalkgroupRange(Protocol.NBFM, 10, 12)),
            alias("C", new Talkgroup(Protocol.APCO25, 500)),
            alias("D", new Talkgroup(Protocol.NBFM, 4), new StreamAsTalkgroup(9000)));

        assertEquals(13, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.NBFM, aliases));
        assertEquals(1, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.AM, aliases));
        assertEquals(1, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.APCO25, aliases));
        assertEquals(0, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.NXDN, aliases));
        assertEquals(1, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.NBFM, List.of()));
    }

    @Test
    public void nextFreeTalkgroupWhenHighestIsUsed()
    {
        List<Alias> aliases = List.of(
            alias("A", new TalkgroupRange(Protocol.NBFM, 1, 5)),
            alias("B", new Talkgroup(Protocol.NBFM, 7)),
            alias("C", new Talkgroup(Protocol.NBFM, 65535)));

        assertEquals(6, RadioReferenceAliasSupport.getNextFreeTalkgroup(Protocol.NBFM, aliases));
    }

    @Test
    public void findExisting()
    {
        Alias a = alias("A", new Talkgroup(Protocol.APCO25, 1));
        Alias b = alias("B", new TalkgroupRange(Protocol.NBFM, 10, 12));
        Alias c = alias("C", new StreamAsTalkgroup(1));
        List<Alias> aliases = List.of(c, a, b);

        assertSame(a, RadioReferenceAliasSupport.findExisting(Protocol.APCO25, 1, aliases));
        assertSame(b, RadioReferenceAliasSupport.findExisting(Protocol.NBFM, 11, aliases));
        assertNull(RadioReferenceAliasSupport.findExisting(Protocol.NBFM, 1, aliases));
        assertNull(RadioReferenceAliasSupport.findExisting(Protocol.APCO25, 2, aliases));
        assertSame(c, RadioReferenceAliasSupport.findStreamAsTalkgroup(1, aliases));
    }

    @Test
    public void createdAliasStreamsAsTalkgroup()
    {
        Alias alias = RadioReferenceAliasSupport.createAlias("Boyd Law F1", "BoydLawF1", null, Protocol.APCO25, 1, 11,
            null);

        assertEquals(11, alias.getStreamTalkgroupAlias().getValue(), "Stream as talkgroup property");
        assertEquals(1, alias.getAliasIdentifiers().size(), "Identifiers: " + alias.getAliasIdentifiers());
        assertFalse(alias.getAliasIdentifiers().get(0) instanceof StreamAsTalkgroup, "Stream as is not an identifier");
    }

    @Test
    public void parseTalkgroup()
    {
        assertEquals(1, RadioReferenceAliasSupport.parseTalkgroup(" 1 "));
        assertEquals(65535, RadioReferenceAliasSupport.parseTalkgroup("65535"));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("0"));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("65536"));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("abc"));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup(""));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup(null));
    }

    @Test
    public void nextAliasListName()
    {
        assertEquals("MasonKYSO2", RadioReferenceAliasSupport.getNextAliasListName("MasonKYSO", List.of("MasonKYSO")));
        assertEquals("MasonKYSO4", RadioReferenceAliasSupport.getNextAliasListName("MasonKYSO",
            List.of("MasonKYSO", "MasonKYSO2", "masonkyso3")));
        assertEquals("MasonKYSO3", RadioReferenceAliasSupport.getNextAliasListName("MasonKYSO2",
            List.of("MasonKYSO", "MasonKYSO2")));
        assertEquals("Station9112", RadioReferenceAliasSupport.getNextAliasListName("Station911", List.of("Station911")));
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWX2", RadioReferenceAliasSupport.getNextAliasListName(
            "ABCDEFGHIJKLMNOPQRSTUVWXY", List.of("ABCDEFGHIJKLMNOPQRSTUVWXY")));
    }

    @Test
    public void protocolTalkgroupRange()
    {
        assertEquals(0, RadioReferenceAliasSupport.parseTalkgroup("0", Protocol.NXDN));
        assertEquals(0, RadioReferenceAliasSupport.parseTalkgroup("0", Protocol.APCO25));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("0", Protocol.NBFM));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("65536", Protocol.NXDN));
        assertEquals("0 to 65,535", RadioReferenceAliasSupport.getTalkgroupRange(Protocol.NXDN));
        assertEquals("1 to 65,535", RadioReferenceAliasSupport.getTalkgroupRange(Protocol.NBFM));
    }

    @Test
    public void uniqueAliasListName()
    {
        assertEquals("Mason Fire", RadioReferenceAliasSupport.getUniqueAliasListName(" Mason Fire ", List.of("Other")));
        assertEquals("Mason Fire2", RadioReferenceAliasSupport.getUniqueAliasListName("Mason Fire", List.of("mason fire")));
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWXY", RadioReferenceAliasSupport.getUniqueAliasListName(
            "ABCDEFGHIJKLMNOPQRSTUVWXYZ", List.of()));
        assertNull(RadioReferenceAliasSupport.getUniqueAliasListName(" ", List.of()));
    }

    @Test
    public void ysfMode()
    {
        assertEquals(ModeDecoderType.YAESU_SYSTEM_FUSION, ModeDecoderType.fromName("YSF"));
        assertEquals(io.github.dsheirer.module.decode.DecoderType.YSF,
            ModeDecoderType.YAESU_SYSTEM_FUSION.getDecoderType());
        assertTrue(RadioReferenceAliasSupport.isDecodedTalkgroup(Protocol.YSF));
        assertEquals(0, RadioReferenceAliasSupport.getSuggestedTalkgroup(Protocol.YSF, List.of()));
        assertEquals(127, RadioReferenceAliasSupport.parseTalkgroup("127", Protocol.YSF));
        assertNull(RadioReferenceAliasSupport.parseTalkgroup("128", Protocol.YSF));

        io.github.dsheirer.controller.channel.Channel channel = RadioReferenceChannelFactory.conventional(
            ModeDecoderType.YAESU_SYSTEM_FUSION, 147315000, "System", "Site", "Repeater", true);
        assertEquals(io.github.dsheirer.module.decode.DecoderType.YSF,
            channel.getDecodeConfiguration().getDecoderType());
    }
}
