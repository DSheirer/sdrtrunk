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
import io.github.dsheirer.bits.FragmentedIntField;
import io.github.dsheirer.bits.IntField;
import java.util.ArrayList;
import java.util.List;

/**
 * List of the neighbor sites
 */
public class NeighborListBroadcast extends Broadcast
{
    private static final FragmentedIntField SITE = littleEndian16(16);
    private static final IntField NEIGHBOR_COUNT = IntField.length8(32);
    private static final int NEIGHBORS_OCTET = 5;
    private static final int NEIGHBOR_OCTETS = 3;
    private static final FragmentedIntField NEIGHBOR = littleEndian16(40);
    private static final IntField BIAS = IntField.length8(56);

    NeighborListBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    static boolean isValid(CorrectedBinaryMessage message)
    {
        return getOctets(message) >= NEIGHBORS_OCTET &&
            getOctets(message) == NEIGHBORS_OCTET + NEIGHBOR_OCTETS * message.getInt(NEIGHBOR_COUNT);
    }

    /**
     * Site that sends the list
     */
    public int getSite()
    {
        return getMessage().getInt(SITE);
    }

    public List<Integer> getNeighbors()
    {
        List<Integer> neighbors = new ArrayList<>();

        for(int x = 0; x < getMessage().getInt(NEIGHBOR_COUNT); x++)
        {
            neighbors.add(getMessage().getInt(NEIGHBOR, 8 * NEIGHBOR_OCTETS * x));
        }

        return neighbors;
    }

    /**
     * Neighbor site and its signed bias, which adjusts a radio's preference for the site.  The units are unknown, and it
     * has always been zero in the recordings.
     */
    public record Neighbor(int site, int bias)
    {
        @Override
        public String toString()
        {
            return site + (bias == 0 ? "" : " BIAS:" + bias);
        }
    }

    public List<Neighbor> getNeighborRecords()
    {
        List<Neighbor> records = new ArrayList<>();
        for(int x = 0; x < getMessage().getInt(NEIGHBOR_COUNT); x++)
        {
            int offset = 8 * NEIGHBOR_OCTETS * x;
            records.add(new Neighbor(getMessage().getInt(NEIGHBOR, offset), (byte)getMessage().getInt(BIAS, offset)));
        }

        return records;
    }

    @Override
    public String toString()
    {
        return "SITE " + getSite() + " NEIGHBORS " + getNeighborRecords();
    }
}
