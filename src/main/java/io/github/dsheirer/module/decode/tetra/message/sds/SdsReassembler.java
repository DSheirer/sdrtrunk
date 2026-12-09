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


package io.github.dsheirer.module.decode.tetra.message.sds;

import io.github.dsheirer.module.decode.tetra.message.TetraContext;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Reassembles concatenated SDS messages (EN 300 392-2 clauses 29.5.10 and 29.5.14) from their parts.  Parts are
 * matched by sender, recipient, concatenation kind, reference and part count, may arrive in any order and repeated
 * copies are suppressed.  A message whose parts don't all arrive within the lifetime is discarded.
 */
public class SdsReassembler
{
    public static final long LIFETIME_MILLIS = 120_000;
    private static final int MAX_PENDING = 64;
    private final Map<String, Pending> mPending = new LinkedHashMap<>();

    /**
     * Adds a part
     * @param part received
     * @param context of the carrying PDU
     * @param source SSI of the sender, or 0 if not known
     * @param destination SSI of the recipient, or 0 if not known
     * @return the reassembled message when this part completes it, otherwise null
     */
    public SdsConcatenatedMessage add(ConcatenatedSdsPart part, TetraContext context, int source, int destination)
    {
        if(!part.isConcatenationPart())
        {
            return null;
        }

        long now = context.timestamp();
        mPending.values().removeIf(pending -> now - pending.mTimestamp > LIFETIME_MILLIS);

        String key = source + ":" + destination + ":" + part.getConcatenationKey();
        Pending pending = mPending.computeIfAbsent(key, k -> new Pending());
        pending.mTimestamp = now;
        pending.mParts.putIfAbsent(part.getPartNumber(), part);

        if(pending.mParts.size() < part.getPartCount())
        {
            if(mPending.size() > MAX_PENDING)
            {
                Iterator<String> oldest = mPending.keySet().iterator();
                oldest.next();
                oldest.remove();
            }

            return null;
        }

        mPending.remove(key);
        List<ConcatenatedSdsPart> parts = new ArrayList<>(pending.mParts.values());
        SdsMessage assembled = parts.getFirst().assemble(parts, context);
        return assembled != null ? new SdsConcatenatedMessage(assembled, context, source, destination, parts.size())
            : null;
    }

    private static class Pending
    {
        private final Map<Integer, ConcatenatedSdsPart> mParts = new TreeMap<>();
        private long mTimestamp;
    }
}
