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

package io.github.dsheirer.gui.nowplaying;

import io.github.dsheirer.channel.state.State;
import java.util.EnumMap;
import java.util.Map;

/**
 * JavaFX cell styles for channel states, shared by the Now Playing channels table and the message viewers so that a
 * state looks the same wherever it is shown.
 */
public final class ChannelStateStyle
{
    private static final Map<State,String> STYLES = new EnumMap<>(State.class);

    static
    {
        //Colors match the Swing version of the Now Playing table (java.awt.Color constants)
        STYLES.put(State.ACTIVE, style("#00FFFF", "#0000FF"));
        STYLES.put(State.CALL, style("#0000FF", "#FFFF00"));
        STYLES.put(State.CONTROL, style("#FFC800", "#0000FF"));
        STYLES.put(State.DATA, style("#00FF00", "#0000FF"));
        STYLES.put(State.ENCRYPTED, style("#FF00FF", "#FFFFFF"));
        STYLES.put(State.FADE, style("#C0C0C0", "#404040"));
        STYLES.put(State.IDLE, style("#FFFFFF", "#404040"));
        STYLES.put(State.RESET, style("#FFAFAF", "#FFFF00"));
        STYLES.put(State.TEARDOWN, style("#404040", "#FFFFFF"));
    }

    private ChannelStateStyle()
    {
    }

    /**
     * Cell style for the state
     * @param state to style
     * @return background and text fill style, or null when the state has no style
     */
    public static String get(State state)
    {
        return state != null ? STYLES.get(state) : null;
    }

    private static String style(String background, String foreground)
    {
        return "-fx-background-color: " + background + "; -fx-text-fill: " + foreground + ";";
    }
}
