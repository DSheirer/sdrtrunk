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

/**
 * Presence record 0B, with up to ten speed dial and alert destinations that each end with a zero octet
 */
public final class PresenceTextList extends PresenceRecord
{
    private static final IntField LENGTH = IntField.length8(8);
    private static final IntField CHARACTER = IntField.length8(16);
    private static final int FIXED_OCTETS = 2;
    private static final int MAX_LENGTH = 96;
    private static final int MAX_STRINGS = 10;

    PresenceTextList(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return getAvailableOctets() >= FIXED_OCTETS && getInt(LENGTH) <= MAX_LENGTH &&
            getAvailableOctets() >= getOctets();
    }

    @Override
    int getOctets()
    {
        return FIXED_OCTETS + getInt(LENGTH);
    }

    /**
     * Texts that precede the first empty one
     */
    public List<String> getStrings()
    {
        List<String> strings = new ArrayList<>();
        StringBuilder sb = new StringBuilder();

        for(int x = 0; x < getInt(LENGTH) && strings.size() < MAX_STRINGS; x++)
        {
            int character = getInt(CHARACTER, CHARACTER.width() * x);

            if(character != 0)
            {
                sb.append((char)character);
            }
            else if(sb.isEmpty())
            {
                return strings;
            }
            else
            {
                strings.add(sb.toString());
                sb.setLength(0);
            }
        }

        if(!sb.isEmpty())
        {
            strings.add(sb.toString());
        }

        return strings;
    }

    /**
     * Destinations for speed dial and alerts, in order.  An abbreviated destination isn't expanded.
     */
    public List<Destination> getDestinations()
    {
        List<Destination> destinations = new ArrayList<>();

        for(String value: getStrings())
        {
            destinations.add(new Destination(destinations.size(), value));
        }

        return destinations;
    }

    /**
     * Destination, with its position in the list starting at zero
     */
    public record Destination(int slot, String value)
    {
        private static final int RADIO_DIGITS = 10;

        /**
         * Radio, if the destination has all ten digits.  An abbreviated destination depends on the radio that receives
         * it.
         */
        public Optional<TalkgroupSetBroadcast.Radio> getRadio()
        {
            if(value.length() != RADIO_DIGITS || !value.chars().allMatch(c -> c >= '0' && c <= '9'))
            {
                return Optional.empty();
            }

            return Optional.of(new TalkgroupSetBroadcast.Radio(Integer.parseInt(value, 0, 3, 10),
                Integer.parseInt(value, 3, 6, 10), Integer.parseInt(value, 6, RADIO_DIGITS, 10)));
        }

        public PresenceDestinationFormat getFormat()
        {
            return PresenceDestinationFormat.fromValue(value);
        }

        @Override
        public String toString()
        {
            return slot + "=" + getRadio().map(TalkgroupSetBroadcast.Radio::toString).orElse(value);
        }
    }

    @Override
    public String toString()
    {
        return "TextList[destinations=" + getDestinations() + "]";
    }
}
