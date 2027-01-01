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
package io.github.dsheirer.module.decode.tonealert;

import io.github.dsheirer.settings.Setting;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Application-wide station alert monitor mode, like the selector switch on a Minitor pager.
 *
 * OPEN: tone alert channels play all audio (monitor).
 * CLOSED: tone alert channels stay muted until their two-tone page is decoded.
 *
 * Accessed from the decoder threads and the JavaFX thread.
 */
public final class StationAlertMode
{
    private static final List<Consumer<Boolean>> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Boolean sOpen;

    private StationAlertMode()
    {
    }

    /**
     * @return true when the monitor is open (all audio plays), false when closed (alert-only).
     */
    public static boolean isOpen()
    {
        Boolean open = sOpen;

        if(open == null)
        {
            open = Setting.APPLICATION_STATION_ALERT_OPEN.getBoolean(false);
            sOpen = open;
        }

        return open;
    }

    /**
     * Sets and stores the monitor mode and notifies the listeners when it changes.
     */
    public static void setOpen(boolean open)
    {
        if(isOpen() != open)
        {
            sOpen = open;
            Setting.APPLICATION_STATION_ALERT_OPEN.putBoolean(open);

            for(Consumer<Boolean> listener : LISTENERS)
            {
                listener.accept(open);
            }
        }
    }

    public static void addListener(Consumer<Boolean> listener)
    {
        LISTENERS.add(listener);
    }

    public static void removeListener(Consumer<Boolean> listener)
    {
        LISTENERS.remove(listener);
    }
}
