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

package io.github.dsheirer.dsp.gpu;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TornadoVM SDK folder validation.  Doesn't need TornadoVM installed.
 */
public class TornadoManagerTest
{
    @TempDir
    Path mTemp;

    private Path sdk(String... jars) throws IOException
    {
        Path folder = mTemp.resolve("share/java/tornado");
        Files.createDirectories(folder);

        for(String jar : jars)
        {
            Files.createFile(folder.resolve(jar));
        }

        return mTemp;
    }

    @Test
    void validSdk() throws IOException
    {
        assertNull(TornadoManager.validateSdk(sdk("tornado-api-8.0.0.jar", "tornado-runtime-8.0.0.jar",
            "tornado-drivers-opencl-8.0.0.jar")));
    }

    @Test
    void missingFolder()
    {
        assertTrue(TornadoManager.validateSdk(mTemp.resolve("missing")).contains("doesn't exist"));
    }

    @Test
    void notAnSdk()
    {
        assertTrue(TornadoManager.validateSdk(mTemp).contains("Not a TornadoVM SDK folder"));
    }

    @Test
    void missingBackend() throws IOException
    {
        assertTrue(TornadoManager.validateSdk(sdk("tornado-api-8.0.0.jar", "tornado-runtime-8.0.0.jar"))
            .contains("No TornadoVM backend"));
    }

    @Test
    void unsupportedVersion() throws IOException
    {
        String message = TornadoManager.validateSdk(sdk("tornado-api-7.1.0.jar", "tornado-runtime-7.1.0.jar",
            "tornado-drivers-ptx-7.1.0.jar"));
        assertFalse(message == null);
        assertTrue(message.contains("isn't supported"));
    }
}
