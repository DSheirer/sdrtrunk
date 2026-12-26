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
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.controller.channel.ChannelEvent;
import io.github.dsheirer.controller.channel.ChannelModel;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.DecoderType;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.protocol.Protocol;
import io.github.dsheirer.web.api.ApiException;
import io.github.dsheirer.web.playlist.PlaylistConfig.AliasConfig;
import io.github.dsheirer.web.playlist.PlaylistConfig.ChannelConfig;
import io.github.dsheirer.web.playlist.PlaylistService.Versioned;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Playlist editing through the web API service: JSON of the playlist configuration classes, versions (ETags) and
 * the If-Match rules, and that edits made directly on the model (as the desktop editors do) change the version.
 */
public class PlaylistServiceTest
{
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private AliasModel mAliasModel;
    private ChannelModel mChannelModel;
    private PlaylistService mService;

    @BeforeEach
    void setUp()
    {
        mAliasModel = new AliasModel();
        mChannelModel = new ChannelModel(mAliasModel);
        mService = new PlaylistService(mChannelModel, mAliasModel, null);
    }

    private static ChannelConfig nbfm(String name, long frequency)
    {
        ObjectNode source = MAPPER.createObjectNode();
        source.put("type", "sourceConfigTuner");
        source.put("frequency", frequency);
        source.put("source_type", "TUNER");
        return new ChannelConfig(null, name, "County", "Fire", "Fire Aliases", true, 2, false, source,
            PlaylistJson.toTree(new DecodeConfigNBFM()), null, null, null);
    }

    @Test
    void decoderDefaultsRoundTrip()
    {
        for(DecoderType type: DecoderType.PRIMARY_DECODERS)
        {
            DecodeConfiguration defaults = DecoderFactory.getDecodeConfiguration(type);
            JsonNode json = PlaylistJson.toTree(defaults);
            assertTrue(json.has("type"), type + " has a type discriminator");
            DecodeConfiguration parsed = PlaylistJson.fromTree(json, DecodeConfiguration.class, "decode");
            assertEquals(defaults.getClass(), parsed.getClass());
            assertEquals(json, PlaylistJson.toTree(parsed), type + " round trip");
        }
    }

    @Test
    void createReadUpdateDeleteChannel()
    {
        Versioned<ChannelConfig> created = mService.createChannel(nbfm("Dispatch", 453_850_000));
        int id = created.value().id();
        assertEquals("Dispatch", created.value().name());
        assertEquals(453_850_000, created.value().source().get("frequency").asLong());
        assertEquals("decodeConfigNBFM", created.value().decode().get("type").asText());
        assertTrue(mAliasModel.getListNames().contains("Fire Aliases"), "the alias list is created");
        assertEquals(created.version(), mService.getChannel(id).version(), "the version is stable");

        PlaylistService.ChannelUpdate updated = mService.updateChannel(id, created.version(),
            nbfm("Dispatch 2", 453_900_000));
        assertEquals("Dispatch 2", mChannelModel.getChannels().getFirst().getName());
        assertNotEquals(created.version(), updated.channel().version());

        //The old version is stale now
        ApiException stale = assertThrows(ApiException.class, () ->
            mService.updateChannel(id, created.version(), nbfm("Dispatch 3", 453_900_000)));
        assertEquals(412, stale.getStatus());
        assertEquals(428, assertThrows(ApiException.class, () ->
            mService.updateChannel(id, null, nbfm("Dispatch 3", 453_900_000))).getStatus());
        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.deleteChannel(id, created.version())).getStatus());

        mService.deleteChannel(id, "W/" + updated.channel().version());
        assertTrue(mChannelModel.getChannels().isEmpty());
        assertEquals(404, assertThrows(ApiException.class, () -> mService.getChannel(id)).getStatus());
    }

    @Test
    void readConfigurationCanBeWrittenBack()
    {
        //A channel as the playlist loads it, with every configuration section
        Channel channel = new Channel("Loaded");
        io.github.dsheirer.source.config.SourceConfigTuner source = new io.github.dsheirer.source.config.SourceConfigTuner();
        source.setFrequency(453_850_000);
        channel.setSourceConfiguration(source);
        channel.setDecodeConfiguration(new DecodeConfigNBFM());
        mChannelModel.addChannel(channel);

        Versioned<ChannelConfig> read = mService.getChannel(channel.getUid());
        assertEquals("sourceConfigTuner", read.value().source().get("type").asText());

        //What a client reads it can send back unchanged
        PlaylistService.ChannelUpdate update = mService.updateChannel(channel.getUid(), read.version(),
            read.value());
        assertEquals(read.version(), update.channel().version(), "an unchanged write keeps the version");

        for(DecoderType type: DecoderType.PRIMARY_DECODERS)
        {
            JsonNode json = PlaylistJson.toTree(DecoderFactory.getDecodeConfiguration(type));
            assertFalse(json.get("type").isNull(), type + " type discriminator");
        }
    }

    @Test
    void desktopEditsChangeTheVersion()
    {
        AtomicInteger changes = new AtomicInteger();
        mChannelModel.addListener(event -> {
            if(event.getEvent() == ChannelEvent.Event.NOTIFICATION_CONFIGURATION_CHANGE)
            {
                changes.incrementAndGet();
            }
        });

        Versioned<ChannelConfig> created = mService.createChannel(nbfm("Dispatch", 453_850_000));
        Channel channel = mChannelModel.getChannels().getFirst();

        //A desktop editor changes a decoder setting directly on the channel
        ((DecodeConfigNBFM)channel.getDecodeConfiguration()).setSquelchNoiseOpenThreshold(0.3f);
        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.updateChannel(created.value().id(), created.version(), nbfm("Web", 1))).getStatus());

        //The web update notifies the channel listeners, as the desktop save does
        int before = changes.get();
        mService.updateChannel(created.value().id(), "*", nbfm("Web", 453_850_000));
        assertTrue(changes.get() > before);
    }

    @Test
    void invalidChannelsListEveryError()
    {
        ObjectNode decode = MAPPER.createObjectNode();
        decode.put("type", "decodeConfigNoSuchDecoder");
        ChannelConfig bad = new ChannelConfig(null, " ", null, null, null, null, -1, null, null, decode, null, null,
            null);
        ApiException e = assertThrows(ApiException.class, () -> mService.createChannel(bad));
        assertEquals(400, e.getStatus());
        List<String> fields = e.getErrors().stream().map(ApiException.FieldError::field).toList();
        assertTrue(fields.containsAll(List.of("name", "autoStartOrder", "source", "decode")), fields.toString());
        assertTrue(mChannelModel.getChannels().isEmpty());
    }

    @Test
    void startNeedsChannelProcessing()
    {
        int id = mService.createChannel(nbfm("Dispatch", 453_850_000)).value().id();
        assertEquals(503, assertThrows(ApiException.class, () -> mService.start(id)).getStatus());
    }

    @Test
    void aliases() throws Exception
    {
        JsonNode ids = MAPPER.readTree("[{\"type\": \"talkgroup\", \"value\": 1201, \"protocol\": \"APCO25\"}," +
            "{\"type\": \"priority\", \"priority\": 2}, {\"type\": \"record\"}]");
        Versioned<AliasConfig> created = mService.createAlias(new AliasConfig(null, "Engine 4", "Fire", "Engines",
            "#ff0000", null, null, ids, null));
        long id = created.value().id();
        assertEquals("#ff0000", created.value().color());
        assertEquals(3, created.value().ids().size());

        Alias alias = mAliasModel.getAliasList("Fire").getTalkgroupAlias(Protocol.APCO25, 1201, null);
        assertNotNull(alias, "decoders can look the alias up");
        assertEquals(2, alias.getPlaybackPriority());
        assertTrue(alias.isRecordable());

        //Move the alias to another talkgroup
        JsonNode moved = MAPPER.readTree("[{\"type\": \"talkgroup\", \"value\": 1301, \"protocol\": \"APCO25\"}]");
        Versioned<AliasConfig> updated = mService.updateAlias(id, created.version(), new AliasConfig(null,
            "Engine 4", "Fire", "Engines", "#00ff00", null, null, moved, null));
        assertNotEquals(created.version(), updated.version());
        assertNull(mAliasModel.getAliasList("Fire").getTalkgroupAlias(Protocol.APCO25, 1201, null));
        assertNotNull(mAliasModel.getAliasList("Fire").getTalkgroupAlias(Protocol.APCO25, 1301, null));

        //A bad identifier leaves the alias unchanged
        JsonNode bad = MAPPER.readTree("[{\"type\": \"noSuchIdentifier\"}]");
        assertEquals(400, assertThrows(ApiException.class, () -> mService.updateAlias(id, "*",
            new AliasConfig(null, "X", "Fire", null, null, null, null, bad, null))).getStatus());
        assertEquals("Engine 4", mService.getAlias(id).value().name());

        assertEquals(1, mService.getAliasLists().get("Fire"));
        assertEquals(1, mService.listAliases("fire", 0, 10).size());

        mService.deleteAlias(id, updated.version());
        assertTrue(mAliasModel.getAliases().isEmpty());
        assertEquals(404, assertThrows(ApiException.class, () -> mService.getAlias(id)).getStatus());
    }

    @Test
    void readAliasCanBeWrittenBack() throws Exception
    {
        JsonNode ids = MAPPER.readTree("[{\"type\": \"talkgroup\", \"value\": 1201, \"protocol\": \"APCO25\"}," +
            "{\"type\": \"priority\", \"priority\": 2}]");
        JsonNode actions = MAPPER.readTree("[{\"type\": \"beepAction\"}]");
        long id = mService.createAlias(new AliasConfig(null, "Engine 4", "Fire", "Engines", "#ff0000", null, null,
            ids, actions)).value().id();

        //A client reads an alias and sends it back, as a copy or an update, without knowing the identifier types
        AliasConfig read = mService.getAlias(id).value();
        assertEquals("talkgroup", read.ids().get(0).path("type").asText());
        assertEquals("priority", read.ids().get(1).path("type").asText());
        assertEquals("beepAction", read.actions().get(0).path("type").asText());

        AliasConfig copy = new AliasConfig(null, "Engine 4 copy", read.list(), read.group(), read.color(),
            read.iconName(), read.streamTalkgroupAlias(), read.ids(), read.actions());
        AliasConfig created = mService.createAlias(copy).value();
        assertEquals(read.ids(), created.ids());
        assertEquals(read.actions(), created.actions());

        Versioned<AliasConfig> current = mService.getAlias(id);
        mService.updateAlias(id, current.version(), current.value());
        assertEquals(current.version(), mService.getAlias(id).version(), "writing back an unchanged alias");
    }

    @Test
    void unknownFieldsAreRefused() throws Exception
    {
        ObjectNode decode = (ObjectNode)PlaylistJson.toTree(new DecodeConfigNBFM());
        decode.put("squelchTypo", 1);
        ChannelConfig config = new ChannelConfig(null, "X", null, null, null, null, null, null,
            nbfm("X", 1).source(), decode, null, null, null);
        ApiException e = assertThrows(ApiException.class, () -> mService.createChannel(config));
        assertInstanceOf(ApiException.class, e);
        assertEquals("decode", e.getErrors().getFirst().field());
    }

    @Test
    void patchChannel() throws Exception
    {
        Versioned<ChannelConfig> created = mService.createChannel(nbfm("Dispatch", 453850000));
        int id = created.value().id();

        //A field, a field inside the source, and a cleared field
        JsonNode patch = MAPPER.readTree("{\"name\": \"Fire Dispatch\", \"source\": {\"frequency\": 460100000}," +
            " \"site\": null}");
        PlaylistService.ChannelUpdate update = mService.patchChannel(id, created.version(), patch);
        ChannelConfig patched = update.channel().value();
        assertEquals("Fire Dispatch", patched.name());
        assertEquals(460100000, patched.source().path("frequency").asLong());
        assertEquals("sourceConfigTuner", patched.source().path("type").asText(), "the rest of the source stays");
        assertNull(patched.site());
        assertEquals("County", patched.system());
        assertEquals(created.value().decode(), patched.decode());

        //A different decoder type replaces the decode configuration with that decoder's defaults
        Versioned<ChannelConfig> current = mService.getChannel(id);
        JsonNode switchDecoder = MAPPER.readTree("{\"decode\": {\"type\": \"decodeConfigP25Phase1\"}}");
        ChannelConfig p25 = mService.patchChannel(id, current.version(), switchDecoder).channel().value();
        assertEquals("decodeConfigP25Phase1", p25.decode().path("type").asText());
        assertEquals(PlaylistJson.toTree(DecoderFactory.getDecodeConfiguration(DecoderType.P25_PHASE1)), p25.decode());

        //Version rules and validation are the same as a full update
        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.patchChannel(id, created.version(), patch)).getStatus());
        assertEquals(428, assertThrows(ApiException.class, () ->
            mService.patchChannel(id, null, patch)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () ->
            mService.patchChannel(id, "*", MAPPER.readTree("{\"name\": null}"))).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () ->
            mService.patchChannel(id, "*", MAPPER.readTree("{\"source\": {\"frequncy\": 1}}"))).getStatus());
        assertEquals("Fire Dispatch", mService.getChannel(id).value().name(), "a refused patch changes nothing");
    }

    @Test
    void patchAlias() throws Exception
    {
        JsonNode ids = MAPPER.readTree("[{\"type\": \"talkgroup\", \"value\": 1201, \"protocol\": \"APCO25\"}]");
        Versioned<AliasConfig> created = mService.createAlias(new AliasConfig(null, "Engine 4", "Fire", "Engines",
            "#ff0000", null, null, ids, null));
        long id = created.value().id();

        Versioned<AliasConfig> patched = mService.patchAlias(id, created.version(),
            MAPPER.readTree("{\"color\": \"#00ff00\", \"group\": null}"));
        assertEquals("#00ff00", patched.value().color());
        assertNull(patched.value().group());
        assertEquals("Engine 4", patched.value().name());
        assertEquals(created.value().ids(), patched.value().ids(), "identifiers keep their types");

        //Arrays are replaced whole, and the decoders' lookup lists follow
        JsonNode moved = MAPPER.readTree("{\"ids\": [{\"type\": \"talkgroup\", \"value\": 1301, " +
            "\"protocol\": \"APCO25\"}]}");
        mService.patchAlias(id, patched.version(), moved);
        assertNull(mAliasModel.getAliasList("Fire").getTalkgroupAlias(Protocol.APCO25, 1201, null));
        assertNotNull(mAliasModel.getAliasList("Fire").getTalkgroupAlias(Protocol.APCO25, 1301, null));

        assertEquals(412, assertThrows(ApiException.class, () ->
            mService.patchAlias(id, patched.version(), moved)).getStatus());
        assertEquals(400, assertThrows(ApiException.class, () ->
            mService.patchAlias(id, "*", MAPPER.readTree("{\"nickname\": \"E4\"}"))).getStatus());
    }
}
