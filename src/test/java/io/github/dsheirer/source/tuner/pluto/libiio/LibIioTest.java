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

package io.github.dsheirer.source.tuner.pluto.libiio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the parts of the libiio binding that don't load the library.
 */
class LibIioTest
{
    @Test
    void onlyVersionZeroIsSupported()
    {
        assertTrue(LibIio.isSupportedVersion(0));
        assertFalse(LibIio.isSupportedVersion(1));
    }

    @Test
    void windowsSearchesTheSystemPathThenTheInstallDirectories()
    {
        List<String> candidates = LibIio.getCandidates("Windows 11", null, "C:\\Program Files");

        assertEquals("libiio.dll", candidates.getFirst());
        assertTrue(candidates.stream().anyMatch(c -> c.endsWith("libiio.dll") && c.contains("Program Files")));
    }

    @Test
    void linuxUsesTheVersionedLibraryName()
    {
        assertEquals(List.of("libiio.so.0", "libiio.so"), LibIio.getCandidates("Linux", null, null));
    }

    @Test
    void macSearchesTheFrameworkAndHomebrew()
    {
        List<String> candidates = LibIio.getCandidates("Mac OS X", null, null);

        assertTrue(candidates.contains("/Library/Frameworks/iio.framework/iio"));
        assertTrue(candidates.contains("/opt/homebrew/lib/libiio.dylib"));
    }

    @Test
    void configuredDirectoryIsSearchedFirst(@TempDir Path directory) throws Exception
    {
        List<String> candidates = LibIio.getCandidates("Linux", directory.toString(), null);

        assertEquals(directory.resolve("libiio.so.0").toString(), candidates.getFirst());

        Path file = Files.createFile(directory.resolve("custom-libiio.so"));
        assertEquals(file.toString(), LibIio.getCandidates("Linux", file.toString(), null).getFirst());
    }
}
