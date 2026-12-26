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

package io.github.dsheirer.module.analyze;

import io.github.dsheirer.module.decode.edacs.DecodeConfigEDACS;
import io.github.dsheirer.module.decode.edacs.type.Addressing;
import io.github.dsheirer.module.decode.edacs.type.SignalRate;

/**
 * Flavor of an EDACS control channel, and the protocol name that shows it, e.g. "EDACS Standard" or
 * "EDACS Narrowband EA ESK".  The name is "EDACS" or "EDACS Narrowband" while the addressing isn't known.
 * @param signalRate of the control channel
 * @param addressing of the system, or null when it isn't known
 * @param networked true for a Standard addressing site that announces adjacent sites
 * @param esk true if the control channel uses EDACS Security Key (ESK)
 */
public record EDACSFlavor(SignalRate signalRate, Addressing addressing, boolean networked, boolean esk)
{
    private static final String EDACS = "EDACS";
    private static final String NARROWBAND = " Narrowband";
    private static final String EXTENDED = " EA";
    private static final String STANDARD = " Standard";
    private static final String NETWORKED = " Networked";
    private static final String ESK = " ESK";

    /**
     * Protocol name
     */
    public String getName()
    {
        String name = EDACS + (signalRate == SignalRate.NARROWBAND ? NARROWBAND : "");

        if(addressing == Addressing.EXTENDED)
        {
            name += EXTENDED;
        }
        else if(addressing == Addressing.STANDARD)
        {
            name += networked ? NETWORKED : STANDARD;
        }

        return name + (esk ? ESK : "");
    }

    /**
     * Flavor of a protocol name that getName() made
     * @param name of the protocol
     * @return flavor, or null when the protocol isn't EDACS
     */
    public static EDACSFlavor parse(String name)
    {
        if(name == null || !(name.equals(EDACS) || name.startsWith(EDACS + " ")))
        {
            return null;
        }

        boolean networked = name.contains(NETWORKED);
        Addressing addressing = networked || name.contains(STANDARD) ? Addressing.STANDARD :
            name.contains(EXTENDED) ? Addressing.EXTENDED : null;
        return new EDACSFlavor(name.contains(NARROWBAND) ? SignalRate.NARROWBAND : SignalRate.WIDEBAND, addressing,
            networked, name.endsWith(ESK));
    }

    /**
     * Indicates if the protocol names are for the same signal, with the addressing known for the first and not for the
     * second, as when a shorter analysis did not receive enough messages.
     */
    public static boolean isMoreSpecific(String protocol, String other)
    {
        EDACSFlavor flavor = parse(protocol);
        EDACSFlavor otherFlavor = parse(other);
        return flavor != null && otherFlavor != null && flavor.addressing() != null &&
            otherFlavor.addressing() == null && flavor.signalRate() == otherFlavor.signalRate();
    }

    /**
     * Channel configuration for the flavor.  Extended Addressing is the default when the addressing isn't known.
     */
    public DecodeConfigEDACS createDecodeConfiguration()
    {
        DecodeConfigEDACS config = new DecodeConfigEDACS();
        config.setSignalRate(signalRate);
        config.setAddressing(addressing);
        config.setEsk(esk);
        return config;
    }
}
