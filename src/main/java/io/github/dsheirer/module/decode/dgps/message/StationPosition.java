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

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.map.GeoPosition;

/** CMR+ type 2 position record, including its type and length. */
public record StationPosition(BinaryMessage message)
{
    private static final IntField TYPE = IntField.length8(0);
    private static final IntField LENGTH = IntField.length8(8);
    private static final IntField X = IntField.length32(16);
    private static final IntField Y = IntField.length32(64);
    private static final IntField Z = IntField.length32(112);

    /** Convert signed Earth-centered coordinate high words (4 mm units) to WGS84 degrees. */
    public GeoPosition getLocation()
    {
        if(message.size() < Z.end() + 1 || message.getInt(TYPE) != 2 || message.getInt(LENGTH) != 21)
        {
            return null;
        }

        double x = message.getInt(X) * 0.004;
        double y = message.getInt(Y) * 0.004;
        double z = message.getInt(Z) * 0.004;
        double horizontal = Math.hypot(x, y);
        double radius = Math.hypot(horizontal, z);
        if(radius < 6350000 || radius > 6390000)
        {
            return null;
        }

        double eccentricitySquared = 0.00669437999014;
        double latitude = Math.atan2(z, horizontal);
        for(int i = 0; i < 6; i++)
        {
            double sin = Math.sin(latitude);
            double normal = 6378137 / Math.sqrt(1 - eccentricitySquared * sin * sin);
            latitude = Math.atan2(z + normal * eccentricitySquared * sin, horizontal);
        }

        return new GeoPosition(Math.toDegrees(latitude), Math.toDegrees(Math.atan2(y, x)));
    }
}
