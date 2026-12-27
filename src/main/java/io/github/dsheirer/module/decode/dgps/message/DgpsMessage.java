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

package io.github.dsheirer.module.decode.dgps.message;

import io.github.dsheirer.identifier.Form;
import io.github.dsheirer.identifier.Identifier;
import io.github.dsheirer.identifier.IdentifierClass;
import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.string.StringIdentifier;
import io.github.dsheirer.map.GeoPosition;
import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.protocol.Protocol;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** A single verified transmission, including any position completed by this frame. */
public record DgpsMessage(long timestamp, DgpsFrame frame, List<CmrMessage> records, int station,
                          StationPosition position) implements IMessage
{
    public DgpsMessage
    {
        records = List.copyOf(records);
    }

    public GeoPosition getLocation()
    {
        return position == null ? null : position.getLocation();
    }

    public String getLocationText()
    {
        GeoPosition location = getLocation();
        return location == null ? null : String.format(Locale.ROOT, "%.6f, %.6f",
            location.getLatitude(), location.getLongitude());
    }

    @Override
    public long getTimestamp()
    {
        return timestamp;
    }

    @Override
    public boolean isValid()
    {
        return !records.isEmpty();
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.DGPS;
    }

    @Override
    public int getTimeslot()
    {
        return 0;
    }

    @Override
    public List<Identifier> getIdentifiers()
    {
        return station < 0 ? List.of() : List.of(new StationIdentifier(station));
    }

    @Override
    public String toString()
    {
        String types = records.stream().map(record -> Integer.toHexString(record.getType()))
            .collect(Collectors.joining(", "));
        String location = getLocationText();
        return "DGPS REF " + (station < 0 ? "unknown" : station) + " Sequence " + frame.getSequence() +
            " CMR [" + types + "]" + (location == null ? "" : " Location " + location);
    }

    private static class StationIdentifier extends StringIdentifier
    {
        StationIdentifier(int station)
        {
            super("DGPS REF " + station, IdentifierClass.USER, Form.SITE, Role.FROM);
        }

        @Override
        public Protocol getProtocol()
        {
            return Protocol.DGPS;
        }
    }
}
