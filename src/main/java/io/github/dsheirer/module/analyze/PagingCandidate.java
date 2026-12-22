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

import io.github.dsheirer.message.IMessage;
import io.github.dsheirer.module.decode.pager.PagerDecoder;
import io.github.dsheirer.module.decode.pager.PagerIdleMessage;
import io.github.dsheirer.module.decode.pager.flex.FlexMode;
import io.github.dsheirer.protocol.Protocol;
import java.util.HashMap;
import java.util.Map;

/** One decoder bank, one vote per checked POCSAG batch or FLEX frame, even when there are no pages. */
class PagingCandidate extends AudioCandidate
{
    private static final String NAME = "Paging";
    private final Map<Format,Integer> mCounts = new HashMap<>();
    private Format mBest;
    private int mBestCount;

    private record Format(String name, String details) {}

    PagingCandidate()
    {
        super(NAME, CandidateGroup.PROTOCOL, 1, PagerDecoder::new, null, null);
    }

    static boolean matches(String name)
    {
        return switch(name)
        {
            case NAME, "POCSAG 512", "POCSAG 1200", "POCSAG 2400", "FLEX 1600/2", "FLEX 3200/2",
                "FLEX 3200/4", "FLEX 6400/4" -> true;
            default -> false;
        };
    }

    @Override
    protected void receiveMessage(IMessage message)
    {
        if(!(message instanceof PagerIdleMessage sync) || !sync.isValid())
        {
            return;
        }

        Format format;
        FlexMode mode = sync.getFlexMode();
        if(mode != null)
        {
            format = new Format("FLEX " + mode, mode.getBitRate() + " bps, " + mode.getSymbolRate() +
                " baud, " + mode.getLevels() + "FSK");
        }
        else if(sync.getProtocol() == Protocol.POCSAG)
        {
            format = new Format("POCSAG " + sync.getBitRate(), sync.getBitRate() + " baud, " +
                (sync.isAfsk() ? "AFSK" : "2FSK"));
        }
        else
        {
            return;
        }

        //Only the winning format contributes to the score. A tie retains the first winner.
        int count = mCounts.merge(format, 1, Integer::sum);
        if(count > mBestCount)
        {
            mBest = format;
            mBestCount = count;
            receiveEvidence(null, null);
        }
    }

    @Override
    public CandidateResult getResult()
    {
        CandidateResult result = super.getResult();
        return mBest == null ? result : new CandidateResult(mBest.name(), result.group(), result.score(),
            result.validMessages(), result.invalidMessages(), mBest.details(), result.status());
    }
}
