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


package io.github.dsheirer.module.decode.tetra.identifier;

import io.github.dsheirer.identifier.Role;

/**
 * TETRA DMO pseudo SSI: a temporary layer 2 address that a DM-MS chooses at random for a transaction when it doesn't
 * send its own ISSI (EN 300 396-3 clause 8.4.7.7).  It doesn't identify a radio, so it is never aliased.
 */
public class TetraPseudoRadioIdentifier extends TetraRadioIdentifier
{
    public TetraPseudoRadioIdentifier(int ssi, Role role)
    {
        super(ssi, 0, 0, role);
    }

    @Override
    public boolean isPseudo()
    {
        return true;
    }

    @Override
    public String toString()
    {
        return "PSEUDO:" + getValue();
    }
}
