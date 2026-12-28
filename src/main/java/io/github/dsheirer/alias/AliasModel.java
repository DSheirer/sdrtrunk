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
package io.github.dsheirer.alias;

import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.AliasIDType;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.configuration.AliasListConfigurationIdentifier;
import io.github.dsheirer.playlist.UidAssigner;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Alias Model contains all aliases and is responsible for creation and management of alias lists.  Alias lists are a
 * set of aliases that all share a common alias list name and can be attached to a decoding channel for aliasing
 * identifiers produced by channel decoder(s).
 */
public class AliasModel
{
    private final static Logger mLog = LoggerFactory.getLogger(AliasModel.class);
    public static final String NO_ALIAS_LIST = "(No Alias List)";
    private ObservableList<Alias> mAliases = FXCollections.observableArrayList(Alias.extractor());
    private ObservableList<String> mAliasListNames = FXCollections.observableArrayList();
    private final UidAssigner<Alias> mUidAssigner = new UidAssigner<>(Alias::getUid, Alias::setUid);
    private final Map<String,AliasList> mAliasListMap = new HashMap<>();
    //Copy of mAliases for channels, which build their alias lists on processing threads while the JavaFX thread
    //changes mAliases.  The thread that changes mAliases replaces this copy after each add or remove, so a reader
    //never copies the list while it is changing.
    private volatile List<Alias> mAliasSnapshot = Collections.emptyList();
    private ObservableList<AliasListConfiguration> mAliasListConfigurations =
        FXCollections.observableArrayList(AliasListConfiguration.extractor());

    public AliasModel()
    {
        //First, so the other listeners see the uid of an added alias
        mAliases.addListener(mUidAssigner);
        mAliases.addListener(this::updateAliasSnapshot);
    }

    /**
     * Replaces the alias snapshot after aliases are added, removed or reordered.  Runs on the thread that changed the
     * alias list, after the change, so the copy is consistent.  Update events (alias property changes) don't change
     * which aliases are in the list, so they don't need a new copy.
     */
    private void updateAliasSnapshot(ListChangeListener.Change<? extends Alias> change)
    {
        while(change.next())
        {
            if(change.wasAdded() || change.wasRemoved() || change.wasPermutated())
            {
                mAliasSnapshot = Collections.unmodifiableList(new ArrayList<>(mAliases));
                return;
            }
        }
    }

    /**
     * Indicates if an alias was given a persistent uid since the last call, so the playlist needs saving.
     */
    public boolean consumeUidAssignments()
    {
        return mUidAssigner.consumeAssigned();
    }

    /**
     * Alias with the persistent uid, or null
     */
    public Alias getAliasByUid(int uid)
    {
        for(Alias alias: new java.util.ArrayList<>(mAliases))
        {
            if(alias.getUid() == uid)
            {
                return alias;
            }
        }

        return null;
    }

    public ObservableList<Alias> aliasList()
    {
        return mAliases;
    }

    public ObservableList<String> aliasListNames()
    {
        return mAliasListNames;
    }

    /**
     * Observable list of persisted alias list configurations.  Only alias lists with settings, like Radio Reference
     * system tracking, have a configuration.
     */
    public ObservableList<AliasListConfiguration> aliasListConfigurations()
    {
        return mAliasListConfigurations;
    }

    /**
     * Bulk loading of alias list configurations from a playlist.  Ignores configurations without a name and
     * duplicates of an earlier configuration's name.
     */
    public void addAliasListConfigurations(List<AliasListConfiguration> configurations)
    {
        if(configurations != null)
        {
            for(AliasListConfiguration configuration: configurations)
            {
                String name = configuration.getName();

                if(name != null && !name.isEmpty() && getAliasListConfiguration(name) == null)
                {
                    mAliasListConfigurations.add(configuration);
                    addAliasList(name);
                }
            }
        }
    }

    /**
     * Configuration for the named alias list.
     * @param aliasListName to find
     * @return configuration or null if the alias list doesn't have one
     */
    public AliasListConfiguration getAliasListConfiguration(String aliasListName)
    {
        if(aliasListName != null)
        {
            for(AliasListConfiguration configuration: mAliasListConfigurations)
            {
                if(aliasListName.equals(configuration.getName()))
                {
                    return configuration;
                }
            }
        }

        return null;
    }

    /**
     * Configuration for the named alias list, created when the alias list doesn't have one.
     * @param aliasListName for the configuration, not null or the (No Alias List) name
     * @return configuration
     */
    public AliasListConfiguration getOrCreateAliasListConfiguration(String aliasListName)
    {
        if(aliasListName == null || aliasListName.isEmpty() || aliasListName.equals(NO_ALIAS_LIST))
        {
            throw new IllegalArgumentException("Invalid alias list name [" + aliasListName + "]");
        }

        AliasListConfiguration configuration = getAliasListConfiguration(aliasListName);

        if(configuration == null)
        {
            configuration = new AliasListConfiguration(aliasListName);
            mAliasListConfigurations.add(configuration);
            addAliasList(aliasListName);
        }

        return configuration;
    }

    /**
     * Name of the first alias list that tracks the Radio Reference system.
     * @param systemId of the Radio Reference system
     * @return alias list name or null
     */
    public String getAliasListNameTracking(int systemId)
    {
        for(AliasListConfiguration configuration: mAliasListConfigurations)
        {
            if(configuration.isTracking(systemId))
            {
                return configuration.getName();
            }
        }

        return null;
    }

    /**
     * Clears and reloads the list of alias list names from the current set of aliases.
     */
    public void refreshAliasListNames()
    {
        mAliasListNames.clear();

        for(Alias alias : mAliases)
        {
            String aliasListName = alias.getAliasListName();

            if(aliasListName != null && !aliasListName.isEmpty() && !mAliasListNames.contains(aliasListName))
            {
                mAliasListNames.add(aliasListName);
            }
        }

        //Alias lists with a configuration exist even before they have any aliases
        for(AliasListConfiguration configuration: mAliasListConfigurations)
        {
            if(!mAliasListNames.contains(configuration.getName()))
            {
                mAliasListNames.add(configuration.getName());
            }
        }
    }

    /**
     * Renames the alias list across the set of aliases.
     * @param oldName currently used by the alias
     * @param newName to apply to the alias
     */
    public void renameAliasList(String oldName, String newName)
    {
        if(oldName == null || oldName.isEmpty() || newName == null || newName.isEmpty())
        {
            return;
        }

        mAliases.stream().filter(alias -> oldName.equals(alias.getAliasListName())).forEach(alias -> alias.setAliasListName(newName));

        AliasListConfiguration configuration = getAliasListConfiguration(oldName);

        if(configuration != null)
        {
            //Merging into an existing list keeps that list's configuration
            if(getAliasListConfiguration(newName) == null)
            {
                configuration.setName(newName);
            }
            else
            {
                mAliasListConfigurations.remove(configuration);
            }
        }
    }

    /**
     * Deletes any aliases that have the alias list name
     * @param aliasListName to delete
     */
    public void deleteAliasList(String aliasListName)
    {
        if(aliasListName == null || aliasListName.isEmpty())
        {
            return;
        }

        mAliases.removeIf(alias -> aliasListName.equals(alias.getAliasListName()));
        synchronized(mAliasListMap)
        {
            mAliasListMap.remove(aliasListName);
        }
        mAliasListConfigurations.removeIf(configuration -> aliasListName.equals(configuration.getName()));
    }

    /**
     * Adds the list of alias list names to the currently managed set of alias list names.
     * @param aliasListNames to add
     */
    public void addAliasListNames(List<String> aliasListNames)
    {
        for(String aliasListName : aliasListNames)
        {
            if(!mAliasListNames.contains(aliasListName))
            {
                mAliasListNames.add(aliasListName);
            }
        }
    }

    /**
     * Unmodifiable list of all aliases currently in the model
     */
    public List<Alias> getAliases()
    {
        return Collections.unmodifiableList(mAliases);
    }

    /**
     * Removes all aliases from the list and broadcasts the alias delete event for each
     */
    public void clear()
    {
        List<Alias> aliasToRemove = new ArrayList<>(mAliases);

        for(Alias alias: aliasToRemove)
        {
            removeAlias(alias);
        }

        mAliasListConfigurations.clear();
        mAliasListNames.clear();
    }

    /**
     * Returns an optional alias list associated with the identifier collection
     *
     * @return alias list or null
     */
    public AliasList getAliasList(IdentifierCollection identifierCollection)
    {
        if(identifierCollection != null)
        {
            return getAliasList(identifierCollection.getAliasListConfiguration());
        }

        return null;
    }

    /**
     * Retrieves an alias list specified by the alias list configuration identifier
     *
     * @param configurationIdentifier containing the name of an alias list
     * @return alias list or null.
     */
    public AliasList getAliasList(AliasListConfigurationIdentifier configurationIdentifier)
    {
        if(configurationIdentifier != null && configurationIdentifier.isValid())
        {
            return getAliasList(configurationIdentifier.getValue());
        }

        return null;
    }

    /**
     * Creates a new alias list containing all aliases that match the alias name, or returns a previously created and
     * cached alias list.  Returned alias list is automatically registered as a listener to this model so that any
     * updates to the list by the user will automatically be reflected in constructed alias lists.
     */
    public AliasList getAliasList(String name)
    {
        if(name == null || name.isEmpty())
        {
            return new AliasList(name);
        }

        //Channels request alias lists on processing threads while the JavaFX thread updates the alias model.  The
        //snapshot is read inside the lock: an alias that the JavaFX thread adds after this read is added to the cached
        //list by addToAliasList(), which waits for this lock, so the alias can't be missed.
        synchronized(mAliasListMap)
        {
            AliasList mapValue = mAliasListMap.get(name);
            if (mapValue != null)
            {
                return mapValue;
            }

            AliasList aliasList = new AliasList(name);

            //Overlap flags are published on the JavaFX thread, where they fire update events on the list's aliases.
            //Hold them until the list is complete and cached, so those events can't overlap the adds below.
            aliasList.holdOverlapUpdates();

            for(Alias alias : mAliasSnapshot)
            {
                if(alias.hasList() && alias.getAliasListName().equalsIgnoreCase(name))
                {
                    aliasList.addAlias(alias);
                }
            }

            mAliasListMap.put(name, aliasList);
            aliasList.releaseOverlapUpdates();

            return aliasList;
        }
    }

    /**
     * Returns a list of unique alias list names from across the alias set
     */
    public List<String> getListNames()
    {
        return mAliasListNames;
    }

    /**
     * Returns a list of alias group names for all aliases
     */
    public List<String> getGroupNames()
    {
        List<String> groupNames = new ArrayList<>();

        for(Alias alias : mAliases)
        {
            if(alias.hasGroup() && !groupNames.contains(alias.getGroup()))
            {
                groupNames.add(alias.getGroup());
            }
        }

        Collections.sort(groupNames);

        return groupNames;
    }

    /**
     * Bulk loading of aliases
     */
    public void addAliases(List<Alias> aliases)
    {
        removeAliases(aliases);
        mAliases.addAll(aliases);

        //Update the alias lists after the add change notification completes.  Adding an alias to an alias list can
        //flag talkgroup/radio overlaps on this and other aliases, which fires update changes on the alias list.  If
        //that happens from within a change listener, listeners registered later (e.g. the alias editor's filtered and
        //sorted views) receive the nested update before the add and their state is corrupted.
        for(Alias alias: aliases)
        {
            addToAliasList(alias);
        }
    }

    /**
     * Adds the alias to the model
     */
    public void addAlias(Alias alias)
    {
        if(mAliases.contains(alias))
        {
            removeAlias(alias);
        }

        mAliases.add(alias);
        addToAliasList(alias);
    }

    /**
     * Registers the alias list name and adds the alias to the cached alias list, if one exists.  Invoke after the
     * alias is added to the alias model, never from within a change listener on the alias model.
     */
    private void addToAliasList(Alias alias)
    {
        addAliasList(alias.getAliasListName());

        if(hasAliasList(alias.getAliasListName()))
        {
            getAliasList(alias.getAliasListName()).addAlias(alias);
        }
    }

    private boolean hasAliasList(String aliasListName)
    {
        if(aliasListName == null)
        {
            return false;
        }

        synchronized(mAliasListMap)
        {
            return mAliasListMap.containsKey(aliasListName);
        }
    }

    public void addAliasList(String aliasListName)
    {
        if(aliasListName != null && !aliasListName.isEmpty())
        {
            if(!mAliasListNames.contains(aliasListName))
            {
                mAliasListNames.add(aliasListName);
            }
        }
        else if(!mAliasListNames.contains(NO_ALIAS_LIST))
        {
            //This list allows users to view unassigned aliases so that they can move them to a valid alias list, but
            // it is not assignable to a channel
            mAliasListNames.add(NO_ALIAS_LIST);
        }
    }

    /**
     * Removes the alias from this model and an alias list (if one exists)
     */
    public void removeAlias(Alias alias)
    {
        if(alias != null)
        {
            mAliases.remove(alias);

            if(hasAliasList(alias.getAliasListName()))
            {
                getAliasList(alias.getAliasListName()).removeAlias(alias);
            }
        }
    }

    /**
     * Removes the list of aliases from this model and any alias lists that might contain each alias.
     * @param aliases
     */
    public void removeAliases(List<Alias> aliases)
    {
        if(aliases != null && !aliases.isEmpty())
        {
            mAliases.removeAll(aliases);

            for(Alias alias: aliases)
            {
                if(hasAliasList(alias.getAliasListName()))
                {
                    getAliasList(alias.getAliasListName()).removeAlias(alias);
                }
            }
        }
    }

    /**
     * Retrieves all aliases that match the alias list and have at least one alias ID of the specified type
     * @param aliasListName to search
     * @param type to find
     * @return list of aliases
     */
    public List<Alias> getAliases(String aliasListName, AliasIDType type)
    {
        List<Alias> aliases = new ArrayList<>();

        for(Alias alias : mAliases)
        {
            if(alias.hasList() && alias.getAliasListName().equalsIgnoreCase(aliasListName))
            {
                for(AliasID aliasID: alias.getAliasIdentifiers())
                {
                    if(aliasID.getType() == type)
                    {
                        aliases.add(alias);
                        break;
                    }
                }
            }
        }

        return aliases;
    }

    /**
     * Indicates that one or more of the aliases managed by this model are configured to stream to the specified
     * broadcast channel argument.
     * @param broadcastChannel to check
     * @return true if the broadcast channel is non-null, non-empty and at least one alias is configured to stream to
     * the specified stream name.
     */
    public boolean hasAliasesWithBroadcastChannel(String broadcastChannel)
    {
        if(broadcastChannel == null || broadcastChannel.isEmpty())
        {
            return false;
        }

        for(Alias alias: mAliases)
        {
            if(alias.hasBroadcastChannel(broadcastChannel))
            {
                return true;
            }
        }

        return false;
    }

    /**
     * Updates all aliases configured to stream to the previousStreamName with the updatedStreamName
     * @param previousStreamName to be removed
     * @param updatedStreamName to be added
     */
    public void updateBroadcastChannel(String previousStreamName, String updatedStreamName)
    {
        if(previousStreamName == null || previousStreamName.isEmpty() || updatedStreamName == null || updatedStreamName.isEmpty())
        {
            return;
        }

        for(Alias alias: mAliases)
        {
            if(alias.hasBroadcastChannel(previousStreamName))
            {
                for(BroadcastChannel broadcastChannel: alias.getBroadcastChannels())
                {
                    if(broadcastChannel.getChannelName().contentEquals(previousStreamName))
                    {
                        alias.removeAliasID(broadcastChannel);

                        if(!alias.hasBroadcastChannel(updatedStreamName))
                        {
                            alias.addAliasID(new BroadcastChannel(updatedStreamName));
                        }
                    }
                }
            }
        }
    }
}
