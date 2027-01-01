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
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Segment of a presence message, service 98.  The records are candidates, since this message hasn't been observed in
 * recordings.  The fields are relative to the 49 service octet, and the records don't continue in another segment.
 */
public final class PresenceService extends MessageFields
{
    private static final IntField SEGMENT = IntField.length8(32);
    private static final IntField FIRST_TAG = IntField.length8(40);
    private static final int RECORDS_OCTET = 5;
    private static final int ALL_CALL_GROUP = 0xFFFF;

    PresenceService(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    boolean isValid()
    {
        return getAvailableOctets() >= RECORDS_OCTET;
    }

    public int getSegment()
    {
        return getInt(SEGMENT);
    }

    /**
     * Tag of the first record, or -1 if the segment doesn't have records
     */
    public int getFirstTag()
    {
        return getAvailableOctets() > RECORDS_OCTET ? getInt(FIRST_TAG) : -1;
    }

    /**
     * Records that precede the first unknown or invalid record.  A record that is unknown can contain the tag of another
     * record, so the records that follow it can't be located.
     */
    private List<PresenceRecord> getRecords()
    {
        List<PresenceRecord> records = new ArrayList<>();
        int octet = RECORDS_OCTET;

        while(octet < getAvailableOctets())
        {
            PresenceRecord record = PresenceRecord.create(getMessage(), getOffset() + 8 * octet, getOffset());

            if(record == null)
            {
                break;
            }

            records.add(record);
            octet += record.getOctets();
        }

        return records;
    }

    /**
     * Identified records, excluding the profile positions that end the segment
     */
    public List<PresenceRecord> getEntries()
    {
        return getRecords().stream().filter(record -> !(record instanceof PresencePositions)).toList();
    }

    /**
     * Profile positions that end the segment, if all of the records are valid
     */
    public Optional<PresencePositions> getPositions()
    {
        return getRecords().stream().filter(PresencePositions.class::isInstance).map(PresencePositions.class::cast)
            .findFirst();
    }

    /**
     * Name of a group, if this segment has only one name for it.  Group FFFF is All Call.
     */
    public Optional<String> getGroupName(int id)
    {
        if(id == ALL_CALL_GROUP)
        {
            return Optional.of("All Call");
        }

        if(id <= 0 || id > ALL_CALL_GROUP)
        {
            return Optional.empty();
        }

        String name = null;

        for(PresenceRecord entry: getEntries())
        {
            if(entry instanceof GroupDefinition group && group.getId() == id)
            {
                if(group.getAddress().filter(address -> address.component20() >= 0).isPresent() ||
                    group.getName().isBlank() || (name != null && !name.equals(group.getName())))
                {
                    return Optional.empty();
                }

                name = group.getName();
            }
        }

        return Optional.ofNullable(name);
    }

    private String describeGroup(String label, OptionalInt group)
    {
        if(group.isEmpty())
        {
            return "";
        }

        int id = group.getAsInt();
        return " " + label + ":" + id + getGroupName(id).map(name -> " (" + name + ")").orElse("");
    }

    private String describeEntry(PresenceRecord entry)
    {
        if(entry instanceof ProfileDefinition definition)
        {
            OptionalInt mask = definition.getConfiguredScanMask();
            return definition + describeGroup("FIRST GROUP", definition.getFirstGroup()) +
                " EMERGENCY MODE:" + definition.getEmergencyMode() +
                describeGroup("CONFIGURED EMERGENCY GROUP", definition.getEmergencyGroup()) +
                " EMERGENCY CLEAR MASK:%04X GROUPS:%s".formatted(definition.getEmergencyClearMask(),
                    definition.getEmergencyClearGroups()) +
                describeGroup("PRIORITY 1", definition.getPriorityGroup(ScanPriority.PRIORITY_1)) +
                describeGroup("PRIORITY 2", definition.getPriorityGroup(ScanPriority.PRIORITY_2)) +
                (mask.isPresent() ? " CONFIGURED SCAN MASK:%04X GROUPS:%s".formatted(mask.getAsInt(),
                    definition.getConfiguredScanGroups()) : "");
        }

        return entry.toString();
    }

    @Override
    public String toString()
    {
        List<PresenceRecord> entries = getEntries();
        return "SEGMENT:" + getSegment() + (getFirstTag() < 0 ? "" : " FIRST TAG:%02X".formatted(getFirstTag())) +
            (entries.isEmpty() ? "" : " " + entries.stream().map(this::describeEntry).toList()) +
            getPositions().map(positions -> " " + positions).orElse("");
    }
}
