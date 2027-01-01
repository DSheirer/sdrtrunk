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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

/**
 * Presence record 02, with the configuration of a profile.  The order of the positions is significant, including those
 * that are zero.
 */
public final class ProfileDefinition extends PresenceRecord
{
    //Relative to the 49 service octet
    private static final IntField VERSION = IntField.length8(8);
    private static final int MINIMUM_VERSION = 5;
    private static final int VERSION_EXTENSION = 6;
    private static final IntField INDEX = IntField.length8(8);
    private static final int NAME_START = 16;
    private static final int NAME_OCTETS = 8;
    private static final int SHORT_NAME_START = 80;
    private static final int SHORT_NAME_OCTETS = 4;
    private static final IntField EMERGENCY_GROUP = IntField.length16(112);
    private static final IntField ATTRIBUTE = IntField.length8(128);
    private static final IntField EMERGENCY_CLEAR_MASK = IntField.length16(136);
    private static final IntField SECOND = IntField.length16(152);
    //Version 6 added three values, which are the two priority masks and the scan mask
    private static final int EXTENSION_START = 168;
    private static final int EXTENSION_WORDS = 3;
    private static final int EXTENSION_SCAN_MASK = 2;
    private static final int COUNT_OCTET = 21;
    private static final int VERSION_6_COUNT_OCTET = 27;
    private static final IntField COUNT = IntField.length8(0);
    private static final int MAX_PROFILES = 16;
    private static final int MAX_POSITIONS = 16;
    private final int mService;

    ProfileDefinition(CorrectedBinaryMessage message, int offset, int service)
    {
        super(message, offset);
        mService = service;
    }

    @Override
    boolean isValid()
    {
        return getVersion() >= MINIMUM_VERSION && getAvailableOctets() > getCountOctet() &&
            getIndex() < MAX_PROFILES && getCount() <= MAX_POSITIONS && getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return getCountOctet() + 1 + 2 * getCount();
    }

    private int getVersion()
    {
        return getMessage().getInt(VERSION, mService);
    }

    private boolean hasExtension()
    {
        return getVersion() >= VERSION_EXTENSION;
    }

    private int getCountOctet()
    {
        return hasExtension() ? VERSION_6_COUNT_OCTET : COUNT_OCTET;
    }

    private int getCount()
    {
        return getInt(COUNT, 8 * getCountOctet());
    }

    public int getIndex()
    {
        return getInt(INDEX);
    }

    public String getName()
    {
        return getText(NAME_START, NAME_OCTETS);
    }

    public String getShortName()
    {
        return getText(SHORT_NAME_START, SHORT_NAME_OCTETS);
    }

    /**
     * Raw emergency handling code
     */
    public int getAttribute()
    {
        return getInt(ATTRIBUTE);
    }

    public EmergencyMode getEmergencyMode()
    {
        return EmergencyMode.fromValue(getAttribute());
    }

    /**
     * Mask of the positions that apply to an emergency clear, which is a candidate meaning
     */
    public int getEmergencyClearMask()
    {
        return getInt(EMERGENCY_CLEAR_MASK);
    }

    /**
     * Groups in the positions of the emergency clear mask, in order
     */
    public List<Integer> getEmergencyClearGroups()
    {
        return getGroupsForMask(getEmergencyClearMask());
    }

    public int getSecond()
    {
        return getInt(SECOND);
    }

    /**
     * Values added in version 6, or an empty list
     */
    public List<Integer> getExtension()
    {
        return hasExtension() ? getWords(EXTENSION_START, EXTENSION_WORDS) : List.of();
    }

    /**
     * Group in each position of the profile, or zero for a position without a group
     */
    public List<Integer> getPositions()
    {
        return getWords(8 * (getCountOctet() + 1), getCount());
    }

    /**
     * Configured emergency group.  It can be present even when inactive.
     */
    public OptionalInt getEmergencyGroup()
    {
        int group = getInt(EMERGENCY_GROUP);
        return group == 0 ? OptionalInt.empty() : OptionalInt.of(group);
    }

    /**
     * First position with the emergency group, starting at zero, if the group occurs in this profile
     */
    public OptionalInt getEmergencyPosition()
    {
        return getGroupPosition(getInt(EMERGENCY_GROUP));
    }

    /**
     * First position with the group, starting at zero, if the group occurs in this profile
     */
    public OptionalInt getGroupPosition(int group)
    {
        int position = group == 0 ? -1 : getPositions().indexOf(group);
        return position < 0 ? OptionalInt.empty() : OptionalInt.of(position);
    }

    /**
     * Group in the first position that has one, which is the initial group of the profile
     */
    public OptionalInt getFirstGroup()
    {
        return getPositions().stream().mapToInt(Integer::intValue).filter(group -> group != 0).findFirst();
    }

    /**
     * Group with the priority.  Only the lowest position of the priority's mask is used, even if that position is empty.
     * The radio may override these defaults in other scan modes.
     */
    public OptionalInt getPriorityGroup(ScanPriority priority)
    {
        if(!hasExtension())
        {
            return OptionalInt.empty();
        }

        int position = Integer.numberOfTrailingZeros(getExtension().get(priority.ordinal()));
        List<Integer> positions = getPositions();
        return position >= positions.size() || positions.get(position) == 0 ? OptionalInt.empty() :
            OptionalInt.of(positions.get(position));
    }

    /**
     * Initial mask of the scanned positions, before local changes.  Version 5 doesn't have it.
     */
    public OptionalInt getConfiguredScanMask()
    {
        return hasExtension() ? OptionalInt.of(getExtension().get(EXTENSION_SCAN_MASK)) : OptionalInt.empty();
    }

    /**
     * Groups in the scanned positions, in order.  A group is repeated if it's in more than one position.
     */
    public List<Integer> getConfiguredScanGroups()
    {
        return getGroupsForMask(getConfiguredScanMask().orElse(0));
    }

    private List<Integer> getGroupsForMask(int mask)
    {
        List<Integer> positions = getPositions();
        List<Integer> groups = new ArrayList<>();

        for(int x = 0; x < positions.size(); x++)
        {
            if((mask & 1 << x) != 0 && positions.get(x) != 0)
            {
                groups.add(positions.get(x));
            }
        }

        return groups;
    }

    @Override
    public String toString()
    {
        return "ProfileDefinition[index=" + getIndex() + ", name=" + getName() + ", shortName=" + getShortName() +
            ", word=" + getInt(EMERGENCY_GROUP) + ", attribute=" + getAttribute() + ", emergencyClearMask=" +
            getEmergencyClearMask() + ", second=" + getSecond() + ", extension=" + getExtension() + ", positions=" +
            getPositions() + "]";
    }
}
