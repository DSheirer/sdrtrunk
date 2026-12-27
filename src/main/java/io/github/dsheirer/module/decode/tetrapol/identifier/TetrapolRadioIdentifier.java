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

package io.github.dsheirer.module.decode.tetrapol.identifier;

import io.github.dsheirer.identifier.Role;
import io.github.dsheirer.identifier.radio.RadioIdentifier;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRAPOL radio terminal identifier using the RFSI address: network (R, 3 digits), fleet (F, 1 digit), sub-fleet
 * (S, 2 digits) and individual (I, 3 digits).  The value is the 9 digit decimal number RRRFSSIII.
 */
public class TetrapolRadioIdentifier extends RadioIdentifier
{
    /**
     * Constructs an instance
     * @param value of the 9 digit RFSI number
     * @param role of the identifier
     */
    public TetrapolRadioIdentifier(Integer value, Role role)
    {
        super(value, role);
    }

    public static TetrapolRadioIdentifier createFrom(int value)
    {
        return new TetrapolRadioIdentifier(value, Role.FROM);
    }

    public static TetrapolRadioIdentifier createTo(int value)
    {
        return new TetrapolRadioIdentifier(value, Role.TO);
    }

    public static TetrapolRadioIdentifier createAny(int value)
    {
        return new TetrapolRadioIdentifier(value, Role.ANY);
    }

    @Override
    public Protocol getProtocol()
    {
        return Protocol.TETRAPOL;
    }

    /**
     * Formats the value as an RFSI address RRR-F-SS-III
     */
    public static String format(int value)
    {
        String digits = String.format("%09d", value);
        return digits.substring(0, 3) + "-" + digits.charAt(3) + "-" + digits.substring(4, 6) + "-" +
            digits.substring(6);
    }

    @Override
    public String toString()
    {
        return format(getValue());
    }
}
