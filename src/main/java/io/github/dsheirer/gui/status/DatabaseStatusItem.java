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

import io.github.dsheirer.database.DatabaseConfiguration;
import io.github.dsheirer.database.DatabaseEvent;
import io.github.dsheirer.database.DatabaseManager;
import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.ViewSettingsEditorRequest;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Setting;

/**
 * Call database status item, for example: ● DB MariaDB.  A click opens the database settings.
 *
 * The built-in (H2) database has nothing worth showing while it works, so the item is only available for a network
 * database (MariaDB, PostgreSQL), or when the database can't be opened or the connection is lost.
 */
public class DatabaseStatusItem extends ServiceStatusItem
{
    private final DatabaseManager mDatabaseManager;
    private final Listener<DatabaseEvent> mDatabaseListener = this::receive;

    /**
     * Constructs an instance.  JavaFX thread only.
     * @param databaseManager to show the status of
     */
    public DatabaseStatusItem(DatabaseManager databaseManager)
    {
        super("Database", Setting.MAIN_WINDOW_STATUS_ITEM_DATABASE);
        mDatabaseManager = databaseManager;
        setAction(() -> MyEventBus.getGlobalEventBus()
            .post(new ViewSettingsEditorRequest(SettingsPageType.DATABASE)));
        mDatabaseManager.addListener(mDatabaseListener);
        update();
    }

    /**
     * Database thread: only the connection changes matter, not the stored data changes.
     */
    private void receive(DatabaseEvent event)
    {
        switch(event.type())
        {
            case CONNECTED, ERROR, SWITCHED -> scheduleUpdate();
            default -> {}
        }
    }

    @Override
    protected void update()
    {
        DatabaseConfiguration configuration = mDatabaseManager.getConfiguration();
        boolean network = configuration.type().isNetwork();

        if(mDatabaseManager.isConnected())
        {
            availableProperty().set(network);
            show(StatusSeverity.OK, "DB " + configuration.type(), "Call database connected: " +
                configuration.getDescription() + "\n\nClick to change the database settings.");
        }
        else if(mDatabaseManager.getErrorMessage() != null)
        {
            availableProperty().set(true);
            show(StatusSeverity.ERROR, "DB offline", "The call database isn't available: " +
                configuration.getDescription() + "\n" + mDatabaseManager.getErrorMessage() +
                "\n\nCalls are still recorded.  Call and event updates are held in memory and written when the " +
                "database is back.  sdrtrunk retries every 30 seconds.\n\nClick to change the database settings.");
        }
        else
        {
            //Not opened yet
            availableProperty().set(network);
            show(StatusSeverity.NEUTRAL, "DB connecting", "Connecting to the call database: " +
                configuration.getDescription() + "\n\nClick to change the database settings.");
        }
    }

    @Override
    public void dispose()
    {
        mDatabaseManager.removeListener(mDatabaseListener);
    }
}
