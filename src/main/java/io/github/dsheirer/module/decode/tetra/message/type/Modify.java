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

package io.github.dsheirer.module.decode.tetra.message.type;

/**
 * Modify element (9 bits): simplex/duplex selection and basic service information
 */
public record Modify(int value)
{
    public boolean isDuplex()
    {
        return ((value >> 8) & 1) == 1;
    }

    public BasicServiceInformation getBasicServiceInformation()
    {
        return new BasicServiceInformation(value & 0xFF);
    }

    @Override
    public String toString()
    {
        return "MODIFY:" + (isDuplex() ? "DUPLEX " : "SIMPLEX ") + getBasicServiceInformation();
    }
}
