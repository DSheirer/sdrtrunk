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

package io.github.dsheirer.gui.status;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.ViewSettingsEditorRequest;
import io.github.dsheirer.jmbe.JmbeUpdateMonitor;
import io.github.dsheirer.jmbe.github.Version;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.SettingsType;

/**
 * JMBE library status item, only available while a newer version of the installed JMBE library can be created.  A click
 * opens the audio codec settings, where the user can update the library.
 */
public class JmbeStatusItem extends ServiceStatusItem
{
    private final JmbeUpdateMonitor mUpdateMonitor;

    /**
     * Constructs an instance and starts the update monitor.  JavaFX thread only.
     * @param updateMonitor that checks for a newer library.  This item starts and stops it.
     */
    public JmbeStatusItem(JmbeUpdateMonitor updateMonitor)
    {
        super("JMBE Library Update", Setting.MAIN_WINDOW_STATUS_ITEM_JMBE);
        mUpdateMonitor = updateMonitor;
        setAction(() -> MyEventBus.getGlobalEventBus()
            .post(new ViewSettingsEditorRequest(SettingsPageType.AUDIO_CODECS)));
        update();
        MyEventBus.getGlobalEventBus().register(this);
        mUpdateMonitor.setListener(this::scheduleUpdate);
        mUpdateMonitor.start();
    }

    /**
     * Shows or hides the item when the user changes the installed library.
     */
    @Subscribe
    public void settingsUpdated(SettingsType settingsType)
    {
        if(settingsType == SettingsType.JMBE_LIBRARY)
        {
            scheduleUpdate();
        }
    }

    @Override
    protected void update()
    {
        Version update = mUpdateMonitor.getAvailableUpdate();

        if(update != null)
        {
            show(StatusSeverity.WARNING, "JMBE", "JMBE audio library version " + update + " is available.  Version " +
                mUpdateMonitor.getInstalledVersion() + " is installed.\n\nClick to open the audio codec settings and " +
                "update the library.");
        }

        availableProperty().set(update != null);
    }

    @Override
    public void dispose()
    {
        mUpdateMonitor.stop();
        mUpdateMonitor.setListener(null);
        MyEventBus.getGlobalEventBus().unregister(this);
    }
}
