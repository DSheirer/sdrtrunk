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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.audio.broadcast.BroadcastConfiguration;
import io.github.dsheirer.audio.broadcast.BroadcastEvent;
import io.github.dsheirer.audio.broadcast.BroadcastFactory;
import io.github.dsheirer.audio.broadcast.BroadcastFormat;
import io.github.dsheirer.audio.broadcast.BroadcastModel;
import io.github.dsheirer.audio.broadcast.BroadcastServerType;
import io.github.dsheirer.audio.broadcast.rdioscanner.RdioScannerConfiguration;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.playlist.PlaylistService.Versioned;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Broadcast configuration editing through the web API service: masked secrets, versions, renames and validation.
 * The configurations stay disabled, so no broadcaster connects anywhere.
 */
public class BroadcastServiceTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private AliasModel mAliasModel;
    private BroadcastModel mBroadcastModel;
    private BroadcastService mService;
    private final List<BroadcastEvent.Event> mEvents = new ArrayList<>();

    @BeforeEach
    void setUp()
    {
        mAliasModel = new AliasModel();
        //No start(): the test doesn't touch the temporary streaming recordings
        mBroadcastModel = new BroadcastModel(mAliasModel, null, null);
        mBroadcastModel.addListener(event -> mEvents.add(event.getEvent()));
        mService = new BroadcastService(mBroadcastModel, mAliasModel);
    }

    private static ObjectNode rdioScanner(String name, String apiKey)
    {
        ObjectNode tree = (ObjectNode)PlaylistJson.toTree(BroadcastFactory.getConfiguration(
            BroadcastServerType.RDIOSCANNER_CALL, BroadcastFormat.MP3));
        tree.put("name", name);
        tree.put("host", "https://scanner.example.org");
        tree.put("api_key", apiKey);
        tree.put("system_id", 12);
        return tree;
    }

    @Test
    void secretsAreMasked()
    {
        Versioned<JsonNode> created = mService.create(rdioScanner("County", "secret-key"));
        assertEquals("RdioScannerConfiguration", created.value().path("type").asText());
        assertEquals(BroadcastService.MASK, created.value().path("api_key").asText());
        assertFalse(created.value().toString().contains("secret-key"));
        assertFalse(created.version().contains("secret"));

        RdioScannerConfiguration stored = (RdioScannerConfiguration)mBroadcastModel.getBroadcastConfiguration("County");
        assertEquals("secret-key", stored.getApiKey());

        //Writing back what was read keeps the key and the version
        Versioned<JsonNode> written = mService.update("County", created.version(), created.value(), true);
        assertEquals("secret-key", stored.getApiKey());
        assertEquals(created.version(), written.version());
        assertSame(stored, mBroadcastModel.getBroadcastConfiguration("County"), "updated in place");

        //A new key changes the version, though it isn't shown
        ObjectNode newKey = written.value().deepCopy();
        newKey.put("api_key", "other-key");
        Versioned<JsonNode> rekeyed = mService.update("County", written.version(), newKey, true);
        assertEquals("other-key", stored.getApiKey());
        assertNotEquals(written.version(), rekeyed.version());
        assertEquals(BroadcastService.MASK, rekeyed.value().path("api_key").asText());

        //The mask on a new configuration doesn't become its key
        mService.create(rdioScanner("Copy", BroadcastService.MASK));
        assertTrue(((RdioScannerConfiguration)mBroadcastModel.getBroadcastConfiguration("Copy")).getApiKey() == null ||
            ((RdioScannerConfiguration)mBroadcastModel.getBroadcastConfiguration("Copy")).getApiKey().isEmpty());
    }

    @Test
    void desktopEditsChangeTheVersion()
    {
        Versioned<JsonNode> created = mService.create(rdioScanner("County", "key"));
        BroadcastConfiguration stored = mBroadcastModel.getBroadcastConfiguration("County");
        stored.setPassword("changed");
        assertNotEquals(created.version(), mService.get("County").version());
        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.update("County", created.version(), created.value(), true)).getStatus());
        assertEquals(428, assertThrows(ApiException.class, () ->
            mService.update("County", null, created.value(), true)).getStatus());
    }

    @Test
    void renameMovesAliases()
    {
        Versioned<JsonNode> created = mService.create(rdioScanner("County", "key"));
        Alias alias = new Alias("Engine 4");
        alias.setAliasListName("Fire");
        alias.addAliasID(new BroadcastChannel("County"));
        mAliasModel.addAlias(alias);

        Versioned<JsonNode> renamed = mService.patch("County", created.version(),
            MAPPER.createObjectNode().put("name", "County Fire"), true);
        assertEquals("County Fire", renamed.value().path("name").asText());
        assertTrue(alias.hasBroadcastChannel("County Fire"));
        assertFalse(alias.hasBroadcastChannel("County"));
        assertNull(mBroadcastModel.getBroadcastConfiguration("County"));
        assertTrue(mEvents.contains(BroadcastEvent.Event.CONFIGURATION_CHANGE), "saves and restarts");

        //Without updating the aliases
        mService.patch("County Fire", renamed.version(), MAPPER.createObjectNode().put("name", "Fire"), false);
        assertTrue(alias.hasBroadcastChannel("County Fire"));
    }

    @Test
    void validation()
    {
        Versioned<JsonNode> county = mService.create(rdioScanner("County", "key"));
        mService.create(rdioScanner("City", "key"));

        assertEquals(409, assertThrows(ApiException.class, () ->
            mService.create(rdioScanner("City", "key"))).getStatus());
        assertEquals(409, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.createObjectNode().put("name", "City"), true)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.createObjectNode().put("type", "icecastHTTPConfiguration"), true)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.createObjectNode().put("apiKey", "typo"), true)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () -> mService.patch("County", county.version(),
            MAPPER.createObjectNode().put("port", 70000), true)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () ->
            mService.create(rdioScanner(" ", "key"))).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () ->
            mService.create(MAPPER.createObjectNode().put("name", "No type"))).getStatus());
        assertEquals(404, assertThrows(ApiException.class, () -> mService.get("Nope")).getStatus());
        assertEquals("County", mService.get("County").value().path("name").asText(), "refused edits change nothing");
    }

    @Test
    void listAndDelete()
    {
        Versioned<JsonNode> county = mService.create(rdioScanner("county", "key"));
        mService.create(rdioScanner("City", "key"));

        List<BroadcastService.BroadcastStatus> statuses = mService.list();
        assertEquals(List.of("City", "county"), statuses.stream().map(BroadcastService.BroadcastStatus::name).toList());
        assertEquals("Rdio Scanner", statuses.getFirst().serverType());
        assertFalse(statuses.getFirst().enabled());
        assertNull(statuses.getFirst().state(), "not running");

        assertFalse(mService.setEnabled("City", false), "already disabled");

        mService.delete("county", county.version());
        assertNull(mBroadcastModel.getBroadcastConfiguration("county"));
        assertTrue(mEvents.contains(BroadcastEvent.Event.CONFIGURATION_DELETE));
    }

    @Test
    void everyTypeRoundTrips()
    {
        for(BroadcastServerType serverType: BroadcastServerType.values())
        {
            BroadcastConfiguration defaults = BroadcastFactory.getConfiguration(serverType, BroadcastFormat.MP3);

            if(defaults != null)
            {
                ObjectNode tree = (ObjectNode)BroadcastService.masked(defaults);
                tree.put("name", serverType.name());
                Versioned<JsonNode> created;

                try
                {
                    created = mService.create(tree);
                }
                catch(ApiException e)
                {
                    throw new AssertionError(serverType + " " + e.getErrors() + " " + tree, e);
                }

                assertEquals(BroadcastService.typeOf(defaults), created.value().path("type").asText());
                assertEquals(defaults.getClass(), mBroadcastModel.getBroadcastConfiguration(serverType.name())
                    .getClass());
                assertEquals(created.version(), mService.update(serverType.name(), created.version(),
                    created.value(), true).version(), serverType.name());
            }
        }
    }
}
