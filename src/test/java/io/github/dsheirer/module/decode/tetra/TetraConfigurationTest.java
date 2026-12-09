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

package io.github.dsheirer.module.decode.tetra;

import com.fasterxml.jackson.dataformat.xml.XmlMapper;
import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.alias.id.radio.TetraRadio;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.alias.id.talkgroup.TetraTalkgroup;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.module.decode.DecoderFactory;
import io.github.dsheirer.module.decode.config.DecodeConfiguration;
import io.github.dsheirer.module.decode.tetra.audio.TetraSpeechCodec;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.module.decode.tetra.phy.TetraMode;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Playlist persistence of the TETRA decoder configuration and alias identifiers, and alias matching
 */
public class TetraConfigurationTest
{
    @Test
    void decoderConfigurationRoundTrip() throws Exception
    {
        XmlMapper mapper = new XmlMapper();
        DecodeConfigTetra config = new DecodeConfigTetra();
        config.setMode(TetraMode.DMO);
        config.setSpeechCodec(TetraSpeechCodec.AMR);
        DecodeConfiguration restored = mapper.readValue(mapper.writeValueAsString(config), DecodeConfiguration.class);
        assertInstanceOf(DecodeConfigTetra.class, restored);
        assertEquals(TetraMode.DMO, ((DecodeConfigTetra)restored).getMode());
        assertEquals(TetraSpeechCodec.AMR, ((DecodeConfigTetra)restored).getSpeechCodec());
        assertEquals(TetraMode.DMO, ((DecodeConfigTetra)DecoderFactory.copy(config)).getMode());
        assertEquals(TetraSpeechCodec.AMR, ((DecodeConfigTetra)DecoderFactory.copy(config)).getSpeechCodec());
        //A DMO carrier has two DM channels (A and B), a trunked carrier four timeslots
        assertEquals(2, restored.getTimeslotCount());
        assertEquals(4, new DecodeConfigTetra().getTimeslotCount());

        //Traffic channel following options
        config.setTrafficChannelPoolSize(7);
        config.setIgnoreDataCalls(true);
        config.setIgnoreEncryptedCalls(true);

        for(DecodeConfigTetra copy: List.of((DecodeConfigTetra)mapper.readValue(mapper.writeValueAsString(config),
            DecodeConfiguration.class), (DecodeConfigTetra)DecoderFactory.copy(config)))
        {
            assertEquals(7, copy.getTrafficChannelPoolSize());
            assertTrue(copy.isIgnoreDataCalls());
            assertTrue(copy.isIgnoreEncryptedCalls());
        }

        assertEquals(DecodeConfiguration.TRAFFIC_CHANNEL_LIMIT_DEFAULT,
            new DecodeConfigTetra().getTrafficChannelPoolSize());

        //Configurations saved before the speech codec option default to the standard TETRA codec
        String legacy = mapper.writeValueAsString(new DecodeConfigTetra()).replaceAll(" speechCodec=\"[A-Z]+\"", "");
        assertEquals(TetraSpeechCodec.ACELP,
            ((DecodeConfigTetra)mapper.readValue(legacy, DecodeConfiguration.class)).getSpeechCodec());
    }

    @Test
    void aliasIdentifierRoundTrip() throws Exception
    {
        XmlMapper mapper = new XmlMapper();

        for(AliasID id: List.of(new TetraTalkgroup(302, 168, 1234), new TetraRadio(302, 168, 5678)))
        {
            AliasID restored = mapper.readValue(mapper.writeValueAsString(id), AliasID.class);
            assertEquals(id.getClass(), restored.getClass());
            assertEquals(id.toString(), restored.toString());
            assertTrue(restored.isValid());
        }
    }

    @Test
    void aliasMatching()
    {
        AliasList aliasList = new AliasList("test");
        Alias network = alias(new TetraTalkgroup(302, 168, 1234));
        Alias anyNetwork = alias(new Talkgroup(Protocol.TETRA, 1234));
        Alias radio = alias(new TetraRadio(302, 168, 5678));
        Alias plainRadio = alias(new Radio(Protocol.TETRA, 99));
        List.of(network, anyNetwork, radio, plainRadio).forEach(aliasList::addAlias);

        //The network specific alias is preferred, and other networks use the unqualified alias
        assertEquals(List.of(network), aliasList.getAliases(new TetraTalkgroupIdentifier(1234, 302, 168, Role.TO)));
        assertEquals(List.of(anyNetwork), aliasList.getAliases(new TetraTalkgroupIdentifier(1234, 234, 1, Role.TO)));
        assertEquals(List.of(radio), aliasList.getAliases(new TetraRadioIdentifier(5678, 302, 168, Role.FROM)));
        assertTrue(aliasList.getAliases(new TetraRadioIdentifier(5678, 234, 1, Role.FROM)).isEmpty());
        assertEquals(List.of(plainRadio), aliasList.getAliases(new TetraRadioIdentifier(99, 302, 168, Role.FROM)));
    }

    private static Alias alias(AliasID id)
    {
        Alias alias = new Alias(id.toString());
        alias.addAliasID(id);
        return alias;
    }
}
