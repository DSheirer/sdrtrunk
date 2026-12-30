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
package io.github.dsheirer.module.decode.p25.audio;

import io.github.dsheirer.controller.channel.Channel;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Talkgroup hold shared by every traffic channel of one P25 system.  After a page, the next calls on that talkgroup
 * play even when they land on a different traffic channel.
 */
public class P25StationAlertHold
{
    private static final Map<Channel,P25StationAlertHold> HOLDS = new WeakHashMap<>();

    private final Map<String,Long> mHoldUntil = new HashMap<>();

    /**
     * Hold state for the parent system of this channel.
     */
    public static synchronized P25StationAlertHold forChannel(Channel channel)
    {
        Channel key = channel != null && channel.getParentChannel() != null ? channel.getParentChannel() : channel;

        if(key == null)
        {
            return new P25StationAlertHold();
        }

        return HOLDS.computeIfAbsent(key, ignored -> new P25StationAlertHold());
    }

    /**
     * Keeps the talkgroup open until the given time.
     */
    public synchronized void open(String talkgroup, long until)
    {
        mHoldUntil.put(key(talkgroup), until);
    }

    /**
     * @return true while this talkgroup is still open after a page
     */
    public synchronized boolean isOpen(String talkgroup, long now)
    {
        Long until = mHoldUntil.get(key(talkgroup));
        return until != null && now < until;
    }

    private static String key(String talkgroup)
    {
        return talkgroup != null ? talkgroup : "";
    }
}
