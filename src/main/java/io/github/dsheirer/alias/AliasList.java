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

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.ITetraNetworkAlias;
import io.github.dsheirer.alias.id.broadcast.BroadcastChannel;
import io.github.dsheirer.alias.id.dcs.Dcs;
import io.github.dsheirer.alias.id.callsign.Callsign;
import io.github.dsheirer.alias.id.esn.Esn;
import io.github.dsheirer.alias.id.priority.Priority;
import io.github.dsheirer.alias.id.radio.P25FullyQualifiedRadio;
import io.github.dsheirer.alias.id.radio.Radio;
import io.github.dsheirer.alias.id.radio.RadioRange;
import io.github.dsheirer.alias.id.status.UnitStatusID;
import io.github.dsheirer.alias.id.status.UserStatusID;
import io.github.dsheirer.alias.id.talkgroup.DMRTimeslotTalkgroup;
import io.github.dsheirer.alias.id.talkgroup.P25FullyQualifiedTalkgroup;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.alias.id.talkgroup.TalkgroupRange;
import io.github.dsheirer.alias.id.tone.TonesID;
import io.github.dsheirer.identifier.ITimeslotDependentIdentifier;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierCollection;
import io.github.dsheirer.identifier.dcs.DCSIdentifier;
import io.github.dsheirer.identifier.esn.ESNIdentifier;
import io.github.dsheirer.identifier.patch.PatchGroup;
import io.github.dsheirer.identifier.patch.PatchGroupIdentifier;
import io.github.dsheirer.identifier.radio.FullyQualifiedRadioIdentifier;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.identifier.status.UnitStatusIdentifier;
import io.github.dsheirer.identifier.status.UserStatusIdentifier;
import io.github.dsheirer.identifier.talkgroup.FullyQualifiedTalkgroupIdentifier;
import io.github.dsheirer.identifier.talkgroup.TalkgroupIdentifier;
import io.github.dsheirer.identifier.tone.ToneIdentifier;
import io.github.dsheirer.identifier.tone.ToneSequence;
import io.github.dsheirer.module.decode.squelch.dcs.DCSCode;
import io.github.dsheirer.module.decode.tetra.identifier.TetraRadioIdentifier;
import io.github.dsheirer.module.decode.tetra.identifier.TetraTalkgroupIdentifier;
import io.github.dsheirer.protocol.Protocol;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * List of aliases that share the same alias list name and provides convenient methods for looking up alias
 * objects that match an identifier.
 */
public class AliasList
{
    private final static Logger mLog = LoggerFactory.getLogger(AliasList.class);
    private Map<Protocol,TalkgroupAliasList> mTalkgroupProtocolMap = new EnumMap<>(Protocol.class);
    private Map<Protocol,RadioAliasList> mRadioProtocolMap = new EnumMap<>(Protocol.class);
    private Map<DCSCode,Alias> mDCSCodeAliasMap = new EnumMap<>(DCSCode.class);
    private Map<String,Alias> mESNMap = new HashMap<>();
    private Map<String,Alias> mCallsignMap = new HashMap<>();
    private Map<Integer,Alias> mUnitStatusMap = new HashMap<>();
    private Map<Integer,Alias> mUserStatusMap = new HashMap<>();
    private Map<ToneSequence,Alias> mToneSequenceMap = new HashMap<>();
    private boolean mHasAliasActions = false;
    private String mName;
    private ObservableList<Alias> mAliases = FXCollections.observableArrayList(Alias.extractor());
    //Overlap flags detected by this alias list.  This set is the record: the flags are published to the alias
    //identifiers' overlap properties on the JavaFX thread, and validate() reads this set so it doesn't depend on when
    //a publish runs.  Guards itself and the two fields below.
    private final Set<AliasID> mOverlapIds = Collections.newSetFromMap(new IdentityHashMap<>());
    //Alias identifiers whose overlap flag changed while publishing is held, published when it's released
    private final Set<AliasID> mHeldOverlapIds = Collections.newSetFromMap(new IdentityHashMap<>());
    private boolean mOverlapUpdatesHeld = false;

    /**
     * List of aliases where all aliases share the same list name.  Contains
     * several methods for alias lookup from identifier values, like talkgroups.
     *
     * Responds to alias change events to keep the internal alias list updated.
     */
    public AliasList(String name)
    {
        mName = name;
    }

    /**
     * Indicates if this alias list flagged the alias identifier as overlapping, or if its overlap property is set.
     */
    private boolean hasOverlap(AliasID aliasID)
    {
        return isOverlapRecorded(aliasID) || aliasID.overlapProperty().get();
    }

    /**
     * Indicates if this alias list currently has the alias identifier flagged as overlapping.
     */
    private boolean isOverlapRecorded(AliasID aliasID)
    {
        synchronized(mOverlapIds)
        {
            return mOverlapIds.contains(aliasID);
        }
    }

    /**
     * Records the overlap state of the alias identifier and sets it on the identifier's overlap property.
     *
     * The overlap property is observed (via the alias extractor) by the alias model's observable list and by this
     * list's aliases, so setting it fires list update events on the thread that sets it.  Changes made through the
     * alias model (the alias editor, imports, playlist loads) set it right away on the thread making the change, so
     * those events stay on that thread along with the model's own change events.
     *
     * Channels build their alias lists on processing threads.  While a list is built its flags are held, and they're
     * then published on the JavaFX thread (see releaseOverlapUpdates()), since setting them on the processing thread
     * would fire events while the JavaFX thread is using the alias editor's views.
     */
    private void setOverlap(AliasID aliasID, boolean overlap)
    {
        synchronized(mOverlapIds)
        {
            if(overlap)
            {
                mOverlapIds.add(aliasID);
            }
            else
            {
                mOverlapIds.remove(aliasID);
            }

            if(mOverlapUpdatesHeld)
            {
                mHeldOverlapIds.add(aliasID);
                return;
            }
        }

        aliasID.setOverlap(overlap);
    }

    /**
     * Holds overlap flag changes until releaseOverlapUpdates() is invoked.  The alias model holds them while a
     * channel builds this list on a processing thread: a published flag fires update events on this list's aliases,
     * which must not happen on another thread while the processing thread is still adding aliases to it.
     */
    void holdOverlapUpdates()
    {
        synchronized(mOverlapIds)
        {
            mOverlapUpdatesHeld = true;
        }
    }

    /**
     * Publishes the overlap flags that changed while they were held, on the JavaFX thread, and sets later changes as
     * they happen.
     *
     * The published value is read from this list's record when the publish runs, not captured here.  If the JavaFX
     * thread changes a flag (for example, deleting an overlapping alias clears it) before the queued publish runs, the
     * publish applies that newer state instead of overwriting it with the state from the build.
     */
    void releaseOverlapUpdates()
    {
        List<AliasID> held;

        synchronized(mOverlapIds)
        {
            mOverlapUpdatesHeld = false;
            held = new ArrayList<>(mHeldOverlapIds);
            mHeldOverlapIds.clear();
        }

        if(held.isEmpty())
        {
            return;
        }

        Runnable publish = () -> {
            for(AliasID aliasID: held)
            {
                aliasID.setOverlap(isOverlapRecorded(aliasID));
            }
        };

        if(Platform.isFxApplicationThread())
        {
            publish.run();
            return;
        }

        try
        {
            Platform.runLater(publish);
        }
        catch(IllegalStateException ise)
        {
            //The JavaFX toolkit isn't running (headless/tests) so there are no JavaFX observers to protect
            publish.run();
        }
    }

    /**
     * Observable list of aliases contained in this alias list
     */
    public ObservableList<Alias> aliases()
    {
        return mAliases;
    }

    /**
     * Adds the alias to this list
     */
    public void addAlias(Alias alias)
    {
        if(alias != null)
        {
            alias.getAliasIdentifiers().stream().forEach(aliasID -> addAliasID(aliasID, alias));
        }

        if(alias.hasActions())
        {
            mHasAliasActions = true;
        }

        if(!mAliases.contains(alias))
        {
            mAliases.add(alias);
        }
    }

    /**
     * Adds the alias and alias identifier to the internal type mapping.
     */
    private void addAliasID(AliasID id, Alias alias)
    {
        if(id.isValid())
        {
            try
            {
                switch(id.getType())
                {
                    case TALKGROUP:
                    case DMR_TIMESLOT_TALKGROUP:
                    case TETRA_TALKGROUP:
                    case NXDN_TYPE_D_TALKGROUP:
                        Talkgroup talkgroup = (Talkgroup)id;

                        TalkgroupAliasList talkgroupAliasList = mTalkgroupProtocolMap.get(talkgroup.getProtocol());

                        if(talkgroupAliasList == null)
                        {
                            talkgroupAliasList = new TalkgroupAliasList();
                            mTalkgroupProtocolMap.put(talkgroup.getProtocol(), talkgroupAliasList);
                        }

                        talkgroupAliasList.add(talkgroup, alias);
                        break;
                    case TALKGROUP_RANGE:
                    case NXDN_TYPE_D_TALKGROUP_RANGE:
                        TalkgroupRange talkgroupRange = (TalkgroupRange)id;

                        TalkgroupAliasList talkgroupRangeAliasList = mTalkgroupProtocolMap.get(talkgroupRange.getProtocol());

                        if(talkgroupRangeAliasList == null)
                        {
                            talkgroupRangeAliasList = new TalkgroupAliasList();
                            mTalkgroupProtocolMap.put(talkgroupRange.getProtocol(), talkgroupRangeAliasList);
                        }

                        talkgroupRangeAliasList.add(talkgroupRange, alias);
                        break;
                    case P25_FULLY_QUALIFIED_RADIO_ID:
                        P25FullyQualifiedRadio qualifiedRadio = (P25FullyQualifiedRadio) id;

                        RadioAliasList p25RadioAliasList = mRadioProtocolMap.get(qualifiedRadio.getProtocol());

                        if(p25RadioAliasList == null)
                        {
                            p25RadioAliasList = new RadioAliasList();
                            mRadioProtocolMap.put(qualifiedRadio.getProtocol(), p25RadioAliasList);
                        }

                        p25RadioAliasList.add(qualifiedRadio, alias);
                        break;
                    case P25_FULLY_QUALIFIED_TALKGROUP:
                        P25FullyQualifiedTalkgroup qualifiedTalkgroup = (P25FullyQualifiedTalkgroup) id;

                        TalkgroupAliasList p25TalkgroupAliasList = mTalkgroupProtocolMap.get(qualifiedTalkgroup.getProtocol());

                        if(p25TalkgroupAliasList == null)
                        {
                            p25TalkgroupAliasList = new TalkgroupAliasList();
                            mTalkgroupProtocolMap.put(qualifiedTalkgroup.getProtocol(), p25TalkgroupAliasList);
                        }

                        p25TalkgroupAliasList.add(qualifiedTalkgroup, alias);
                        break;
                    case RADIO_ID:
                    case NXDN_TYPE_D_RADIO_ID:
                    case TETRA_RADIO_ID:
                        Radio radio = (Radio)id;

                        RadioAliasList radioAliasList = mRadioProtocolMap.get(radio.getProtocol());

                        if(radioAliasList == null)
                        {
                            radioAliasList = new RadioAliasList();
                            mRadioProtocolMap.put(radio.getProtocol(), radioAliasList);
                        }

                        radioAliasList.add(radio, alias);
                        break;
                    case RADIO_ID_RANGE:
                    case NXDN_TYPE_D_RADIO_ID_RANGE:
                        RadioRange radioRange = (RadioRange)id;

                        RadioAliasList radioRangeAliasList = mRadioProtocolMap.get(radioRange.getProtocol());

                        if(radioRangeAliasList == null)
                        {
                            radioRangeAliasList = new RadioAliasList();
                            mRadioProtocolMap.put(radioRange.getProtocol(), radioRangeAliasList);
                        }

                        radioRangeAliasList.add(radioRange, alias);
                        break;
                    case DCS:
                        if(id instanceof Dcs dcs)
                        {
                            mDCSCodeAliasMap.put(dcs.getDCSCode(), alias);
                        }
                        break;
                    case CALLSIGN:
                        String callsign = ((Callsign)id).getNormalizedCallsign();

                        if(callsign != null)
                        {
                            mCallsignMap.put(callsign, alias);
                        }
                        break;
                    case ESN:
                        String esn = ((Esn)id).getEsn();

                        if(esn != null && !esn.isEmpty())
                        {
                            mESNMap.put(esn.toLowerCase(), alias);
                        }
                        break;
                    case STATUS:
                        int userStatus = ((UserStatusID)id).getStatus();

                        if(mUserStatusMap.containsKey(userStatus) && !mUserStatusMap.get(userStatus).equals(alias))
                        {
                            setOverlap(id, true);

                            Alias existing = mUserStatusMap.get(userStatus);

                            for(AliasID aliasID: existing.getAliasIdentifiers())
                            {
                                if(aliasID instanceof UserStatusID && ((UserStatusID)aliasID).getStatus() == userStatus)
                                {
                                    setOverlap(aliasID, true);
                                }
                            }
                        }
                        mUserStatusMap.put(userStatus, alias);
                        break;
                    case UNIT_STATUS:
                        int unitStatus = ((UnitStatusID)id).getStatus();

                        if(mUnitStatusMap.containsKey(unitStatus) && !mUnitStatusMap.get(unitStatus).equals(alias))
                        {
                            setOverlap(id, true);

                            Alias existing = mUnitStatusMap.get(unitStatus);

                            for(AliasID aliasID: existing.getAliasIdentifiers())
                            {
                                if(aliasID instanceof UnitStatusID && ((UnitStatusID)aliasID).getStatus() == unitStatus)
                                {
                                    setOverlap(aliasID, true);
                                }
                            }
                        }
                        mUnitStatusMap.put(unitStatus, alias);
                        break;
                    case TONES:
                        ToneSequence toneSequence = ((TonesID)id).getToneSequence();

                        if(toneSequence != null)
                        {
                            if(mToneSequenceMap.containsKey(toneSequence) && !mToneSequenceMap.get(toneSequence).equals(alias))
                            {
                                setOverlap(id, true);

                                Alias existing = mToneSequenceMap.get(toneSequence);

                                for(AliasID aliasID: existing.getAliasIdentifiers())
                                {
                                    if(aliasID instanceof TonesID && aliasID.equals(id))
                                    {
                                        setOverlap(aliasID, true);
                                    }
                                }
                            }
                            else
                            {
                                mToneSequenceMap.put(toneSequence, alias);
                            }
                        }
                        break;
                }
            }
            catch(Exception e)
            {
                mLog.error("Couldn't add alias ID " + id + " for alias " + alias);
            }
        }
    }

    /**
     * Removes the alias from this list
     */
    public void removeAlias(Alias alias)
    {
        //Note: because the alias' identifiers could have changed from when we initially added the alias, we have to
        //inspect every collection and map to remove the alias completely.
        mAliases.remove(alias);

        mTalkgroupProtocolMap.values().stream().forEach(talkgroupAliasList -> talkgroupAliasList.remove(alias));
        mRadioProtocolMap.values().stream().forEach(radioAliasList -> radioAliasList.remove(alias));

        Collection<Alias> collection = Collections.singleton(alias);
        mESNMap.values().removeAll(collection);
        mCallsignMap.values().removeAll(collection);
        mUnitStatusMap.values().removeAll(collection);
        mUserStatusMap.values().removeAll(collection);
        mToneSequenceMap.values().removeAll(collection);
        mDCSCodeAliasMap.values().removeAll(collection);

        validate();
    }

    /**
     * Identifies all aliases with an alias identifier that has the overlap flag set, resets the flag, and then readds
     * each alias back to this alias list so that overlap can be detected again.
     */
    public void validate()
    {
        Set<Alias> overlapAliases = new HashSet<>();

        List<Alias> aliases = new ArrayList<>(mAliases);

        for(Alias alias: aliases)
        {
            for(AliasID aliasID: alias.getAliasIdentifiers())
            {
                if(hasOverlap(aliasID))
                {
                    setOverlap(aliasID, false);
                    overlapAliases.add(alias);
                }
            }
        }

        overlapAliases.stream().forEach(alias -> addAlias(alias));
    }

    /**
     * Lookup alias by callsign, without regard to case.
     */
    public Alias getCallsignAlias(String callsign)
    {
        String normalized = Callsign.normalize(callsign);
        return normalized != null ? mCallsignMap.get(normalized) : null;
    }

    /**
     * Lookup alias by ESN
     */
    public Alias getESNAlias(String esn)
    {
        Alias alias = null;

        if(esn != null)
        {
            alias = mESNMap.get(esn);
        }

        return alias;
    }

    /**
     * Alias list name
     */
    public String toString()
    {
        return mName;
    }

    /**
     * Alias list name
     */
    @JacksonXmlProperty(isAttribute = true, localName = "name")
    public String getName()
    {
        return mName;
    }

    /**
     * Indicates if this alias list has a non-null, non-empty name
     */
    private boolean hasName()
    {
        return mName != null && !mName.isEmpty();
    }

    /**
     * Updates the alias by removing it from this list and then adding it back to this list when the list name matches.
     */
    public void updateAlias(Alias alias)
    {
        removeAlias(alias);

        if(hasName() && getName().equals(alias.getAliasListName()))
        {
            addAlias(alias);
        }
    }

    /**
     * Returns an optional alias that is associated with the identifier
      * @param identifier to alias
     * @return list of alias or empty list
     */
    public List<Alias> getAliases(Identifier identifier)
    {
        if(identifier != null)
        {
            switch(identifier.getForm())
            {
                case TALKGROUP:
                    TalkgroupIdentifier talkgroup = (TalkgroupIdentifier)identifier;

                    TalkgroupAliasList talkgroupAliasList = mTalkgroupProtocolMap.get(identifier.getProtocol());

                    if(talkgroupAliasList != null)
                    {
                        return toList(talkgroupAliasList.getAlias(talkgroup));
                    }
                    break;
                case PATCH_GROUP:
                    List<Alias> aliases = new ArrayList<>();

                    PatchGroupIdentifier patchGroupIdentifier = (PatchGroupIdentifier)identifier;
                    PatchGroup patchGroup = patchGroupIdentifier.getValue();

                    TalkgroupAliasList patchGroupAliasList = mTalkgroupProtocolMap.get(patchGroupIdentifier.getProtocol());

                    if(patchGroupAliasList != null)
                    {
                        Alias alias = patchGroupAliasList.getAlias(patchGroup.getPatchGroup());

                        if(alias != null)
                        {
                            aliases.add(alias);
                        }

                        for(TalkgroupIdentifier patchedTalkgroup: patchGroup.getPatchedTalkgroupIdentifiers())
                        {
                            Alias patchedTalkgroupAlias = patchGroupAliasList.getAlias(patchedTalkgroup);

                            if(patchedTalkgroupAlias != null && !aliases.contains(patchedTalkgroupAlias))
                            {
                                aliases.add(patchedTalkgroupAlias);
                            }
                        }
                    }

                    if(patchGroup.hasPatchedRadios())
                    {
                        RadioAliasList radioAliasList = mRadioProtocolMap.get(patchGroupIdentifier.getProtocol());

                        if(radioAliasList != null)
                        {
                            for(RadioIdentifier patchedRadio: patchGroup.getPatchedRadioIdentifiers())
                            {
                                Alias patchedRadioAlias = radioAliasList.getAlias(patchedRadio);

                                if(patchedRadioAlias != null && !aliases.contains(patchedRadioAlias))
                                {
                                    aliases.add(patchedRadioAlias);
                                }
                            }
                        }
                    }

                    return aliases;
                case RADIO:
                    RadioIdentifier radio = (RadioIdentifier)identifier;

                    //A pseudo identity is a random temporary address that could match an unrelated radio's alias
                    if(radio.isPseudo())
                    {
                        return Collections.emptyList();
                    }

                    RadioAliasList radioAliasList = mRadioProtocolMap.get(identifier.getProtocol());

                    if(radioAliasList != null)
                    {
                        return toList(radioAliasList.getAlias(radio));
                    }
                    break;
                case CALLSIGN:
                    if(identifier.getValue() instanceof String callsign)
                    {
                        return toList(getCallsignAlias(callsign));
                    }
                    break;
                case ESN:
                    if(identifier instanceof ESNIdentifier)
                    {
                        return toList(getESNAlias(((ESNIdentifier)identifier).getValue()));
                    }
                    break;
                case UNIT_STATUS:
                    if(identifier instanceof UnitStatusIdentifier)
                    {
                        int status = ((UnitStatusIdentifier)identifier).getValue();
                        return toList(mUserStatusMap.get(status));
                    }
                    break;
                case USER_STATUS:
                    if(identifier instanceof UserStatusIdentifier)
                    {
                        int status = ((UserStatusIdentifier)identifier).getValue();
                        return toList(mUserStatusMap.get(status));
                    }
                    break;
                case TONE:
                    if(identifier instanceof ToneIdentifier toneIdentifier)
                    {
                        ToneSequence toneSequence = toneIdentifier.getValue();

                        if(toneSequence != null && toneSequence.hasTones())
                        {
                            for(Map.Entry<ToneSequence,Alias> entry: mToneSequenceMap.entrySet())
                            {
                                if(entry.getKey().isContainedIn(toneSequence))
                                {
                                    return toList(entry.getValue());
                                }
                            }
                        }
                    }
                    else if(identifier instanceof DCSIdentifier dcsIdentifier)
                    {
                        DCSCode dcsCode = dcsIdentifier.getValue();

                        if(dcsCode != null)
                        {
                            Alias alias = mDCSCodeAliasMap.get(dcsCode);

                            //A DCS code is received as any code that shares its stream (e.g. 023 inverted is
                            //received as 047 normal), so an alias for an equivalent code also matches.
                            if(alias == null)
                            {
                                for(DCSCode equivalent: dcsCode.getEquivalentCodes())
                                {
                                    alias = mDCSCodeAliasMap.get(equivalent);

                                    if(alias != null)
                                    {
                                        break;
                                    }
                                }
                            }

                            return toList(alias);
                        }
                    }
                    break;
            }
        }

        return Collections.emptyList();
    }

    /**
     * Alias for a talkgroup that is identified by its stored values instead of an identifier instance, for example a
     * talkgroup from the call database.
     * @param protocol of the talkgroup
     * @param value of the talkgroup
     * @param fullyQualifiedAddress (wacn.system.id) of a fully qualified talkgroup, or null
     * @return alias or null
     */
    public Alias getTalkgroupAlias(Protocol protocol, int value, String fullyQualifiedAddress)
    {
        return getTalkgroupAlias(protocol, value, fullyQualifiedAddress, 0);
    }

    /**
     * Alias for a talkgroup that is identified by its stored values instead of an identifier instance, for example a
     * talkgroup from the call database.
     * @param protocol of the talkgroup
     * @param value of the talkgroup
     * @param fullyQualifiedAddress (wacn.system.id) of a fully qualified talkgroup, or null
     * @param timeslot of the call (DMR), or 0: an alias limited to that timeslot takes precedence over an alias for any
     * timeslot.
     * @return alias or null
     */
    public Alias getTalkgroupAlias(Protocol protocol, int value, String fullyQualifiedAddress, int timeslot)
    {
        TalkgroupAliasList talkgroupAliasList = protocol != null ? mTalkgroupProtocolMap.get(protocol) : null;
        return talkgroupAliasList != null ? talkgroupAliasList.getAlias(value, fullyQualifiedAddress, timeslot) : null;
    }

    /**
     * Alias for a radio that is identified by its stored values instead of an identifier instance, for example a
     * radio from the call database.
     * @param protocol of the radio
     * @param value of the radio
     * @param fullyQualifiedAddress (wacn.system.id) of a fully qualified radio, or null
     * @return alias or null
     */
    public Alias getRadioAlias(Protocol protocol, int value, String fullyQualifiedAddress)
    {
        RadioAliasList radioAliasList = protocol != null ? mRadioProtocolMap.get(protocol) : null;
        return radioAliasList != null ? radioAliasList.getAlias(value, fullyQualifiedAddress) : null;
    }

    private static List<Alias> toList(Alias alias)
    {
        if(alias != null)
        {
            return Collections.singletonList(alias);
        }

        return Collections.emptyList();
    }

    /**
     * Indicates if any of the identifiers contain a broadcast channel for streaming of audio.
     * @param identifierCollection to inspect
     * @return true if the identifier collection is designated for streaming to one or more channels.
     */
    public boolean isStreamable(IdentifierCollection identifierCollection)
    {
        for(Identifier identifier: identifierCollection.getIdentifiers())
        {
            List<Alias> aliases = getAliases(identifier);

            for(Alias alias: aliases)
            {
                if(alias != null && alias.isStreamable())
                {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Indicates if any of the identifiers have been identified for recording.
     * @param identifierCollection to inspect
     * @return true if recordable.
     */
    public boolean isRecordable(IdentifierCollection identifierCollection)
    {
        for(Identifier identifier: identifierCollection.getIdentifiers())
        {
            List<Alias> aliases = getAliases(identifier);

            for(Alias alias: aliases)
            {
                if(alias != null && alias.isRecordable())
                {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * Indicates if any of the aliases in this list have an associated alias action
     */
    public boolean hasAliasActions()
    {
        return mHasAliasActions;
    }

    /**
     * Returns the lowest audio playback priority specified by aliases for identifiers in the
     * identifier collection.
     *
     * @param identifierCollection to inspect for audio priority
     * @return audio playback priority
     */
    public int getAudioPlaybackPriority(IdentifierCollection identifierCollection)
    {
        int priority = Priority.DEFAULT_PRIORITY;

        for(Identifier identifier: identifierCollection.getIdentifiers())
        {
            List<Alias> aliases = getAliases(identifier);

            for(Alias alias: aliases)
            {
                if(alias != null && alias.getPlaybackPriority() < priority)
                {
                    priority = alias.getPlaybackPriority();
                }
            }
        }

        return priority;
    }

    /**
     * Returns a list of streaming broadcast channels specified for any of the identifiers in the collection.
     *
     * @return list of broadcast channels or an empty list
     */
    public List<BroadcastChannel> getBroadcastChannels(IdentifierCollection identifierCollection)
    {
        List<BroadcastChannel> channels = new ArrayList<>();

        for(Identifier identifier: identifierCollection.getIdentifiers())
        {
            List<Alias> aliases = getAliases(identifier);

            for(Alias alias: aliases)
            {
                if(alias != null && alias.isStreamable())
                {
                    for(BroadcastChannel broadcastChannel: alias.getBroadcastChannels())
                    {
                        if(!channels.contains(broadcastChannel))
                        {
                            channels.add(broadcastChannel);
                        }
                    }
                }
            }
        }

        return channels;
    }

    /**
     * Listing of talkgroups and ranges for a specific protocol
     */
    public class TalkgroupAliasList
    {
        private Map<String,Alias> mFullyQualifiedTalkgroupAliasMap = new HashMap<>();
        private Map<Integer,Alias> mTalkgroupAliasMap = new TreeMap<>();
        //Talkgroup aliases limited to one timeslot (DMR), by timeslot, then talkgroup value
        private Map<Integer,Map<Integer,Alias>> mTimeslotTalkgroupAliasMap = new HashMap<>();
        private Map<TalkgroupRange, Alias> mTalkgroupRangeAliasMap = new HashMap<>();

        public TalkgroupAliasList()
        {
        }

        public Alias getAlias(TalkgroupIdentifier identifier)
        {
            //Attempt to do a fully qualified identifier match only
            if(identifier instanceof FullyQualifiedTalkgroupIdentifier fqti)
            {
                return getAlias(fqti.getValue(), fqti.getFullyQualifiedTalkgroupAddress());
            }

            //Match a TETRA network specific alias first
            if(identifier instanceof TetraTalkgroupIdentifier tetra && tetra.isFullyQualified())
            {
                Alias alias = mFullyQualifiedTalkgroupAliasMap.get(tetra.getMcc() + "." + tetra.getMnc() + "." +
                    tetra.getValue());

                if(alias != null)
                {
                    return alias;
                }
            }

            int timeslot = identifier instanceof ITimeslotDependentIdentifier timeslotIdentifier ?
                timeslotIdentifier.getTimeslot() : 0;
            return getAlias(identifier.getValue(), null, timeslot);
        }

        /**
         * Alias for a talkgroup value, or for a fully qualified talkgroup address.
         * @param value of the talkgroup
         * @param fullyQualifiedAddress (wacn.system.id) for a fully qualified talkgroup, which is matched exclusively,
         * or null.
         */
        public Alias getAlias(int value, String fullyQualifiedAddress)
        {
            return getAlias(value, fullyQualifiedAddress, 0);
        }

        /**
         * Alias for a talkgroup value, or for a fully qualified talkgroup address.
         * @param value of the talkgroup
         * @param fullyQualifiedAddress (wacn.system.id) for a fully qualified talkgroup, which is matched exclusively,
         * or null.
         * @param timeslot the talkgroup was used on (DMR), or 0: an alias limited to that timeslot takes precedence
         * over an alias for any timeslot.
         */
        public Alias getAlias(int value, String fullyQualifiedAddress, int timeslot)
        {
            if(fullyQualifiedAddress != null)
            {
                return mFullyQualifiedTalkgroupAliasMap.get(fullyQualifiedAddress);
            }

            //Attempt to match the talkgroup value

            //An alias limited to the talkgroup's timeslot takes precedence over an alias for any timeslot
            if(timeslot > 0)
            {
                Map<Integer,Alias> timeslotMap = mTimeslotTalkgroupAliasMap.get(timeslot);

                if(timeslotMap != null)
                {
                    Alias timeslotAlias = timeslotMap.get(value);

                    if(timeslotAlias != null)
                    {
                        return timeslotAlias;
                    }
                }
            }

            Alias mapValue = mTalkgroupAliasMap.get(value);
            if (mapValue != null)
            {
                return mapValue;
            }

            //Alternatively, match the talkgroup to any talkgroup ranges
            for(Map.Entry<TalkgroupRange, Alias> entry : mTalkgroupRangeAliasMap.entrySet())
            {
                if(entry.getKey().contains(value))
                {
                    return entry.getValue();
                }
            }

            return null;
        }

        public void add(Talkgroup talkgroup, Alias alias)
        {
            if(talkgroup instanceof ITetraNetworkAlias tetra && tetra.isNetworkSpecific())
            {
                Alias existing = mFullyQualifiedTalkgroupAliasMap.get(tetra.getHashKey());

                if(existing != null && !existing.equals(alias))
                {
                    setOverlap(talkgroup, true);
                }
                else
                {
                    mFullyQualifiedTalkgroupAliasMap.put(tetra.getHashKey(), alias);
                }
            }
            else if(talkgroup instanceof P25FullyQualifiedTalkgroup fqt)
            {
                //Detect collisions
                if(mFullyQualifiedTalkgroupAliasMap.containsKey(fqt.getHashKey()))
                {
                    Alias existing = mFullyQualifiedTalkgroupAliasMap.get(fqt.getHashKey());

                    if(!existing.equals(alias))
                    {
                        setOverlap(fqt, true);

                        for(AliasID aliasID: existing.getAliasIdentifiers())
                        {
                            if(aliasID instanceof P25FullyQualifiedTalkgroup existingFqt &&
                                    existingFqt.getHashKey().contentEquals(fqt.getHashKey()))
                            {
                                setOverlap(aliasID, true);
                            }
                        }
                    }
                }
                else
                {
                    mFullyQualifiedTalkgroupAliasMap.put(fqt.getHashKey(), alias);
                }
            }
            else if(talkgroup instanceof DMRTimeslotTalkgroup timeslotTalkgroup)
            {
                Map<Integer,Alias> timeslotMap = mTimeslotTalkgroupAliasMap.computeIfAbsent(timeslotTalkgroup.getTimeslot(),
                    timeslot -> new TreeMap<>());

                //Detect talkgroup collisions within the timeslot and set overlap flag for both
                Alias existing = timeslotMap.get(talkgroup.getValue());

                if(existing != null && !existing.equals(alias))
                {
                    setOverlap(talkgroup, true);

                    for(AliasID aliasID: existing.getAliasIdentifiers())
                    {
                        if(aliasID instanceof DMRTimeslotTalkgroup existingTalkgroup &&
                            existingTalkgroup.getValue() == timeslotTalkgroup.getValue() &&
                            existingTalkgroup.getTimeslot() == timeslotTalkgroup.getTimeslot())
                        {
                            setOverlap(aliasID, true);
                        }
                    }
                }

                timeslotMap.put(talkgroup.getValue(), alias);
            }
            else
            {
                //Detect talkgroup collisions and set overlap flag for both
                if(mTalkgroupAliasMap.containsKey(talkgroup.getValue()))
                {
                    Alias existing = mTalkgroupAliasMap.get(talkgroup.getValue());

                    if(!existing.equals(alias))
                    {
                        setOverlap(talkgroup, true);

                        for(AliasID aliasID: existing.getAliasIdentifiers())
                        {
                            if(aliasID instanceof Talkgroup && ((Talkgroup)aliasID).getValue() == talkgroup.getValue() &&
                                !(aliasID instanceof DMRTimeslotTalkgroup))
                            {
                                setOverlap(aliasID, true);
                            }
                        }
                    }
                }

                mTalkgroupAliasMap.put(talkgroup.getValue(), alias);
            }
        }

        public void add(TalkgroupRange talkgroupRange, Alias alias)
        {
            //Log warning if the new talkgroup range overlaps with any existing ranges
            for(Map.Entry<TalkgroupRange,Alias> entry: mTalkgroupRangeAliasMap.entrySet())
            {
                if(talkgroupRange.overlaps(entry.getKey()) && !entry.getValue().equals(alias))
                {
                    setOverlap(talkgroupRange, true);
                    setOverlap(entry.getKey(), true);
                }
            }

            mTalkgroupRangeAliasMap.put(talkgroupRange, alias);
        }

        /**
         * Removes the alias from both the talkgroup and the talkgroup range maps.
         */
        public void remove(Alias alias)
        {
            mFullyQualifiedTalkgroupAliasMap.values().removeAll(Collections.singleton(alias));
            mTalkgroupAliasMap.values().removeAll(Collections.singleton(alias));
            mTimeslotTalkgroupAliasMap.values().forEach(map -> map.values().removeAll(Collections.singleton(alias)));
            mTalkgroupRangeAliasMap.values().removeAll(Collections.singleton(alias));
        }
    }

    /**
     * Listing of radio IDs and ranges for a specific protocol
     */
    public class RadioAliasList
    {
        private Map<String,Alias> mFullyQualifiedRadioAliasMap = new HashMap<>();
        private Map<Integer,Alias> mRadioAliasMap = new TreeMap<>();
        private Map<RadioRange, Alias> mRadioRangeAliasMap = new HashMap<>();

        public RadioAliasList()
        {
        }

        public Alias getAlias(RadioIdentifier identifier)
        {
            //Match fully qualified identifier only.
            if(identifier instanceof FullyQualifiedRadioIdentifier fqri)
            {
                return getAlias(fqri.getValue(), fqri.getFullyQualifiedRadioAddress());
            }

            //Match a TETRA network specific alias first
            if(identifier instanceof TetraRadioIdentifier tetra && tetra.isFullyQualified())
            {
                Alias alias = mFullyQualifiedRadioAliasMap.get(tetra.getMcc() + "." + tetra.getMnc() + "." +
                    tetra.getValue());

                if(alias != null)
                {
                    return alias;
                }
            }

            return getAlias(identifier.getValue(), null);
        }

        /**
         * Alias for a radio value, or for a fully qualified radio address.
         * @param value of the radio
         * @param fullyQualifiedAddress (wacn.system.id) for a fully qualified radio, which is matched exclusively, or
         * null.
         */
        public Alias getAlias(int value, String fullyQualifiedAddress)
        {
            if(fullyQualifiedAddress != null)
            {
                return mFullyQualifiedRadioAliasMap.get(fullyQualifiedAddress);
            }

            //Attempt to match against the radio identifier

            Alias mapValue = mRadioAliasMap.get(value);
            if(mapValue != null)
            {
                return mapValue;
            }

            //Alternatively, attempt to match the radio address against any radio ranges.
            for(Map.Entry<RadioRange, Alias> entry : mRadioRangeAliasMap.entrySet())
            {
                if(entry.getKey().contains(value))
                {
                    return entry.getValue();
                }
            }

            return null;
        }

        public void add(Radio radio, Alias alias)
        {
            if(radio instanceof ITetraNetworkAlias tetra && tetra.isNetworkSpecific())
            {
                Alias existing = mFullyQualifiedRadioAliasMap.get(tetra.getHashKey());

                if(existing != null && !existing.equals(alias))
                {
                    setOverlap(radio, true);
                }
                else
                {
                    mFullyQualifiedRadioAliasMap.put(tetra.getHashKey(), alias);
                }
            }
            else if(radio instanceof P25FullyQualifiedRadio fqr)
            {
                //Detect collisions
                if(mFullyQualifiedRadioAliasMap.containsKey(fqr.getHashKey()))
                {
                    Alias existing = mFullyQualifiedRadioAliasMap.get(fqr.getHashKey());

                    if(!existing.equals(alias))
                    {
                        setOverlap(fqr, true);

                        for(AliasID aliasID: existing.getAliasIdentifiers())
                        {
                            if(aliasID instanceof P25FullyQualifiedRadio existingFqr &&
                                    existingFqr.getHashKey().contentEquals(fqr.getHashKey()))
                            {
                                setOverlap(aliasID, true);
                            }
                        }
                    }
                }
                else
                {
                    mFullyQualifiedRadioAliasMap.put(fqr.getHashKey(), alias);
                }
            }
            else
            {
                //Detect collisions
                if(mRadioAliasMap.containsKey(radio.getValue()))
                {
                    Alias existing = mRadioAliasMap.get(radio.getValue());

                    if(!existing.equals(alias))
                    {
                        setOverlap(radio, true);

                        for(AliasID aliasID: existing.getAliasIdentifiers())
                        {
                            if(aliasID instanceof Radio existingRadio && (existingRadio.getValue() == radio.getValue()))
                            {
                                setOverlap(aliasID, true);
                            }
                        }
                    }
                }

                mRadioAliasMap.put(radio.getValue(), alias);
            }
        }

        public void add(RadioRange radioRange, Alias alias)
        {
            //Log warning if the new range overlaps with any existing ranges
            for(Map.Entry<RadioRange,Alias> entry: mRadioRangeAliasMap.entrySet())
            {
                if(radioRange.overlaps(entry.getKey()) && !entry.getValue().equals(alias))
                {
                    setOverlap(radioRange, true);
                    setOverlap(entry.getKey(), true);
                }
            }

            mRadioRangeAliasMap.put(radioRange, alias);
        }

        /**
         * Removes the alias from both the radio and the radio range maps.
         */
        public void remove(Alias alias)
        {
            mFullyQualifiedRadioAliasMap.values().removeAll(Collections.singleton(alias));
            mRadioAliasMap.values().removeAll(Collections.singleton(alias));
            mRadioRangeAliasMap.values().removeAll(Collections.singleton(alias));
        }
    }
}
