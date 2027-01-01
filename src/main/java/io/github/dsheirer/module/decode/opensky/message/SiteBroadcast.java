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
package io.github.dsheirer.module.decode.opensky.message;

import io.github.dsheirer.bits.CorrectedBinaryMessage;
import java.util.List;

/**
 * The site's broadcast about itself, sent about every second
 */
public class SiteBroadcast extends SiteInformation
{
    SiteBroadcast(CorrectedBinaryMessage message)
    {
        super(message);
    }

    /**
     * Indicates that the channel that sends the broadcast has its data link (see ChannelRecord)
     */
    public boolean hasDataLink()
    {
        List<ChannelRecord> records = getChannelRecords();
        return !records.isEmpty() && records.getFirst().hasDataLink();
    }

    @Override
    public String toString()
    {
        return describe("SITE") + " POWER PRODUCT " + getPowerProduct() + " MAX TRANSMIT " + getMaximumTransmitPower() +
            " dBm" + (hasDataLink() ? "" : " NO DATA LINK");
    }
}
