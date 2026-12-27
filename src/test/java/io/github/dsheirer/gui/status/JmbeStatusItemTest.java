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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.eventbus.Subscribe;
import io.github.dsheirer.eventbus.MyEventBus;
import io.github.dsheirer.gui.settings.SettingsPageType;
import io.github.dsheirer.gui.settings.ViewSettingsEditorRequest;
import io.github.dsheirer.jmbe.JmbeUpdateMonitor;
import io.github.dsheirer.jmbe.github.GitHub;
import io.github.dsheirer.jmbe.github.Release;
import io.github.dsheirer.monitor.ResourceMonitor;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests the JMBE status item: shown only while a release that is newer than the installed library is available.
 */
public class JmbeStatusItemTest
{
    @TempDir
    Path mDirectory;
    private Settings mSettings;
    private Release mRelease;
    private JmbeUpdateMonitor mMonitor;
    private JmbeStatusItem mItem;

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
    public void setUp() throws Exception
    {
        clearSettings();
        mSettings = new Settings();
        mMonitor = new JmbeUpdateMonitor(mSettings, () -> mRelease);
        mItem = onFx(() -> new JmbeStatusItem(mMonitor));
    }

    @AfterEach
    public void tearDown() throws Exception
    {
        onFx(() -> {
            mItem.dispose();
            return null;
        });
        clearSettings();
    }

    private static void clearSettings()
    {
        Setting.JMBE_LIBRARY_PATH.with().remove();
        Setting.MAIN_WINDOW_STATUS_ITEM_JMBE.with().remove();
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
     * Installs a library, then waits for the item's update on the JavaFX thread.
     */
    private void install(String version) throws Exception
    {
        Path library = mDirectory.resolve("jmbe-" + version + ".jar");
        Files.writeString(library, "");
        mSettings.getJmbeLibrarySettings().setPathJmbeLibrary(library);
        onFx(() -> null);
    }

    /**
     * Checks for the release, then waits for the item's update on the JavaFX thread.
     */
    private void check(String tag) throws Exception
    {
        mRelease = tag != null ? GitHub.parseReleases("[{\"tag_name\": \"" + tag + "\"}]").getFirst() : null;
        mMonitor.check();
        onFx(() -> null);
    }

    @Test
    public void shownForNewerReleaseAndHiddenAfterUpdate() throws Exception
    {
        StatusBar bar = onFx(() -> new StatusBar(new ResourceMonitor(mSettings), List.of(mItem), List.of()));
        install("3.1.0");
        assertFalse(mItem.availableProperty().get(), "not checked yet");

        check("v3.2.0");
        assertTrue(onFx(() -> bar.getChildren().contains(mItem)));
        assertEquals("JMBE", mItem.getText());
        assertEquals(StatusSeverity.WARNING, mItem.getSeverity());

        check(null);
        assertTrue(mItem.availableProperty().get(), "a failed check keeps the previous result");

        install("3.2.0");
        assertFalse(onFx(() -> bar.getChildren().contains(mItem)));
    }

    @Test
    public void shownForOlderMajorVersion() throws Exception
    {
        install("2.1.1");
        check("v3.2.0");
        assertTrue(mItem.availableProperty().get());
    }

    @Test
    public void hiddenWhenCurrentOrNewerOrNotInstalled() throws Exception
    {
        check("v3.2.0");
        assertFalse(mItem.availableProperty().get(), "no library installed");
        install("3.2.0");
        assertFalse(mItem.availableProperty().get(), "current");
        install("3.3.0");
        assertFalse(mItem.availableProperty().get(), "newer than the release");
        assertNull(mMonitor.getAvailableUpdate());
    }

    @Test
    public void clickOpensAudioCodecSettings() throws Exception
    {
        List<SettingsPageType> pages = new ArrayList<>();
        Object listener = new Object()
        {
            @Subscribe
            public void process(ViewSettingsEditorRequest request)
            {
                pages.add(request.getPageType());
            }
        };
        MyEventBus.getGlobalEventBus().register(listener);

        try
        {
            onFx(() -> {
                mItem.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 0, 0, 0, 0, MouseButton.PRIMARY, 1, false,
                    false, false, false, true, false, false, true, false, true, null));
                return null;
            });
        }
        finally
        {
            MyEventBus.getGlobalEventBus().unregister(listener);
        }

        assertEquals(List.of(SettingsPageType.AUDIO_CODECS), pages);
    }
}
