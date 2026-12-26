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

package io.github.dsheirer.alias.id.callsign;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.AliasIDType;

/**
 * Amateur radio callsign alias identifier (ie YSF and M17 source or destination callsign).  Callsigns match without
 * regard to case or surrounding whitespace.
 */
public class Callsign extends AliasID
{
    private String mCallsign;

    /**
     * Constructs an instance
     */
    public Callsign()
    {
    }

    /**
     * Constructs an instance
     * @param callsign value
     */
    public Callsign(String callsign)
    {
        setCallsign(callsign);
    }

    @Override
    public boolean isAudioIdentifier()
    {
        return false;
    }

    /**
     * Callsign value
     */
    @JacksonXmlProperty(isAttribute = true, localName = "callsign")
    public String getCallsign()
    {
        return mCallsign;
    }

    /**
     * Sets the callsign value
     */
    public void setCallsign(String callsign)
    {
        mCallsign = callsign;
        updateValueProperty();
    }

    /**
     * Normalized (trimmed, upper case) callsign used for matching, or null when there is no callsign.
     */
    @JsonIgnore
    public String getNormalizedCallsign()
    {
        return normalize(mCallsign);
    }

    /**
     * Normalizes the callsign for matching: trimmed and upper case.
     * @param callsign to normalize
     * @return normalized callsign or null if the callsign is null or blank
     */
    public static String normalize(String callsign)
    {
        if(callsign == null || callsign.isBlank())
        {
            return null;
        }

        return callsign.trim().toUpperCase();
    }

    @Override
    public boolean isValid()
    {
        return getNormalizedCallsign() != null;
    }

    @Override
    public boolean matches(AliasID id)
    {
        return id instanceof Callsign other && isValid() && getNormalizedCallsign().equals(other.getNormalizedCallsign());
    }

    @Override
    public String toString()
    {
        return "Callsign: " + (mCallsign != null ? mCallsign : "(empty)") + (isValid() ? "" : " **NOT VALID**");
    }

    @JacksonXmlProperty(isAttribute = true, localName = "type", namespace = "http://www.w3.org/2001/XMLSchema-instance")
    @Override
    public AliasIDType getType()
    {
        return AliasIDType.CALLSIGN;
    }
}
