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

package io.github.dsheirer.module.decode.tetra.message;

/**
 * MAC layer address
 * @param type of the address
 * @param ssi short subscriber identity (SSI, USSI or SMI), or zero when not present
 * @param eventLabel or usage marker, or -1 when not present
 * @param usageMarker assigned usage marker, or -1 when not present
 */
public record TetraAddress(AddressType type, int ssi, int eventLabel, int usageMarker)
{
    public static final TetraAddress NONE = new TetraAddress(AddressType.NONE, 0, -1, -1);

    public enum AddressType
    {
        NONE, SSI, EVENT_LABEL, USSI, SMI, SSI_AND_EVENT_LABEL, SSI_AND_USAGE_MARKER, SMI_AND_EVENT_LABEL
    }

    public boolean hasSsi()
    {
        return ssi > 0;
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();

        if(hasSsi())
        {
            sb.append(type == AddressType.USSI ? "USSI:" : (type == AddressType.SMI ? "SMI:" : "SSI:")).append(ssi);
        }

        if(eventLabel >= 0)
        {
            sb.append(" EVENT LABEL:").append(eventLabel);
        }

        if(usageMarker >= 0)
        {
            sb.append(" USAGE MARKER:").append(usageMarker);
        }

        return sb.toString().trim();
    }
}
