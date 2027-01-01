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

/**
 * Record in a presence message.  The fields are relative to the record's tag.
 */
public abstract class PresenceRecord extends MessageFields
{
    protected static final IntField TAG = IntField.length8(0);
    private static final IntField WORD = IntField.length16(0);

    protected PresenceRecord(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    /**
     * Creates a view of the record
     * @param message with the record
     * @param offset to the record's tag
     * @param service offset to the 49 service octet
     * @return record, or null if the tag is unknown or the record is invalid
     */
    static PresenceRecord create(CorrectedBinaryMessage message, int offset, int service)
    {
        PresenceRecord record = switch(PresenceRecordType.fromValue(message.getInt(TAG, offset)))
        {
            case PROFILE_DEFINITION -> new ProfileDefinition(message, offset, service);
            case GROUP_DEFINITION -> new GroupDefinition(message, offset);
            case ADDRESSED_GROUP_DEFINITION -> EmptyReference.isEmptyReference(message, offset) ?
                new EmptyReference(message, offset) : new GroupDefinition(message, offset);
            case PROFILE_TABLE -> new ProfileTable(message, offset);
            case PARAMETERS -> new PresenceParameters(message, offset);
            case TEXT_LIST -> new PresenceTextList(message, offset);
            case POSITIONS -> new PresencePositions(message, offset);
            case GROUP_REMOVAL -> new GroupRemoval(message, offset);
            case FRAGMENT, PREFIXED_FRAGMENT -> new PresenceFragment(message, offset);
            case UNKNOWN -> null;
        };

        return record != null && record.isValid() ? record : null;
    }

    /**
     * Indicates if the message has the complete record
     */
    abstract boolean isValid();

    /**
     * Number of octets in the record, including the tag
     */
    abstract int getOctets();

    public int getTag()
    {
        return getInt(TAG);
    }

    public PresenceRecordType getRecordType()
    {
        return PresenceRecordType.fromValue(getTag());
    }

    /**
     * Consecutive values of two octets
     * @param start bit
     * @param count of values
     */
    protected List<Integer> getWords(int start, int count)
    {
        List<Integer> words = new ArrayList<>();

        for(int x = 0; x < count; x++)
        {
            words.add(getInt(WORD, start + WORD.width() * x));
        }

        return words;
    }
}
