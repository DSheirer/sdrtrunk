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

package io.github.dsheirer.gui.nowplaying;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.priority.Priority;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.audio.AudioSegment;
import io.github.dsheirer.channel.metadata.ChannelMetadata;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.IdentifierUpdateNotification;
import io.github.dsheirer.identifier.configuration.AliasListConfigurationIdentifier;
import io.github.dsheirer.module.decode.nbfm.DecodeConfigNBFM;
import io.github.dsheirer.module.decode.p25.identifier.talkgroup.APCO25Talkgroup;
import io.github.dsheirer.module.decode.p25.phase1.DecodeConfigP25Phase1;
import io.github.dsheirer.protocol.Protocol;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AliasMuteActionTest
{
    private static final String ALIAS_LIST = "Test List";

    private static Alias alias(AliasModel aliasModel, String name, Protocol protocol, int talkgroup)
    {
        Alias alias = new Alias(name);
        alias.setAliasListName(ALIAS_LIST);
        alias.addAliasID(new Talkgroup(protocol, talkgroup));
        aliasModel.addAlias(alias);
        return alias;
    }

    private static Channel nbfmChannel(int talkgroup)
    {
        DecodeConfigNBFM config = new DecodeConfigNBFM();
        config.setTalkgroup(talkgroup);
        Channel channel = new Channel("Fire Dispatch");
        channel.setDecodeConfiguration(config);
        channel.setAliasListName(ALIAS_LIST);
        return channel;
    }

    private static Channel p25Channel()
    {
        Channel channel = new Channel("Police");
        channel.setDecodeConfiguration(new DecodeConfigP25Phase1());
        channel.setAliasListName(ALIAS_LIST);
        return channel;
    }

    private static ChannelMetadata metadata(AliasModel aliasModel)
    {
        ChannelMetadata metadata = new ChannelMetadata(aliasModel);
        metadata.receive(new IdentifierUpdateNotification(AliasListConfigurationIdentifier.create(ALIAS_LIST),
            IdentifierUpdateNotification.Operation.ADD, 0));
        return metadata;
    }

    private static void call(ChannelMetadata metadata, int talkgroup)
    {
        metadata.receive(new IdentifierUpdateNotification(APCO25Talkgroup.create(talkgroup),
            IdentifierUpdateNotification.Operation.ADD, 0));
    }

    private static void callEnd(ChannelMetadata metadata, int talkgroup)
    {
        metadata.receive(new IdentifierUpdateNotification(APCO25Talkgroup.create(talkgroup),
            IdentifierUpdateNotification.Operation.REMOVE, 0));
    }

    @Test
    public void muteTurnsTheAliasListenSettingOffAndUnmuteTurnsItOn()
    {
        Alias alias = new Alias("Fire Dispatch");
        assertFalse(AliasMuteAction.isMuted(alias));
        assertEquals("Mute Fire Dispatch", AliasMuteAction.getMenuText(alias));

        AliasMuteAction.setMuted(alias, true);
        assertTrue(AliasMuteAction.isMuted(alias));
        assertEquals(Priority.DO_NOT_MONITOR, alias.getPlaybackPriority());
        assertEquals("Unmute Fire Dispatch", AliasMuteAction.getMenuText(alias));

        AliasMuteAction.setMuted(alias, false);
        assertFalse(AliasMuteAction.isMuted(alias));
        assertEquals(Priority.DEFAULT_PRIORITY, alias.getPlaybackPriority());
    }

    @Test
    public void idleAnalogChannelUsesTheAliasOfItsConfiguredTalkgroup()
    {
        AliasModel aliasModel = new AliasModel();
        Alias fire = alias(aliasModel, "Fire Dispatch", Protocol.NBFM, 12);
        alias(aliasModel, "Other", Protocol.NBFM, 13);
        AliasMuteAction action = new AliasMuteAction(aliasModel);

        assertSame(fire, action.getAlias(metadata(aliasModel), nbfmChannel(12)));
    }

    @Test
    public void channelWithoutAnAliasHasNone()
    {
        AliasModel aliasModel = new AliasModel();
        alias(aliasModel, "Other", Protocol.NBFM, 13);
        AliasMuteAction action = new AliasMuteAction(aliasModel);

        assertNull(action.getAlias(metadata(aliasModel), nbfmChannel(12)));
        assertNull(action.getAlias(metadata(aliasModel), p25Channel()));
    }

    @Test
    public void currentCallUsesTheAliasOfTheCalledTalkgroup()
    {
        AliasModel aliasModel = new AliasModel();
        Alias police = alias(aliasModel, "Police", Protocol.APCO25, 100);
        AliasMuteAction action = new AliasMuteAction(aliasModel);
        ChannelMetadata metadata = metadata(aliasModel);

        call(metadata, 100);

        assertSame(police, action.getAlias(metadata, p25Channel()));
    }

    @Test
    public void idleDigitalChannelUsesTheAliasOfItsLastCall()
    {
        AliasModel aliasModel = new AliasModel();
        Alias police = alias(aliasModel, "Police", Protocol.APCO25, 100);
        AliasMuteAction action = new AliasMuteAction(aliasModel);
        ChannelMetadata metadata = metadata(aliasModel);

        call(metadata, 100);
        action.callUpdated(metadata);
        callEnd(metadata, 100);
        action.callUpdated(metadata);

        assertSame(police, action.getAlias(metadata, p25Channel()));

        //The alias is no longer offered once it has been deleted, or once the channel has stopped
        aliasModel.removeAlias(police);
        assertNull(action.getAlias(metadata, p25Channel()));

        aliasModel.addAlias(police);
        action.removed(metadata);
        assertNull(action.getAlias(metadata, p25Channel()));
    }

    @Test
    public void audioSegmentFollowsTheAliasListenSettingAfterTheCallStarted()
    {
        AliasModel aliasModel = new AliasModel();
        Alias police = alias(aliasModel, "Police", Protocol.APCO25, 100);
        AudioSegment audioSegment = new AudioSegment(aliasModel.getAliasList(ALIAS_LIST), 0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(100));
        assertFalse(audioSegment.isDoNotMonitor());

        AliasMuteAction.setMuted(police, true);
        assertTrue(audioSegment.isDoNotMonitor());

        AliasMuteAction.setMuted(police, false);
        assertFalse(audioSegment.isDoNotMonitor());
    }

    @Test
    public void audioSegmentForAMutedAliasIsDoNotMonitor()
    {
        AliasModel aliasModel = new AliasModel();
        Alias police = alias(aliasModel, "Police", Protocol.APCO25, 100);
        AliasMuteAction.setMuted(police, true);

        AudioSegment audioSegment = new AudioSegment(aliasModel.getAliasList(ALIAS_LIST), 0);
        audioSegment.addIdentifier(APCO25Talkgroup.create(100));
        assertTrue(audioSegment.isDoNotMonitor());

        AudioSegment noAlias = new AudioSegment(aliasModel.getAliasList(ALIAS_LIST), 0);
        noAlias.addIdentifier(APCO25Talkgroup.create(101));
        assertFalse(noAlias.isDoNotMonitor());
    }
}
