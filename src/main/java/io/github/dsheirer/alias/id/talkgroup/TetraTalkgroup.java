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

package io.github.dsheirer.alias.id.talkgroup;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.alias.id.AliasIDType;
import io.github.dsheirer.alias.id.ITetraNetworkAlias;
import io.github.dsheirer.protocol.Protocol;

/**
 * TETRA talkgroup alias identifier: a GSSI qualified by the Mobile Country Code (MCC) and Mobile Network Code (MNC) of
 * its home network.  An MCC and MNC of zero matches the GSSI on any network.
 */
public class TetraTalkgroup extends Talkgroup implements ITetraNetworkAlias
{
    private int mMcc;
    private int mMnc;

    public TetraTalkgroup()
    {
        //No-arg JAXB constructor
        super(Protocol.TETRA, 0);
    }

    public TetraTalkgroup(int mcc, int mnc, int ssi)
    {
        super(Protocol.TETRA, ssi);
        mMcc = mcc;
        mMnc = mnc;
        updateValueProperty();
    }

    @Override
    public AliasIDType getType()
    {
        return AliasIDType.TETRA_TALKGROUP;
    }

    @Override
    @JacksonXmlProperty(isAttribute = true, localName = "mcc")
    public int getMcc()
    {
        return mMcc;
    }

    public void setMcc(int mcc)
    {
        mMcc = mcc;
        updateValueProperty();
    }

    @Override
    @JacksonXmlProperty(isAttribute = true, localName = "mnc")
    public int getMnc()
    {
        return mMnc;
    }

    public void setMnc(int mnc)
    {
        mMnc = mnc;
        updateValueProperty();
    }

    @Override
    public boolean isValid()
    {
        return getMcc() >= 0 && getMcc() <= 1023 && getMnc() >= 0 && getMnc() <= 16383 && getValue() > 0 &&
            getValue() <= 0xFFFFFF;
    }

    @Override
    @JsonIgnore
    public String getHashKey()
    {
        return getMcc() + "." + getMnc() + "." + getValue();
    }

    @Override
    public String toString()
    {
        StringBuilder sb = new StringBuilder();
        sb.append("TETRA Talkgroup:").append(getHashKey());

        if(!isValid())
        {
            sb.append(" **NOT VALID**");
        }

        return sb.toString();
    }
}
