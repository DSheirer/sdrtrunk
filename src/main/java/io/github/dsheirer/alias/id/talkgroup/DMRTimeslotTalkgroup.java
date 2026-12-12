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

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import io.github.dsheirer.alias.id.AliasID;
import io.github.dsheirer.alias.id.AliasIDType;
import io.github.dsheirer.protocol.Protocol;

/**
 * DMR talkgroup alias identifier limited to one timeslot.  Lets the same talkgroup used on both timeslots of a
 * conventional DMR repeater be aliased (and streamed, with a Stream As Talkgroup) separately for each timeslot.  A
 * plain DMR talkgroup alias matches the talkgroup on any timeslot.
 *
 * The alias list matches this alias against the timeslot that the DMR message processor sets on each decoded DMR
 * talkgroup identifier.
 */
public class DMRTimeslotTalkgroup extends Talkgroup
{
    private int mTimeslot = 1;

    /**
     * No-arg JAXB constructor
     */
    public DMRTimeslotTalkgroup()
    {
        super(Protocol.DMR, 0);
    }

    /**
     * Constructs an instance
     * @param value of the talkgroup
     * @param timeslot 1 or 2
     */
    public DMRTimeslotTalkgroup(int value, int timeslot)
    {
        super(Protocol.DMR, value);
        mTimeslot = timeslot;
        updateValueProperty();
    }

    @Override
    public AliasIDType getType()
    {
        return AliasIDType.DMR_TIMESLOT_TALKGROUP;
    }

    /**
     * Protocol is always DMR.
     */
    @Override
    public void setProtocol(Protocol protocol)
    {
        super.setProtocol(Protocol.DMR);
    }

    /**
     * Timeslot that this talkgroup alias is limited to.
     * @return 1 or 2
     */
    @JacksonXmlProperty(isAttribute = true, localName = "timeslot")
    public int getTimeslot()
    {
        return mTimeslot;
    }

    /**
     * Sets the timeslot that this talkgroup alias is limited to.
     * @param timeslot 1 or 2
     */
    public void setTimeslot(int timeslot)
    {
        mTimeslot = timeslot;
        updateValueProperty();
    }

    @Override
    public boolean isValid()
    {
        return super.isValid() && (mTimeslot == 1 || mTimeslot == 2);
    }

    /**
     * Matches another talkgroup alias with the same value.  When the other alias is also limited to a timeslot, the
     * timeslot must match too.
     */
    @Override
    public boolean matches(AliasID id)
    {
        if(id instanceof DMRTimeslotTalkgroup other)
        {
            return super.matches(id) && getTimeslot() == other.getTimeslot();
        }

        return super.matches(id);
    }

    @Override
    public int compareTo(Talkgroup other)
    {
        int comparison = super.compareTo(other);

        if(comparison == 0 && other instanceof DMRTimeslotTalkgroup otherTimeslot)
        {
            return Integer.compare(getTimeslot(), otherTimeslot.getTimeslot());
        }

        return comparison;
    }

    @Override
    public String toString()
    {
        String talkgroup = super.toString();
        int insert = talkgroup.indexOf(" Protocol:");
        String slot = " Slot:" + mTimeslot + " Only";
        return insert >= 0 ? talkgroup.substring(0, insert) + slot + talkgroup.substring(insert) : talkgroup + slot;
    }
}
