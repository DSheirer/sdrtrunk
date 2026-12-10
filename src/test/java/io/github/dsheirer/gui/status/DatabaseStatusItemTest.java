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
import io.github.dsheirer.database.DatabaseType;
import io.github.dsheirer.monitor.ResourceMonitor;
import io.github.dsheirer.sample.Listener;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the database status item: hidden while the built-in database works, shown for a network database and
 * whenever the database is unavailable, and following the database events.
 */
public class DatabaseStatusItemTest
{
    private static final DatabaseConfiguration H2 = DatabaseConfiguration.getDefault();
    private static final DatabaseConfiguration MARIADB = new DatabaseConfiguration(DatabaseType.MARIADB, "dbhost",
        3306, "", "sdrtrunk", "user", "secret");

    private StubDatabaseManager mDatabaseManager;

    @BeforeAll
    public static void startToolkit() throws Exception
    {
        //Run without a display
        System.setProperty("glass.platform", "Headless");
        System.setProperty("prism.order", "sw");
        CompletableFuture<Void> started = new CompletableFuture<>();

        try
        {
            Platform.startup(() -> started.complete(null));
        }
        catch(IllegalStateException e)
        {
            started.complete(null); //Already started
        }

        started.get(10, TimeUnit.SECONDS);
    }

    @BeforeEach
    public void setUp()
    {
        Setting.MAIN_WINDOW_STATUS_ITEM_DATABASE.with().remove();
        mDatabaseManager = new StubDatabaseManager();
    }

    @AfterEach
    public void tearDown()
    {
        Setting.MAIN_WINDOW_STATUS_ITEM_DATABASE.with().remove();
    }

    private static <T> T onFx(Callable<T> callable) throws Exception
    {
        CompletableFuture<T> future = new CompletableFuture<>();
        Platform.runLater(() -> {
            try
            {
                future.complete(callable.call());
            }
            catch(Throwable t)
            {
                future.completeExceptionally(t);
            }
        });
        return future.get(10, TimeUnit.SECONDS);
    }

    /**
     * Sends the database event on this (test) thread, as the database thread does, then waits for the item's
     * coalesced update on the JavaFX thread.
     */
    private void send(DatabaseEvent.Type type) throws Exception
    {
        mDatabaseManager.mListener.receive(new DatabaseEvent(type, mDatabaseManager.mConfiguration,
            mDatabaseManager.mError));
        onFx(() -> null);
    }

    @Test
    public void builtInDatabaseHiddenWhileConnected() throws Exception
    {
        mDatabaseManager.connected(H2);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));
        StatusBar bar = onFx(() -> new StatusBar(new ResourceMonitor(new Settings()), List.of(item), List.of()));

        assertFalse(item.availableProperty().get());
        assertFalse(onFx(() -> bar.getChildren().contains(item)), "hidden from the status bar");
        assertEquals(StatusSeverity.OK, item.getSeverity());
    }

    @Test
    public void builtInDatabaseShownOnErrorAndHiddenOnReconnect() throws Exception
    {
        mDatabaseManager.connected(H2);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));
        StatusBar bar = onFx(() -> new StatusBar(new ResourceMonitor(new Settings()), List.of(item), List.of()));

        mDatabaseManager.failed("Database may be already in use");
        send(DatabaseEvent.Type.ERROR);
        assertTrue(item.availableProperty().get());
        assertTrue(onFx(() -> bar.getChildren().contains(item)), "shown in the status bar");
        assertEquals(StatusSeverity.ERROR, item.getSeverity());
        assertEquals("DB offline", item.getText());

        mDatabaseManager.connected(H2);
        send(DatabaseEvent.Type.CONNECTED);
        assertFalse(item.availableProperty().get());
        assertFalse(onFx(() -> bar.getChildren().contains(item)), "hidden again");
    }

    @Test
    public void networkDatabaseShownWhileConnected() throws Exception
    {
        mDatabaseManager.connected(MARIADB);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));
        StatusBar bar = onFx(() -> new StatusBar(new ResourceMonitor(new Settings()), List.of(item), List.of()));

        assertTrue(onFx(() -> bar.getChildren().contains(item)));
        assertEquals(StatusSeverity.OK, item.getSeverity());
        assertEquals("DB MariaDB", item.getText());
    }

    @Test
    public void switchToBuiltInDatabaseHidesItem() throws Exception
    {
        mDatabaseManager.connected(MARIADB);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));

        mDatabaseManager.connected(H2);
        send(DatabaseEvent.Type.CONNECTED);
        send(DatabaseEvent.Type.SWITCHED);
        assertFalse(item.availableProperty().get());
    }

    @Test
    public void userChoiceHidesAvailableItem() throws Exception
    {
        mDatabaseManager.connected(MARIADB);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));
        StatusBar bar = onFx(() -> new StatusBar(new ResourceMonitor(new Settings()), List.of(item), List.of()));

        onFx(() -> {
            item.shownProperty().set(false);
            return null;
        });
        assertFalse(onFx(() -> bar.getChildren().contains(item)));
    }

    @Test
    public void disposeRemovesListener() throws Exception
    {
        mDatabaseManager.connected(H2);
        DatabaseStatusItem item = onFx(() -> new DatabaseStatusItem(mDatabaseManager));
        onFx(() -> {
            item.dispose();
            return null;
        });
        assertNull(mDatabaseManager.mListener);
    }

    /**
     * Database manager with a settable connection state, which captures the item's listener.
     */
    private static class StubDatabaseManager extends DatabaseManager
    {
        private DatabaseConfiguration mConfiguration = H2;
        private boolean mConnected;
        private String mError;
        private Listener<DatabaseEvent> mListener;

        StubDatabaseManager()
        {
            super(new Settings());
        }

        void connected(DatabaseConfiguration configuration)
        {
            mConfiguration = configuration;
            mConnected = true;
            mError = null;
        }

        void failed(String error)
        {
            mConnected = false;
            mError = error;
        }

        @Override
        public DatabaseConfiguration getConfiguration()
        {
            return mConfiguration;
        }

        @Override
        public boolean isConnected()
        {
            return mConnected;
        }

        @Override
        public String getErrorMessage()
        {
            return mError;
        }

        @Override
        public void addListener(Listener<DatabaseEvent> listener)
        {
            mListener = listener;
        }

        @Override
        public void removeListener(Listener<DatabaseEvent> listener)
        {
            if(mListener == listener)
            {
                mListener = null;
            }
        }
    }
}
