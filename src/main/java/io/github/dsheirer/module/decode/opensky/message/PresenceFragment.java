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
 * Presence records 08 and 0E, with a fragment of a larger transfer.  Each record type numbers its own fragments.  The
 * first fragment starts with the number of items in the transfer.  The items are probably for
 * checking the user's sign in.
 */
public final class PresenceFragment extends PresenceRecord
{
    private static final IntField PREFIX = IntField.length16(8);
    private static final int SHORT_OCTETS = 3;
    //Record 0E has the same body as record 08, after the prefix
    private static final int BODY_OCTET = 1;
    private static final int PREFIX_BODY_OCTET = 3;
    private static final int BODY_HEADER_OCTETS = 5;
    //Relative to the body
    private static final IntField TOTAL_LENGTH = IntField.length16(0);
    private static final IntField NUMBER = IntField.length8(16);
    private static final IntField FRAGMENT_LENGTH = IntField.length16(24);
    //First octet of the payload, which only the first fragment has
    private static final IntField ITEM_COUNT = IntField.length8(40);
    private static final int ITEM_COUNT_OCTETS = 1;
    //Record 08 has a fixed header, including the item count, and items of a fixed length
    private static final int FIXED_HEADER_OCTETS = 37;
    private static final int FIXED_ITEM_OCTETS = 16;
    private static final int MAX_FIXED_ITEMS = 64;

    PresenceFragment(CorrectedBinaryMessage message, int offset)
    {
        super(message, offset);
    }

    @Override
    boolean isValid()
    {
        return (!hasPrefix() || getAvailableOctets() >= SHORT_OCTETS) &&
            (!hasBody() || getAvailableOctets() >= getBodyOctet() + BODY_HEADER_OCTETS) &&
            getAvailableOctets() >= getOctets();
    }

    private boolean hasPrefix()
    {
        return getRecordType() == PresenceRecordType.PREFIXED_FRAGMENT;
    }

    private boolean hasBody()
    {
        return !hasPrefix() || getInt(PREFIX) != 0;
    }

    private int getBodyOctet()
    {
        return hasPrefix() ? PREFIX_BODY_OCTET : BODY_OCTET;
    }

    private int getBodyInt(IntField field)
    {
        return getInt(field, 8 * getBodyOctet());
    }

    /**
     * Value that precedes the body of record 0E, or -1.  The record doesn't have a body when it's zero.
     */
    public int getPrefix()
    {
        return hasPrefix() ? getInt(PREFIX) : -1;
    }

    /**
     * Number of octets in the complete transfer, or -1 if the record doesn't have a body
     */
    public int getTotalLength()
    {
        return hasBody() ? getBodyInt(TOTAL_LENGTH) : -1;
    }

    /**
     * Number of the fragment, starting at zero, or -1 if the record doesn't have a body
     */
    public int getFragmentNumber()
    {
        return hasBody() ? getBodyInt(NUMBER) : -1;
    }

    /**
     * Raw length of the payload, or -1 if the record doesn't have a body.  It doesn't apply when the total length is
     * zero.
     */
    public int getDeclaredLength()
    {
        return hasBody() ? getBodyInt(FRAGMENT_LENGTH) : -1;
    }

    /**
     * Number of octets of the transfer that this fragment has
     */
    public int getPayloadLength()
    {
        return getTotalLength() > 0 ? getDeclaredLength() : 0;
    }

    /**
     * Number of items in the transfer, for the first fragment
     */
    public OptionalInt getItemCount()
    {
        return getFragmentNumber() == 0 && getPayloadLength() > 0 ? OptionalInt.of(getBodyInt(ITEM_COUNT)) :
            OptionalInt.empty();
    }

    /**
     * Items that start in the first fragment of record 0E.  A later fragment can start inside of an item, so its items
     * can't be located.
     */
    public List<PresenceFragmentItem> getItems()
    {
        if(!hasPrefix() || getFragmentNumber() != 0)
        {
            return List.of();
        }

        int count = getItemCount().orElse(0);
        int limit = Math.min(getPayloadLength(), getTotalLength());
        int octet = ITEM_COUNT_OCTETS;
        List<PresenceFragmentItem> items = new ArrayList<>();

        while(items.size() < count && octet + PresenceFragmentItem.HEADER_OCTETS <= limit)
        {
            PresenceFragmentItem item = new PresenceFragmentItem(getMessage(),
                getOffset() + 8 * (getBodyOctet() + BODY_HEADER_OCTETS + octet), limit - octet);
            items.add(item);
            octet += item.getOctets();
        }

        return items;
    }

    /**
     * Fewest octets that the transfer can have, from the number of items and the lengths of the items in this fragment
     */
    public OptionalInt getMinimumTotalLength()
    {
        OptionalInt count = getItemCount();
        if(count.isEmpty())
        {
            return OptionalInt.empty();
        }

        if(hasPrefix())
        {
            int values = getItems().stream().mapToInt(PresenceFragmentItem::getLength).sum();
            return OptionalInt.of(ITEM_COUNT_OCTETS + PresenceFragmentItem.HEADER_OCTETS * count.getAsInt() + values);
        }

        return OptionalInt.of(FIXED_HEADER_OCTETS + FIXED_ITEM_OCTETS * count.getAsInt());
    }

    /**
     * Indicates if the number of items isn't possible for the total length or exceeds the maximum for record 08
     */
    public boolean hasItemCountMismatch()
    {
        OptionalInt minimum = getMinimumTotalLength();
        return minimum.isPresent() && (getTotalLength() < minimum.getAsInt() ||
            (!hasPrefix() && getItemCount().orElse(0) > MAX_FIXED_ITEMS));
    }

    @Override
    int getOctets()
    {
        return hasBody() ? getBodyOctet() + BODY_HEADER_OCTETS + getPayloadLength() : SHORT_OCTETS;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder("FRAGMENT TAG:%02X".formatted(getTag()));

        if(hasPrefix())
        {
            sb.append(" PREFIX:").append(getPrefix());
        }

        if(hasBody())
        {
            sb.append(" NUMBER:").append(getFragmentNumber()).append(" OCTETS:").append(getPayloadLength())
                .append(" TOTAL:").append(getTotalLength());
            getItemCount().ifPresent(count -> sb.append(" ITEM COUNT:").append(count));
            List<PresenceFragmentItem> items = getItems();

            if(!items.isEmpty())
            {
                sb.append(" ITEMS:").append(items);
            }

            if(hasItemCountMismatch())
            {
                sb.append(" ITEM COUNT MISMATCH");
            }
        }

        return sb.toString();
    }
}
