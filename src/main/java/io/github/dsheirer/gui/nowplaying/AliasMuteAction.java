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
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.alias.id.priority.Priority;
import io.github.dsheirer.channel.metadata.ChannelMetadata;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.module.decode.am.AMTalkgroup;
import io.github.dsheirer.module.decode.analog.DecodeConfigAnalog;
import io.github.dsheirer.module.decode.nbfm.NBFMTalkgroup;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Now Playing channel table right-click action: mutes or unmutes the audio of a channel's alias by changing the
 * alias's Listen setting, the same setting that the alias editor changes.
 *
 * The alias for a channel is the alias of the current call's TO identifier.  When the channel is idle it is the alias
 * of the channel's configured talkgroup for an analog (NBFM or AM) channel, or otherwise the alias of the channel's
 * most recent call.  A channel without an alias has no mute action.
 */
public class AliasMuteAction
{
    private final AliasModel mAliasModel;
    private final Map<ChannelMetadata,Alias> mLastCallAliases = new ConcurrentHashMap<>();

    /**
     * Constructs an instance
     * @param aliasModel for the alias lists
     */
    public AliasMuteAction(AliasModel aliasModel)
    {
        mAliasModel = aliasModel;
    }

    /**
     * Records the alias of the current call so that the channel's alias is known after the call ends.  Can be called
     * from any thread.
     * @param channelMetadata that has an updated TO identifier
     */
    public void callUpdated(ChannelMetadata channelMetadata)
    {
        Alias alias = single(channelMetadata.getToIdentifierAliases());

        if(alias != null)
        {
            mLastCallAliases.put(channelMetadata, alias);
        }
    }

    /**
     * Discards the recorded alias for a channel metadata that was removed.  Can be called from any thread.
     * @param channelMetadata that was removed
     */
    public void removed(ChannelMetadata channelMetadata)
    {
        mLastCallAliases.remove(channelMetadata);
    }

    /**
     * Finds the alias that the mute action applies to for a channel.
     * @param channelMetadata for the channel row
     * @param channel for the row
     * @return alias or null if the channel doesn't have one.
     */
    public Alias getAlias(ChannelMetadata channelMetadata, Channel channel)
    {
        Alias alias = single(channelMetadata.getToIdentifierAliases());

        if(alias == null)
        {
            alias = getConfiguredTalkgroupAlias(channel);
        }

        if(alias == null)
        {
            Alias lastCall = mLastCallAliases.get(channelMetadata);

            //The alias may have been deleted since the call
            if(lastCall != null && mAliasModel.getAliases().contains(lastCall))
            {
                alias = lastCall;
            }
        }

        return alias;
    }

    /**
     * Alias for the talkgroup that an analog channel is configured to use.
     * @param channel to inspect
     * @return alias or null
     */
    private Alias getConfiguredTalkgroupAlias(Channel channel)
    {
        if(channel != null && channel.getDecodeConfiguration() instanceof DecodeConfigAnalog analog &&
            channel.getAliasListName() != null && !channel.getAliasListName().isEmpty())
        {
            Identifier talkgroup = switch(analog.getDecoderType())
            {
                case NBFM -> new NBFMTalkgroup(analog.getTalkgroup());
                case AM -> new AMTalkgroup(analog.getTalkgroup());
                default -> null;
            };

            AliasList aliasList = mAliasModel.getAliasList(channel.getAliasListName());

            if(talkgroup != null && aliasList != null)
            {
                return single(aliasList.getAliases(talkgroup));
            }
        }

        return null;
    }

    /**
     * The alias when the list has exactly one, so that the action never has to choose between aliases.
     */
    private static Alias single(List<Alias> aliases)
    {
        return (aliases != null && aliases.size() == 1) ? aliases.getFirst() : null;
    }

    /**
     * Indicates if the alias is muted, meaning that its Listen setting is off.
     * @param alias to check
     * @return true if muted
     */
    public static boolean isMuted(Alias alias)
    {
        return alias.getPlaybackPriority() == Priority.DO_NOT_MONITOR;
    }

    /**
     * Mutes or unmutes the alias.  Call on the JavaFX application thread.
     * @param alias to change
     * @param muted true to turn the alias's Listen setting off, or false to turn it on.
     */
    public static void setMuted(Alias alias, boolean muted)
    {
        alias.setCallPriority(muted ? Priority.DO_NOT_MONITOR : Priority.DEFAULT_PRIORITY);
    }

    /**
     * Menu item text for the alias.
     * @param alias to mute or unmute
     * @return text for the action that the menu item performs
     */
    public static String getMenuText(Alias alias)
    {
        return (isMuted(alias) ? "Unmute " : "Mute ") + alias.getName();
    }
}
