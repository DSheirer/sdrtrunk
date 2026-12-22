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

package io.github.dsheirer.module.decode.dgps;

import io.github.dsheirer.bits.BinaryMessage;
import io.github.dsheirer.bits.IntField;
import io.github.dsheirer.module.decode.dgps.message.CmrMessage;
import io.github.dsheirer.module.decode.dgps.message.CmrObservation;
import io.github.dsheirer.module.decode.dgps.message.CmrPlusPage;
import io.github.dsheirer.module.decode.dgps.message.DgpsFrame;
import io.github.dsheirer.module.decode.dgps.message.DgpsMessage;
import io.github.dsheirer.module.decode.dgps.message.StationPosition;
import java.util.List;

/** Collects CMR+ reference station data across the clock phases of the DGPS decoder. */
class DgpsMessageAssembler
{
    private static final int PAGE_BITS = 56;
    private static final IntField RECORD_TYPE = IntField.length8(0);
    private static final IntField RECORD_LENGTH = IntField.length8(8);
    private final BinaryMessage mPages = new BinaryMessage(4 * PAGE_BITS);
    private int mStation;
    private int mLink;
    private int mNextPage;
    private int mSequence = -1;

    /**
     * Creates the message for a transmission, with the station position when this transmission completes it.  Called once
     * for each transmission, in order.
     * @param frame that was received
     * @param records from the frame
     * @param timestamp of the transmission
     */
    DgpsMessage assemble(DgpsFrame frame, List<CmrMessage> records, long timestamp)
    {
        StationPosition position = null;
        int station = -1;
        for(CmrMessage record: records)
        {
            if(record instanceof CmrPlusPage page)
            {
                station = page.getStation();
                position = receivePage(frame, page);
            }
            else if(record instanceof CmrObservation observation && station < 0)
            {
                station = observation.getStation();
            }
        }
        return new DgpsMessage(timestamp, frame, records, station, position);
    }

    /** The first four seven-byte pages contain the complete position record. Ignore later station text. */
    private StationPosition receivePage(DgpsFrame frame, CmrPlusPage page)
    {
        if(page.getPage() == 0)
        {
            mStation = page.getStation();
            mLink = frame.getLink();
            mNextPage = 0;
        }
        else if(page.getPage() != mNextPage || mStation != page.getStation() || mLink != frame.getLink() ||
            frame.getSequence() != ((mSequence + 1) & 0xF))
        {
            mNextPage = 0;
            return null;
        }

        BinaryMessage data = page.getData();
        if(data.size() != PAGE_BITS || page.getLastPage() < 3)
        {
            mNextPage = 0;
            return null;
        }

        mSequence = frame.getSequence();
        mPages.load(mNextPage * PAGE_BITS, data);
        if(++mNextPage == 4)
        {
            mNextPage = 0;
            //The position follows a six-byte type 1 record.
            if(mPages.getInt(RECORD_TYPE) == 1 && mPages.getInt(RECORD_LENGTH) == 6)
            {
                return new StationPosition(mPages.getSubMessage(48, 48 + 21 * 8));
            }
        }
        return null;
    }
}
