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

package io.github.dsheirer.source.tuner.pluto;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.source.tuner.TunerType;
import io.github.dsheirer.source.tuner.configuration.TunerConfiguration;

/**
 * Configuration of the port 2 tuner of a PlutoSDR that uses both receive ports: the settings that every tuner has
 * (frequency limits, auto-PPM).  Receiver 2's gain is part of the PlutoSDR's own {@link PlutoTunerConfiguration}.
 */
public class PlutoPort2TunerConfiguration extends TunerConfiguration
{
    /**
     * Default constructor for Jackson
     */
    public PlutoPort2TunerConfiguration()
    {
        super(PlutoTunerController.MINIMUM_TUNABLE_FREQUENCY_HZ, PlutoTunerController.MAXIMUM_TUNABLE_FREQUENCY_HZ);
        setFrequency(PlutoTunerController.FREQUENCY_DEFAULT);
    }

    /**
     * Constructs an instance
     * @param uniqueID for the tuner
     */
    public PlutoPort2TunerConfiguration(String uniqueID)
    {
        super(uniqueID);
        setFrequency(PlutoTunerController.FREQUENCY_DEFAULT);
    }

    @Override
    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    public TunerType getTunerType()
    {
        return TunerType.PLUTOSDR_RX2;
    }
}
