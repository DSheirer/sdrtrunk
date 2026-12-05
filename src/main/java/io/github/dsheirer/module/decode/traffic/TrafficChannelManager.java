/*
 * *****************************************************************************
 * Copyright (C) 2014-2024 Dennis Sheirer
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

package io.github.dsheirer.module.decode.traffic;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.controller.channel.Channel;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.identifier.alias.TalkerAliasManager;
import io.github.dsheirer.module.Module;
import io.github.dsheirer.source.config.SourceConfigTuner;
import io.github.dsheirer.source.config.SourceConfigTunerMultipleFrequency;
import io.github.dsheirer.source.config.SourceConfiguration;
import java.util.List;

/**
 * Traffic Channel Manager base class
 */
public abstract class TrafficChannelManager extends Module
{
    private long mCurrentControlFrequency;
    private AliasList mAliasList;

    /**
     * Constructs an instance.
     */
    public TrafficChannelManager()
    {
    }

    /**
     * Talker alias manager shared by the control and traffic channels of the system.
     * @return talker alias manager, or null if the protocol doesn't have talker aliases.
     */
    public TalkerAliasManager getTalkerAliasManager()
    {
        return null;
    }

    /**
     * Sets the alias list for the channel, used to identify talkgroups and radios with a Do Not Follow alias.
     * @param aliasList for the channel, or null
     */
    public void setAliasList(AliasList aliasList)
    {
        mAliasList = aliasList;
    }

    /**
     * Indicates if a channel grant to the identifier should not be followed, because the identifier's alias is set to
     * Do Not Follow.  A patch group is followed when the patch group or any of its patched talkgroups is followed.  An
     * identifier with no alias is followed.
     * @param to identifier of the channel grant
     * @return true if a traffic channel should not be allocated for the grant
     */
    protected boolean isDoNotFollow(Identifier to)
    {
        if(mAliasList == null || to == null)
        {
            return false;
        }

        if(to instanceof PatchGroupIdentifier patchGroupIdentifier)
        {
            PatchGroup patchGroup = patchGroupIdentifier.getValue();

            if(patchGroup == null || isFollowed(patchGroup.getPatchGroup()))
            {
                return false;
            }

            for(TalkgroupIdentifier patchedTalkgroup: patchGroup.getPatchedTalkgroupIdentifiers())
            {
                if(isFollowed(patchedTalkgroup))
                {
                    return false;
                }
            }

            return true;
        }

        return !isFollowed(to);
    }

    private boolean isFollowed(Identifier identifier)
    {
        List<Alias> aliases = mAliasList.getAliases(identifier);
        return aliases.isEmpty() || aliases.stream().noneMatch(Alias::isDoNotFollow);
    }

    /**
     * Current control frequency
     * @return frequency in hertz
     */
    protected long getCurrentControlFrequency()
    {
        return mCurrentControlFrequency;
    }

    /**
     * Sets the current control frequency.
     * @param frequency that is now the control frequency
     * @param parentChannel channel configuration
     */
    public void setCurrentControlFrequency(long frequency, Channel parentChannel)
    {
        long previous = mCurrentControlFrequency;
        mCurrentControlFrequency = frequency;
        processControlFrequencyUpdate(previous, frequency, parentChannel);
    }

    /**
     * Subclass implementation to receive notification that the control channel frequency has changed when the source
     * is set for multiple frequencies, or in the case of DMR when the REST channel changes.  Subclass should remove
     * any traffic channels currently allocated against the new control frequency.
     *
     * @param previous frequency for the control channel (to remove from allocated channels)
     * @param current frequency for the control channel (to add to allocated channels)
     * @param channel for the current control channel
     */
    protected abstract void processControlFrequencyUpdate(long previous, long current, Channel channel);

    /**
     * Preferred tuner from a parent channel's tuner source configuration, so that traffic channels can inherit it.
     * @param parentChannel for the control channel
     * @return preferred tuner name, or null if the parent channel doesn't specify one.
     */
    protected static String getPreferredTuner(Channel parentChannel)
    {
        if(parentChannel != null)
        {
            SourceConfiguration sourceConfiguration = parentChannel.getSourceConfiguration();

            if(sourceConfiguration instanceof SourceConfigTuner tuner)
            {
                return tuner.getPreferredTuner();
            }
            else if(sourceConfiguration instanceof SourceConfigTunerMultipleFrequency multipleFrequency)
            {
                return multipleFrequency.getPreferredTuner();
            }
        }

        return null;
    }
}
