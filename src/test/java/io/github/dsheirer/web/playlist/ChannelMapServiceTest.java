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

package io.github.dsheirer.web.playlist;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.ChannelModel;
import io.github.dsheirer.controller.channel.map.ChannelMap;
import io.github.dsheirer.controller.channel.map.ChannelMapEvent;
import io.github.dsheirer.controller.channel.map.ChannelMapModel;
import io.github.dsheirer.module.decode.mpt1327.DecodeConfigMPT1327;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.playlist.ChannelMapService.ChannelMapConfig;
import io.github.dsheirer.web.playlist.ChannelMapService.Range;
import io.github.dsheirer.web.playlist.PlaylistService.Versioned;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Channel map editing through the web API service.
 */
public class ChannelMapServiceTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private ChannelMapModel mChannelMapModel;
    private ChannelModel mChannelModel;
    private ChannelMapService mService;
    private final List<ChannelMapEvent.Event> mMapEvents = new ArrayList<>();
    private final List<ChannelEvent.Event> mChannelEvents = new ArrayList<>();

    @BeforeEach
    void setUp()
    {
        mChannelMapModel = new ChannelMapModel();
        mChannelMapModel.addListener(event -> mMapEvents.add(event.getEvent()));
        mChannelModel = new ChannelModel(new AliasModel());
        mChannelModel.addListener(event -> mChannelEvents.add(event.getEvent()));
        mService = new ChannelMapService(mChannelMapModel, mChannelModel);
    }

    private static ChannelMapConfig map(String name)
    {
        return new ChannelMapConfig(name, List.of(new Range(1, 100, 450000000, 12500),
            new Range(101, 200, 460000000, 25000)));
    }

    @Test
    void createReadUpdateDelete()
    {
        Versioned<ChannelMapConfig> created = mService.create(map("County"));
        assertEquals(map("County"), created.value());
        ChannelMap stored = mChannelMapModel.getChannelMap("county");
        assertEquals(450012500, stored.getFrequency(2));
        assertEquals(460025000, stored.getFrequency(102));
        assertEquals(created, mService.get("COUNTY"), "names ignore case");

        ChannelMapConfig changed = new ChannelMapConfig("County", List.of(new Range(1, 50, 451000000, 6250)));
        Versioned<ChannelMapConfig> updated = mService.update("County", created.version(), changed, true);
        assertNotEquals(created.version(), updated.version());
        assertSame(stored, mChannelMapModel.getChannelMap("County"), "updated in place");
        assertEquals(451006250, stored.getFrequency(2));
        assertEquals(0, stored.getFrequency(102));
        assertTrue(mMapEvents.contains(ChannelMapEvent.Event.CHANGE), "an open editor hears of it");

        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.update("County", created.version(), changed, true)).getStatus());
        assertEquals(428, assertThrows(ApiException.class, () ->
            mService.delete("County", null)).getStatus());

        mService.delete("County", updated.version());
        assertTrue(mChannelMapModel.getChannelMaps().isEmpty());
        assertEquals(404, assertThrows(ApiException.class, () -> mService.get("County")).getStatus());
    }

    @Test
    void renameMovesChannels() throws Exception
    {
        Versioned<ChannelMapConfig> created = mService.create(map("County"));
        Channel channel = new Channel("MPT");
        DecodeConfigMPT1327 decode = new DecodeConfigMPT1327();
        decode.setChannelMapName("county");
        channel.setDecodeConfiguration(decode);
        mChannelModel.addChannel(channel);
        mChannelEvents.clear();

        Versioned<ChannelMapConfig> renamed = mService.patch("County", created.version(),
            MAPPER.readTree("{\"name\": \"County MPT\"}"), true);
        assertEquals("County MPT", renamed.value().name());
        assertEquals(map("x").ranges(), renamed.value().ranges(), "a patch keeps the ranges");
        assertEquals("County MPT", decode.getChannelMapName());
        assertTrue(mChannelEvents.contains(ChannelEvent.Event.NOTIFICATION_CONFIGURATION_CHANGE), "channel saved");
        assertTrue(mMapEvents.contains(ChannelMapEvent.Event.RENAME));

        mService.patch("County MPT", renamed.version(), MAPPER.readTree("{\"name\": \"Other\"}"), false);
        assertEquals("County MPT", decode.getChannelMapName());
    }

    @Test
    void validation() throws Exception
    {
        Versioned<ChannelMapConfig> county = mService.create(map("County"));
        mService.create(map("City"));

        assertEquals(409, assertThrows(ApiException.class, () -> mService.create(map("city"))).getStatus());
        assertEquals(409, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.readTree("{\"name\": \"CITY\"}"), true)).getStatus());

        ApiException overlap = assertThrows(ApiException.class, () -> mService.create(new ChannelMapConfig("X",
            List.of(new Range(1, 100, 450000000, 12500), new Range(50, 150, 460000000, 12500)))));
        assertEquals(400, overlap.getStatus());
        assertEquals("ranges[1]", overlap.getErrors().getFirst().field());

        ApiException bad = assertThrows(ApiException.class, () -> mService.create(new ChannelMapConfig(" ",
            List.of(new Range(10, 5, 0, 0), new Range(null, 1, 1, 1)))));
        assertEquals(List.of("name", "ranges[0].last", "ranges[0].base", "ranges[0].size", "ranges[1]"),
            bad.getErrors().stream().map(ApiException.FieldError::field).toList());

        assertEquals(400, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.readTree("{\"colour\": \"red\"}"), true)).getStatus());
        assertEquals(map("County"), mService.get("County").value(), "refused edits change nothing");
        assertNull(mChannelMapModel.getChannelMap("X"));
    }
}
