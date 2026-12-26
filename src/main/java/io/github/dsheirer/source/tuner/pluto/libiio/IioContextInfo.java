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

package io.github.dsheirer.source.tuner.pluto.libiio;

/**
 * A context found by a libiio scan.
 * @param uri to create the context, such as usb:1.10.5
 * @param description from the backend, such as 0456:b673 (Analog Devices Inc. PlutoSDR (ADALM-PLUTO)), serial=1044...
 */
public record IioContextInfo(String uri, String description)
{
    private static final String SERIAL_KEY = "serial=";

    /**
     * USB serial number from the description, or null when the description doesn't include one.
     */
    public String serial()
    {
        if(description == null)
        {
            return null;
        }

        int start = description.indexOf(SERIAL_KEY);

        if(start < 0)
        {
            return null;
        }

        start += SERIAL_KEY.length();
        int end = start;

        while(end < description.length() && Character.isLetterOrDigit(description.charAt(end)))
        {
            end++;
        }

        return end > start ? description.substring(start, end) : null;
    }

    /**
     * Indicates if this context is a USB context
     */
    public boolean isUsb()
    {
        return uri != null && uri.startsWith("usb:");
    }
}
