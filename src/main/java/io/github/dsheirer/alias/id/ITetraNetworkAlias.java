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

package io.github.dsheirer.alias.id;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Alias identifier that is qualified by a TETRA network
 */
public interface ITetraNetworkAlias
{
    /**
     * Mobile country code, or zero for any network
     */
    int getMcc();

    /**
     * Mobile network code
     */
    int getMnc();

    /**
     * Key in the form mcc.mnc.ssi
     */
    @JsonIgnore
    String getHashKey();

    /**
     * Indicates if the identifier only matches on a specific network
     */
    @JsonIgnore
    default boolean isNetworkSpecific()
    {
        return getMcc() != 0 || getMnc() != 0;
    }
}
