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

package io.github.dsheirer.module.decode.moto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.xml.JacksonXmlModule;
import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.module.decode.moto.type.AnalogDeemphasis;
import io.github.dsheirer.module.decode.moto.type.BandplanType;
import io.github.dsheirer.playlist.PlaylistCodec;
import io.github.dsheirer.playlist.PlaylistV2;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests that a Motorola Type II channel configuration is saved to a playlist file and loaded from it, then stored as
 * a database playlist item and read back, as the playlist store does.
 */
class DecodeConfigMotorolaTypeIIPlaylistTest
{
    private static ObjectMapper mapper(boolean lenient)
    {
        JacksonXmlModule xmlModule = new JacksonXmlModule();
        xmlModule.setDefaultUseWrapper(false);
        ObjectMapper mapper = new XmlMapper(xmlModule);
        return lenient ? mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false) : mapper;
    }

    private static PlaylistV2 playlist(DecodeConfigMotorolaTypeII config)
    {
        Channel channel = new Channel("Metro");
        channel.setDecodeConfiguration(config);
        PlaylistV2 playlist = new PlaylistV2();
        playlist.getChannels().add(channel);
        return playlist;
    }

    private static DecodeConfigMotorolaTypeII load(Path path) throws Exception
    {
        assertTrue(PlaylistCodec.isPlaylist(path));
        PlaylistV2 playlist = mapper(true).readValue(path.toFile(), PlaylistV2.class);
        assertEquals(1, playlist.getChannels().size());

        //Database playlist item round trip
        PlaylistV2 stored = PlaylistCodec.fromItems(PlaylistCodec.toItems(playlist), 1);
        assertEquals(1, stored.getChannels().size());
        return assertInstanceOf(DecodeConfigMotorolaTypeII.class, stored.getChannels().get(0).getDecodeConfiguration());
    }

    @Test
    void everySettingIsSavedAndLoaded(@TempDir Path directory) throws Exception
    {
        DecodeConfigMotorolaTypeII config = new DecodeConfigMotorolaTypeII();
        config.setBandplanType(BandplanType.OBT);
        config.setObtBaseFrequency(406.0625);
        config.setObtSpacing(12.5);
        config.setObtOffset(380);
        config.setTrafficChannelPoolSize(10);
        config.setAnalogDeemphasis(AnalogDeemphasis.US_300);
        config.setSite(5);

        Path path = directory.resolve("playlist.xml");
        mapper(false).writeValue(path.toFile(), playlist(config));
        DecodeConfigMotorolaTypeII loaded = load(path);

        assertEquals(BandplanType.OBT, loaded.getBandplanType());
        assertEquals(406.0625, loaded.getObtBaseFrequency());
        assertEquals(12.5, loaded.getObtSpacing());
        assertEquals(380, loaded.getObtOffset());
        assertEquals(10, loaded.getTrafficChannelPoolSize());
        assertEquals(AnalogDeemphasis.US_300, loaded.getAnalogDeemphasis());
        assertEquals(5, loaded.getSite());
    }

    @Test
    void defaultsAreSavedAndLoaded(@TempDir Path directory) throws Exception
    {
        Path path = directory.resolve("playlist.xml");
        mapper(false).writeValue(path.toFile(), playlist(new DecodeConfigMotorolaTypeII()));
        DecodeConfigMotorolaTypeII loaded = load(path);

        assertEquals(BandplanType.EIGHT_HUNDRED_REBANDED, loaded.getBandplanType());
        assertEquals(DecodeConfigMotorolaTypeII.TRAFFIC_CHANNEL_POOL_SIZE_DEFAULT, loaded.getTrafficChannelPoolSize());
        assertEquals(DecodeConfigMotorolaTypeII.ANALOG_DEEMPHASIS_DEFAULT, loaded.getAnalogDeemphasis());
    }

    @Test
    void bandPlanThatIsNotKnownLoadsAsTheDefault(@TempDir Path directory) throws Exception
    {
        //A playlist must load whatever it holds: a playlist that fails to load is replaced with an empty one
        Path path = directory.resolve("playlist.xml");
        mapper(false).writeValue(path.toFile(), playlist(new DecodeConfigMotorolaTypeII()));
        Files.writeString(path, Files.readString(path).replace("EIGHT_HUNDRED_REBANDED", "NOT_A_BAND_PLAN"));
        assertEquals(BandplanType.EIGHT_HUNDRED_REBANDED, load(path).getBandplanType());
    }
}
