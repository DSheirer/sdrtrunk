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

package io.github.dsheirer.gui;

import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.decoder.JmbeLibrarySettings;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the launcher command line options.
 */
public class LaunchOptionsTest
{
    @TempDir
    Path mTempDir;

    @AfterEach
    void tearDown()
    {
        Setting.JMBE_LIBRARY_PATH.with().remove();
    }

    @Test
    void headlessWithWebAndJmbe() throws Exception
    {
        Path jar = Files.createFile(mTempDir.resolve("jmbe-3.1.0.jar"));
        LaunchOptions options = LaunchOptions.parse(new String[]{"--headless", "--web", "--web-port=18090",
            "--jmbe=" + jar});

        assertTrue(options.headless());
        assertTrue(options.webEnabled());
        assertEquals(18090, options.webPort());
        assertEquals(jar.toAbsolutePath(), options.jmbeLibrary());
    }

    @Test
    void noOptions()
    {
        LaunchOptions options = LaunchOptions.parse(new String[0]);
        assertFalse(options.headless());
        assertNull(options.webEnabled());
        assertNull(options.jmbeLibrary());
        assertNull(options.webMcpEnabled());
    }

    @Test
    void mcpEndpointOption()
    {
        assertTrue(LaunchOptions.parse(new String[]{"--web", "--web-mcp"}).webMcpEnabled());
        assertFalse(LaunchOptions.parse(new String[]{"--no-web-mcp"}).webMcpEnabled());
    }

    @Test
    void missingJmbeFileIsRefused()
    {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
            () -> LaunchOptions.parse(new String[]{"--jmbe=" + mTempDir.resolve("missing.jar")}));
        assertTrue(e.getMessage().startsWith("--jmbe file not found"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> LaunchOptions.parse(new String[]{"--jmbe="}));
        assertThrows(IllegalArgumentException.class, () -> LaunchOptions.parse(new String[]{"--nope"}));
    }

    @Test
    void jmbeOverrideDoesNotChangeTheStoredPath() throws Exception
    {
        Path stored = Files.createFile(mTempDir.resolve("jmbe-1.0.9.jar"));
        Path override = Files.createFile(mTempDir.resolve("jmbe-3.1.0.jar"));
        JmbeLibrarySettings settings = new JmbeLibrarySettings(null);
        settings.setPathJmbeLibrary(stored);

        settings.setOverride(override);
        assertEquals(override, settings.getPathJmbeLibrary());
        assertEquals("3.1.0", settings.getCurrentVersion().toString());
        assertEquals(stored.toString(), Setting.JMBE_LIBRARY_PATH.get(null), "the stored path is unchanged");

        //Choosing a library in the settings replaces the override
        settings.setPathJmbeLibrary(stored);
        assertFalse(settings.hasOverride());
        assertEquals(stored, settings.getPathJmbeLibrary());
    }
}
