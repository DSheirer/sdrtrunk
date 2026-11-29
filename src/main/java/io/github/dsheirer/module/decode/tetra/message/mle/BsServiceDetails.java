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

package io.github.dsheirer.module.decode.tetra.message.mle;

import java.util.ArrayList;
import java.util.List;

/**
 * BS service details element (EN 300 392-2 clause 18.5.2), 12 bits with the first transmitted bit most significant
 */
public record BsServiceDetails(int value)
{
    private static final String[] SERVICES = {"REGISTRATION REQUIRED", "DEREGISTRATION REQUIRED", "PRIORITY CELL",
        "MINIMUM MODE", "MIGRATION", "SYSTEM WIDE SERVICES", "VOICE", "CIRCUIT DATA", "RESERVED", "PACKET DATA",
        "AIR INTERFACE ENCRYPTION", "ADVANCED LINK"};

    public List<String> getServices()
    {
        List<String> services = new ArrayList<>();

        for(int x = 0; x < SERVICES.length; x++)
        {
            if(((value >> (11 - x)) & 1) == 1)
            {
                services.add(SERVICES[x]);
            }
        }

        return services;
    }

    public boolean isAirInterfaceEncryption()
    {
        return ((value >> 1) & 1) == 1;
    }

    @Override
    public String toString()
    {
        return "SERVICES:" + getServices();
    }
}
