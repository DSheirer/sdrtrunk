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

package io.github.dsheirer.playlist;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelModel;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the persistent uids that the channel and alias models give their items.
 */
public class UidAssignerTest
{
    private static Channel channel(String name, int uid)
    {
        Channel channel = new Channel(name);
        channel.setUid(uid);
        return channel;
    }

    private static Alias alias(String name, int uid)
    {
        Alias alias = new Alias(name);
        alias.setUid(uid);
        return alias;
    }

    @Test
    void olderPlaylistGetsUids()
    {
        ChannelModel model = new ChannelModel(new AliasModel());
        model.addChannels(List.of(channel("A", 0), channel("B", 0), channel("C", 0)));

        assertEquals(List.of(1, 2, 3), model.getChannels().stream().map(Channel::getUid).toList());
        assertTrue(model.consumeUidAssignments(), "the playlist needs saving");
        assertFalse(model.consumeUidAssignments(), "consumed");
    }

    @Test
    void storedUidsAreKept()
    {
        ChannelModel model = new ChannelModel(new AliasModel());
        model.addChannels(List.of(channel("A", 12), channel("B", 5)));

        assertEquals(List.of(12, 5), model.getChannels().stream().map(Channel::getUid).toList());
        assertFalse(model.consumeUidAssignments(), "nothing to save");
        assertSame(model.getChannels().get(1), model.getChannelByUid(5));
    }

    @Test
    void copyGetsANewUid()
    {
        AliasModel model = new AliasModel();
        Alias original = alias("Engine 4", 0);
        model.addAlias(original);
        model.consumeUidAssignments();

        //A copy that carries the original's uid, as a copy made through the playlist XML does
        Alias copy = alias("Engine 4 copy", original.getUid());
        model.addAlias(copy);

        assertEquals(1, original.getUid(), "the original keeps its uid");
        assertEquals(2, copy.getUid());
        assertTrue(model.consumeUidAssignments());
    }

    @Test
    void duplicatesWithinOneLoadAreSeparated()
    {
        ChannelModel model = new ChannelModel(new AliasModel());
        Channel first = channel("A", 4);
        Channel second = channel("B", 4);
        model.addChannels(List.of(first, second));

        assertEquals(4, first.getUid(), "the first keeps the uid");
        assertEquals(5, second.getUid());
    }

    @Test
    void deletedUidIsNotReused()
    {
        ChannelModel model = new ChannelModel(new AliasModel());
        Channel a = channel("A", 0);
        Channel b = channel("B", 0);
        model.addChannels(List.of(a, b));
        model.removeChannel(b);

        Channel c = channel("C", 0);
        model.addChannel(c);
        assertNotEquals(b.getUid(), c.getUid());
        assertEquals(3, c.getUid());
    }

    @Test
    void readdingTheSameAliasKeepsItsUid()
    {
        AliasModel model = new AliasModel();
        Alias alias = alias("Engine 4", 0);
        model.addAlias(alias);
        int uid = alias.getUid();

        //addAlias removes and adds an alias that is already in the model
        model.addAlias(alias);
        assertEquals(uid, alias.getUid());
        assertSame(alias, model.getAliasByUid(uid));
    }

    @Test
    void trafficChannelsDontGetUids()
    {
        ChannelModel model = new ChannelModel(new AliasModel());
        Channel traffic = new Channel("T-Control", Channel.ChannelType.TRAFFIC);
        model.addChannel(traffic);
        assertEquals(0, traffic.getUid());
    }

    @Test
    void uidIsStoredInThePlaylist() throws Exception
    {
        Channel channel = channel("Dispatch", 42);
        Alias alias = alias("Engine 4", 17);

        String channelXml = PlaylistCodec.serialize(channel);
        String aliasXml = PlaylistCodec.serialize(alias);
        assertTrue(channelXml.contains("uid=\"42\""), channelXml);
        assertTrue(aliasXml.contains("uid=\"17\""), aliasXml);

        assertEquals(42, ((Channel)PlaylistCodec.deserialize(PlaylistCodec.toItem(channel))).getUid());
        assertEquals(17, ((Alias)PlaylistCodec.deserialize(PlaylistCodec.toItem(alias))).getUid());

        //An item without a uid doesn't write one, so the item stays the same for older versions
        assertFalse(PlaylistCodec.serialize(new Channel("New")).contains("uid="));
    }
}
